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
        // 2026-12-14 主人定：威力不大于 0 就不炸（空弹药箱走这条）。
        //   以前不查：威力 0 也会先把方块删掉再「引爆」，空箱子挨着火就凭空消失
        if (power <= 0.0F) {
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
        net.minecraft.network.chat.MutableComponent msg = Config.stationDetonateHeat ? net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.hazard.near") : net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.hazard.near_safe");
        for (var sp : players) {
            sp.displayClientMessage(msg, true);
        }
    }

    /**
     * 被别的爆炸波及 → 延时一 tick 二次爆炸（殉爆）。
     *
     * 为什么延迟：本方法是在原版爆炸遍历 toBlow 的中间被调过来的，
     * 直接在调用栈里再 explode() 会嵌套 + ConcurrentModification。
     *
     * ⚠️ 2026-12-26 重做：延时任务里原来还有一句「方块实体不在了就放弃」——
     *   可原爆炸本来就会把方块清掉，下一 tick 实体必然不在，于是殉爆永远不炸。
     *   威力在方块还在时（onBlockExploded）就算好传进来了，这里不再查实体，到点直接炸。
     *
     * @param power 威力要在**方块还在的时候**算好传进来
     */
    public static void chainDetonate(Level level, BlockPos pos, float power) {
        if (level.isClientSide()) {
            return;
        }
        if (!Config.hazardEnabled) {
            return;
        }
        // 2026-12-14 主人定：威力不大于 0 就不殉爆（空弹药箱），同 selfDetonateIfHeated
        if (power <= 0.0F) {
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
            // 原爆炸已经把方块清掉了（本来就该这样），这里不读方块状态、不查方块实体
            TaczAmmoData.LOGGER.debug("[弹药] {} 被爆炸波及，殉爆（威力 {}）", target, power);
            level.removeBlock(target, false);
            level.explode(null,
                    target.getX() + 0.5D, target.getY() + 0.5D, target.getZ() + 0.5D,
                    power, Level.ExplosionInteraction.BLOCK);
        });
    }
}
