package com.dsh.taczammodata;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * 弹药台的殉爆监听（2026-11-09 主人要求，2026-11-16 三次整改后定稿）。
 *
 * 主人原话：有人朝弹药台打一发火箭弹，只要爆炸效果危及到它，就立刻爆炸。
 * 所以别的爆炸炸到台子时，台子会**二次爆炸** —— 这就是「散装弹药易燃易爆」的体现。
 *
 * ===== 为什么最终挂在 Block#wasExploded =====
 *
 * 试过三个挂载点，全都不可靠：
 *
 * ① {@code ExplosionEvent.Detonate}（原实现）：
 *    反编译 Explosion#finalizeExplosion 字节码，顺序是
 *      偏移 171~205 → 遍历 toBlow 把方块炸掉
 *      偏移 589     → 才 post Detonate 事件
 *    事件触发时方块已经没了，getAffectedBlocks() 读到空表或已消失的方块
 *    → getBlockEntity() 永远 null，**殉爆从来没生效过**（主人实测 TNT 和枪械爆炸都不炸）。
 *
 * ② {@code ExplosionEvent.Start}：
 *    在爆炸开始时触发，方块还在 —— 但它**拿不到"将被波及的方块列表"**
 *    （getToBlow() 那时还是空的），只能自己按半径扫球。
 *    而 Explosion 的 radius 字段是 private final，没有 getter，
 *    要读它就得写 accesstransformer。
 *
 * ③ {@code Block#wasExploded(Level, BlockPos, Explosion)}（11-09 的方案，**已作废**）：
 *    当时以为调用它时 BlockEntity 还在。12-26 反编译 Forge 47.4.28 的
 *    IForgeBlock#onBlockExploded 才看清：它是先 setBlock(AIR)、再调 wasExploded ——
 *    实体在 wasExploded 里永远拿不到（11-16 那次「空气上读 facing 崩」也是这个原因）。
 *
 * ④ {@code IForgeBlock#onBlockExploded(state, level, pos, explosion)}（**12-26 起的方案**）：
 *    这才是 Forge 这个钩子的入口，方块、方块实体、BlockState 都还在。
 *    延时任务里那句「实体不在就放弃」也一起删了 —— 原爆炸本来就会把方块清掉，留着它殉爆永远不炸。
 *
 * ===== 为什么要延迟一 tick =====
 * 钩子是在 Explosion#finalizeExplosion 的遍历中间被调用的，
 * 在那个调用栈里再 level.explode() 会造成嵌套爆炸 + ConcurrentModification。
 * 所以先记下来，用 server.execute 推到本 tick 结束后统一处理。
 */
public final class StationHazardHandler {

    private StationHazardHandler() {
    }

    /**
     * 由 {@link AmmoStationBlock#onBlockExploded} 调用。
     *
     * @param be 被波及的台子方块实体（调用方已确认非 null）
     */
    public static void onStationCaughtInExplosion(Level level,
                                                  BlockPos pos,
                                                  Explosion explosion,
                                                  AmmoStationBlockEntity be) {
        if (level.isClientSide() || be == null) {
            return;
        }
        // 2026-12-26：总开关也要看（和弹药箱的 HazardUtil.chainDetonate 对齐，以前这条路漏了）
        if (!Config.hazardEnabled || be.explosionPower() <= 0.0F) {
            return;
        }
        // 2026-12-10 主人定：苦力怕/火箭弹炸到台子**不跟着殉爆**（默认关），
        //   别一个苦力怕进来把家和弹药箱一块带走，给想作弊的玩家留条活路。
        //   要恢复成「被炸就殉爆」把 tuning.station.detonateOnChain 填 true。
        if (!Config.stationDetonateChain) {
            return;
        }
        var server = level.getServer();
        if (server == null) {
            return;
        }

        BlockPos target = pos.immutable();
        // 威力要在**方块还在的时候**读，延迟后就取不到了
        float power = be.explosionPower();

        server.execute(() -> {
            // 原爆炸已经把台子清掉了（本来就该这样），这里不查方块实体，到点直接炸
            TaczAmmoData.LOGGER.debug("[弹药台] {} 被爆炸波及，殉爆（威力 {}）", target, power);
            level.removeBlock(target, false);
            level.explode(null,
                    target.getX() + 0.5D, target.getY() + 0.5D, target.getZ() + 0.5D,
                    power, Level.ExplosionInteraction.BLOCK);
        });
    }
}
