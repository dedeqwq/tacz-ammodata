package com.dsh.taczammodata;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 潜行右键弹药箱 = 快速补弹，**不受副手拿什么影响**（2026-12-09 修）。
 *
 * <h2>主人报的 bug</h2>
 * 「副手在有任何东西的时候是没法 Shift 右键快速补充弹药」
 *
 * <h2>根因（Forge 源码原文，不是猜）</h2>
 * Forge 给 {@code useItemOn} 改写了这段（{@code ServerPlayerGameMode.java.patch} /
 * {@code MultiPlayerGameMode.java.patch}）：
 * <pre>
 * boolean flag  = !main.doesSneakBypassUse(...) || !off.doesSneakBypassUse(...);
 * boolean flag1 = (player.isShiftKeyDown() && flag)
 *               &amp;&amp; !(main.doesSneakBypassUse(...) &amp;&amp; off.doesSneakBypassUse(...));
 * if (useBlock == ALLOW || (useBlock != DENY &amp;&amp; !flag1)) {
 *     blockstate.use(...);      // &lt;-- 我们的 AmmoCrateBlock.use() 在这
 * }
 * </pre>
 * 而 {@code IForgeItemStack.doesSneakBypassUse} 的定义是：
 * <pre>
 * return stack.isEmpty() || item.doesSneakBypassUse(stack, level, pos, player);
 * </pre>
 * {@code IForgeItem.doesSneakBypassUse} 默认返回 {@code false}。
 *
 * <p>所以：**空手 = true，拿任何东西 = false**。副手只要放了东西，
 * {@code off.doesSneakBypassUse()} 就是 false，于是
 * <ul>
 *   <li>{@code flag} 恒为 true</li>
 *   <li>{@code main && off} 恒为 false → {@code flag1} 恒为 true</li>
 * </ul>
 * 潜行时 {@code block.use()} 被**整体跳过**，客户端连包都不发 —— 和主手拿什么无关，
 * 纯粹是副手占着物品槽。
 *
 * <h2>为什么这么修</h2>
 * 补丁里唯一能在 {@code flag1 == true} 时仍然强行调用 {@code block.use()} 的入口，
 * 就是 {@code event.getUseBlock() == Result.ALLOW} 这个短路分支。
 * 所以在 {@link PlayerInteractEvent.RightClickBlock} 里判定「潜行 + 目标是弹药箱」
 * 之后：
 * <ul>
 *   <li>{@code setUseBlock(ALLOW)} → 强制进 {@code AmmoCrateBlock.use()}</li>
 *   <li>{@code setUseItem(DENY)} → 跳过 {@code onItemUseFirst}，免得手上的物品
 *       （弹料 / 补给包等）抢先返回 SUCCESS 把整条链吃掉</li>
 * </ul>
 *
 * <h2>边界</h2>
 * <ul>
 *   <li>只在**潜行**时介入。不潜行时原版逻辑本来就正常（{@code flag1 = sneaking && ...}），
 *       保持原样，不改变「手持枪/方块右键不开界面」的既有规则。</li>
 *   <li>手上拿着 {@link CrateUpgradeItem} 时**完全不介入** —— 那是「升级这个箱子」的
 *       明确意图，必须让它自己的 {@code onItemUseFirst} 走完，否则升不了级。</li>
 *   <li>只认 {@link AmmoCrateBlock}。弹药台（{@code AmmoStationBlock}）不吃这条路径。</li>
 *   <li>双端都要设：客户端不设 ALLOW 就不会发包，服务端不设 ALLOW 就还是会跳过。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = TaczAmmoData.MODID)
public final class CrateInteractHandler {

    private CrateInteractHandler() {
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        // 只在潜行时接管：潜行右键箱子 = 「我要快速补弹」
        if (!player.isShiftKeyDown()) {
            return;
        }

        Level level = event.getLevel();
        BlockState state = level.getBlockState(event.getPos());
        if (!(state.getBlock() instanceof AmmoCrateBlock)) {
            return;
        }

        // 升级物品要自己处理（它靠 onItemUseFirst 判定目标档位），别抢
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        if (main.getItem() instanceof CrateUpgradeItem
                || off.getItem() instanceof CrateUpgradeItem) {
            return;
        }

        event.setUseBlock(Event.Result.ALLOW);
        event.setUseItem(Event.Result.DENY);
    }
}
