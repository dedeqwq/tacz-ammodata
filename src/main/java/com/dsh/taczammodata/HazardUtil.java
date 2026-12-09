package com.dsh.taczammodata;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 弹药存储方块的「热源检测 + 爆炸」公共逻辑（2026-11-16 抽出来给箱子复用）。
 *
 * ===== 为什么抽成工具类 =====
 * 以前只有 {@link AmmoStationBlockEntity} 自带火焰自爆，三个弹药箱完全没有 ——
 * 但箱子文案里写着「散装弹药易燃易爆」，行为对不上。
 * 现在弹药台和三种弹药箱共用这一套，规矩统一。
 *
 * ===== 两条规矩（2026-11-09 主人定的，现在扩展到箱子）=====
 *   ① 周围一圈（radius=1，3×3×3）有火/岩浆 → **直接炸**
 *   ② 周边 16 格有热源 → 弹一条动作栏警告（不炸）
 *
 * 认哪些方块：火、灵魂火、营火、灵魂营火、岩浆块、任何岩浆流体。
 */
public final class HazardUtil {

    // ===== 2026-12-09：全部改成读 Config，不再硬编码 =====
    //
    // 主人定死：这个模组的任何东西整合包作者都得能改。
    // 下面这些原来是 static final 常量（警告间隔 600、扫描半径 5/16、
    // 扫描间隔 40/200、广播范围 24），现在统一走 Config.tuning.hazard.*。

    private HazardUtil() {
    }

    /** 警告静默间隔（tick） */
    private static int warnIntervalTicks() {
        return Math.max(0, Config.hazardWarnInterval);
    }

    /**
     * 扫一圈找热源。
     *
     * @param radius 水平/垂直半径（1 = 贴身 3×3×3，16 = 远处警告用）
     * @return 找到热源返回 true
     */
    public static boolean hasHeat(Level level, BlockPos pos, int radius) {
        int r2 = radius * radius;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r2) {
                        continue;
                    }
                    BlockPos p = pos.offset(dx, dy, dz);
                    if (!level.isLoaded(p)) {
                        continue;
                    }
                    BlockState s = level.getBlockState(p);
                    if (s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE)
                            || s.is(Blocks.CAMPFIRE) || s.is(Blocks.SOUL_CAMPFIRE)
                            || s.is(Blocks.MAGMA_BLOCK)
                            || s.getFluidState().is(FluidTags.LAVA)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * 贴身热源自爆：周围一圈有火 → 方块自己炸掉。
     *
     * @param power 爆炸威力
     * @return 真的炸了返回 true
     */
    public static boolean selfDetonateIfHeated(Level level, BlockPos pos, float power) {
        if (!Config.hazardEnabled) {
            return false;
        }
        // 2026-12-10：热源自爆单独一个开关（默认开）
        if (!Config.stationDetonateHeat) {
            return false;
        }
        int radius = Math.max(0, Config.hazardDetonateRadius);
        if (radius <= 0 || !hasHeat(level, pos, radius)) {
            return false;
        }
        // 2026-12-10 发布清理：降到 debug，不刷 latest.log
        TaczAmmoData.LOGGER.debug("[弹药] {} 被火焰/岩浆引燃，爆炸（威力 {}）", pos, power);
        level.removeBlock(pos, false);
        level.explode(null,
                pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
                power, Level.ExplosionInteraction.BLOCK);
        return true;
    }

    /**
     * 远处热源警告：周边 16 格内有热源就弹一条，不炸。
     *
     * 分段扫描（2026-11-16 性能）：
     *   · 近处半径 5 每 40 tick（2 秒）查一次 —— 真正会炸的范围
     *   · 远处半径 16 每 200 tick（10 秒）查一次 —— 只为了那条警告
     */
    public static void warnNearbyHeat(Level level, BlockPos pos, long ticks, long[] warnUntil) {
        if (!Config.hazardEnabled) {
            return;
        }
        if (ticks < warnUntil[0]) {
            return;
        }
        int nearR = Math.max(0, Config.hazardNearRadius);
        int farR = Math.max(nearR, Config.hazardFarRadius);
        int nearEvery = Math.max(1, Config.hazardNearInterval);
        int farEvery = Math.max(1, Config.hazardFarInterval);
        // 半径 0 = 关掉那一档扫描
        boolean nearHeat = nearR > 0 && ticks % nearEvery == 0 && hasHeat(level, pos, nearR);
        boolean farHeat = farR > 0 && ticks % farEvery == 0 && hasHeat(level, pos, farR);
        if (!nearHeat && !farHeat) {
            return;
        }
        warnUntil[0] = ticks + warnIntervalTicks();
        double notify = Math.max(1.0D, Config.hazardNotifyRange);
        var players = level.getEntitiesOfClass(
                net.minecraft.server.level.ServerPlayer.class,
                new net.minecraft.world.phys.AABB(pos).inflate(notify));
        // 2026-12-10：警告文案跟着热源自爆开关走（殉爆默认关，但那不归这条警告管）
        String msg = Config.stationDetonateHeat
                ? "§c附近有火焰或岩浆！再靠近就会炸，快清掉热源"
                : "§e附近有火焰或岩浆（爆破配置已关闭，不会炸）";
        for (var sp : players) {
            sp.displayClientMessage(net.minecraft.network.chat.Component.literal(msg), true);
        }
    }

    /**
     * 被别的爆炸波及 → 延时一 tick 二次爆炸（殉爆）。
     *
     * 为什么延迟：本方法是从 {@code Block#wasExploded} 调过来的，
     * 那是在 Explosion#finalizeExplosion 的遍历中间，
     * 直接在调用栈里再 explode() 会嵌套 + ConcurrentModification。
     *
     * ⚠️ 2026-11-16（崩溃修复）：延迟期间原爆炸会把方块全清掉，
     *   所以下一 tick 去查 BlockEntity 时**不能假设它还在**，
     *   而且绝不能读那格的 BlockState（空气没有 facing 之类的属性，会抛异常）。
     *   这里只查 BlockEntity，null 就放弃 —— 安全第一。
     *
     * @param power 威力要在**方块还在的时候**算好传进来
     */
    public static void chainDetonate(Level level, BlockPos pos, float power) {
        if (level.isClientSide()) {
            return;
        }
        // 2026-12-10 主人定：被爆炸波及不殉爆（和弹药台同一条规矩，共用一个开关）
        if (!Config.stationDetonateChain) {
            return;
        }
        var server = level.getServer();
        if (server == null) {
            return;
        }
        BlockPos target = pos.immutable();
        server.execute(() -> {
            // 这一 tick 里可能已经被原爆炸带走了；只查 BlockEntity，不碰 BlockState
            if (level.getBlockEntity(target) == null) {
                return;
            }
            // 2026-12-10 发布清理：降到 debug，不刷 latest.log
            TaczAmmoData.LOGGER.debug("[弹药] {} 被爆炸波及，殉爆（威力 {}）", target, power);
            level.removeBlock(target, false);
            level.explode(null,
                    target.getX() + 0.5D, target.getY() + 0.5D, target.getZ() + 0.5D,
                    power, Level.ExplosionInteraction.BLOCK);
        });
    }
}
