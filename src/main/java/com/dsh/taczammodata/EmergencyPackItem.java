package com.dsh.taczammodata;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * 应急弹药补给包 —— **弹药池制**。
 *
 * ===== 规则（主人 2026-11-07 定，2026-12-23 改为同一种点数）=====
 *
 * 一条补给包 = 一个弹药池（初级 200 / 中级 400 / 高级 800 点）。
 *  ① 扫整个背包 + 副手找枪（2026-12-24 起，不只快捷栏 1→9）
 *  ② 每类缺多少弹药点补多少点，补进去多少点就从池子扣多少点（不再按发另算倍率）
 *  ③ 池子扣完 → 变成空壳（不消失，能重新灌满，2026-11-09 主人定）
 *  ④ 补完剩的点数留在包里，下次接着用
 *  ⑤ 一点都没补到 → 不扣池子、不消耗
 *
 * 耐久条 = 池子余量。
 *
 * 弹药表里一发值多少点照旧由口径权重决定（AmmoWeights），补给包不重复算。
 */
public class EmergencyPackItem extends Item {

    private static final String TAG_REMAINING = "Remaining";


    /** 这一件物品固定是几档 */
    private final PackTier tier;

    public EmergencyPackItem(Properties properties, PackTier tier) {
        // 2026-11-09：可以堆叠了（初级 16 / 中级 12 / 高级 10）。
        //
        // 11-07 那次「一个包用空、剩 15 个全空」的坑，根因不是堆叠本身，
        // 而是**改了一个 count>1 的堆叠的 NBT**。现在两条防线：
        //   ① 余量不同 → tag 不同 → MC 不会把它们合在一起；
        //   ② use() 一旦发现 count>1，先把这一件拆成独立副本再动它（见 use）。
        super(properties.stacksTo(tier.stackLimit));
        this.tier = tier;
    }

    // ==================== 池子读写 ====================

    /**
     * 池子还剩多少。
     *
     * ⚠️ 2026-11-09 主人定：**没有余量数据 = 空包**（合成出来是空壳，
     * 要拿弹药箱右键灌满才变成能用的弹药包）。
     * 以前这里是「没数据就当满」，那等于合成即送 200 发。
     */
    public int remaining(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_REMAINING)) {
            return 0;
        }
        return tag.getInt(TAG_REMAINING);
    }

    /**
     * 现在能不能往里面灌（2026-11-09 主人定）。
     *
     *   铁箱：随时能灌，剩多少都行。
     *   纸包 / 铁罐：**必须把弹药点彻底用空**（remaining == 0）才能灌。
     *     纸包用完就消失，所以能灌的永远是工作台新造的那只；
     *     铁罐用空后留壳，空壳可以重新灌满 —— 但半满的时候灌不进去。
     */
    private boolean canRefill(ItemStack stack) {
        return tier.refillable || remaining(stack) <= 0;
    }

    /** 是不是已经灌满了（"满了"和"必须用空"是两种提示，得分开） */
    public boolean isFull(ItemStack stack) {
        return remaining(stack) >= tier.capacity();
    }

    /** 灌满（给弹药箱用）：返回实际灌进多少点 */
    public int fill(ItemStack stack, int points) {
        if (!canRefill(stack)) {
            return 0;
        }
        int cap = tier.capacity();
        int cur = remaining(stack);
        int add = Math.max(0, Math.min(points, cap - cur));
        if (add > 0) {
            setRemaining(stack, cur + add);
        }
        return add;
    }

    /**
     * 整摞直接灌满（创造弹药箱用）。
     *
     * 能叠在一起，就说明整摞的余量完全一样（NBT 相同），
     * 所以一摞共用一个 tag、一起改是安全的——这也是 11-07 那个坑的反面用法。
     *
     * ⚠️ 2026-11-09 主人定：新造的空包都能灌一次；
     *    用空后的壳，**只有高级铁箱**还能再灌，铁罐会返回 0，由调用方提示玩家。
     *
     * @return 实际灌进去多少点
     */
    public int fillFull(ItemStack stack) {
        if (!canRefill(stack)) {
            return 0;
        }
        int cap = tier.capacity();
        int cur = remaining(stack);
        if (cur >= cap) {
            return 0;
        }
        setRemaining(stack, cap);
        return cap - cur;
    }

    /** 是不是空包 */
    public boolean isEmpty(ItemStack stack) {
        return remaining(stack) <= 0;
    }

    // ==================== 给弹药台查询用 ====================

    /** 这一档能不能复装（只有高级铁箱是 true） */
    public boolean tierRefillable() {
        return tier.refillable;
    }

    /** 这一档的显示名（初级/中级/高级） */
    public String tierName() {
        return tier.displayName;
    }

    /** 这一档用空后会不会消失 */
    public boolean tierVanishes() {
        return tier.vanishesWhenEmpty;
    }

    private void setRemaining(ItemStack stack, int value) {
        if (value <= 0) {
            // 空包统一「不带 Remaining」，和合成出来的空包保持同一个 NBT —— 否则两者叠不到一起。
            CompoundTag tag = stack.getTag();
            if (tag != null) {
                tag.remove(TAG_REMAINING);
                if (tag.isEmpty()) {
                    stack.setTag(null);
                }
            }
            return;
        }
        stack.getOrCreateTag().putInt(TAG_REMAINING, value);
    }

    // ==================== 使用 ====================

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        if (level.isClientSide()) {
            return InteractionResultHolder.success(stack);
        }
        if (!(player instanceof ServerPlayer sp)) {
            return InteractionResultHolder.success(stack);
        }
        if (player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.fail(stack);
        }

        int pool = remaining(stack);
        if (pool <= 0) {
            sp.displayClientMessage(
                    net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.pack.empty")
                            .withStyle(ChatFormatting.GRAY), true);
            return InteractionResultHolder.fail(stack);
        }

        // 堆叠里拆一件出来单独算账。
        //
        // 只要动 NBT，就绝不能直接动 count>1 的那一摞——那摞里所有包共用一份 tag。
        // 拆出来的独立副本随便改，手上这摞只做 shrink(1)，互不影响。
        ItemStack working = stack;
        boolean split = stack.getCount() > 1;
        if (split) {
            if (sp.getInventory().getFreeSlot() < 0) {
                sp.displayClientMessage(
                        net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.pack.inventory_full")
                                .withStyle(ChatFormatting.RED), true);
                return InteractionResultHolder.fail(stack);
            }
            working = stack.copy();
            working.setCount(1);
            stack.shrink(1);
        }

        int[] result = refillFromInventory(sp, pool);
        int addedPoints = result[0];   // 实际补进弹药表的点数
        int left = result[1];          // 池子还剩多少点
        boolean consumed = left < pool;

        if (!consumed) {
            // 一点都没补到：拆出来的那个原样塞回背包，池子一点没扣
            if (split) {
                sp.getInventory().add(working);
            }
            sp.displayClientMessage(
                    net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.pack.nothing_to_refill")
                            .withStyle(ChatFormatting.GRAY), true);
            player.getCooldowns().addCooldown(this, Config.emergencyCooldownTicks);
            return InteractionResultHolder.success(stack);
        }

        setRemaining(working, left);

        player.getCooldowns().addCooldown(this, Config.emergencyCooldownTicks);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.8F, 1.4F);

        // 2026-11-16 主人定：一次补一种、不留零头 —— 补不完的点数留在包里，不灌零头
        if (addedPoints > 0) {
            sp.displayClientMessage(
                    net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.pack.refilled", addedPoints, left)
                            .withStyle(ChatFormatting.GREEN), true);
        } else {
            sp.displayClientMessage(
                    net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.pack.no_whole_round")
                            .withStyle(ChatFormatting.YELLOW), true);
        }

        // ★ 关键一步：把账本抄回枪上
        //
        // 原因（主人实测「满弹夹少 5 发」）：
        //   补给包只改了 AmmoDataStore 的账本，但 TaCZ 换弹时是读枪上的 DummyAmmo
        //   来决定能抽多少子弹的。账本补到 120、枪上还是 45 → 换弹只抽得到 45
        //   → 弹夹填不满 → 看起来「少了几发」。
        //
        //   这里把所有快捷栏的枪同步一遍，账本和枪就一致了。
        ReloadHandler.syncGunsToTable(sp);

        AmmoNetwork.syncAll(sp);

        // 2026-11-09 主人定（三档规则）：
        //   纸包：用空 → 物品直接消失
        //   铁罐：用空 → 留空壳，空壳可以重新灌满（半满时不许灌）
        //   铁箱：用空 → 留空箱，随时可灌
        boolean vanished = left <= 0 && tier.vanishesWhenEmpty;

        if (vanished) {
            if (split) {
                // 拆出来的那一件也要销毁，别塞回背包
                working.setCount(0);
            } else {
                // 单件：直接清空手上的物品
                stack.setCount(0);
            }
        } else if (split) {
            sp.getInventory().add(working);
        }

        if (left <= 0) {
            if (tier.vanishesWhenEmpty) {
                sp.displayClientMessage(
                        net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.pack.paper_gone")
                                .withStyle(ChatFormatting.YELLOW), true);
            } else if (tier.refillable) {
                sp.displayClientMessage(
                        net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.pack.box_empty")
                                .withStyle(ChatFormatting.YELLOW), true);
            } else {
                sp.displayClientMessage(
                        net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.pack.tin_empty")
                                .withStyle(ChatFormatting.YELLOW), true);
            }
        }

        return InteractionResultHolder.success(stack);
    }

    // ==================== 核心：按背包里的枪补 ====================

    /**
     * 从整个背包（含副手）扫枪，把包里的弹药点直接补进对应的弹药表，补到容量为止。
     *
     * 2026-12-23（主人定）：补给包的池子和弹药表是同一种「弹药点」。
     *   - 不再按「发」另算类别倍率（Config.ammoCost 已删）：每类缺多少点就补多少点，
     *     补进去多少点，池子扣多少点。
     *   - 一发换弹扣多少点，照旧由口径权重决定（AmmoWeights），这里不重复算。
     *   - 补完剩的点数留在包里，下次接着用。
     *   - 2026-12-24：不再只看快捷栏 1→9，收进背包的枪也算（丢到地上的不算）。
     *
     * @param budget 池子剩余点数
     * @return int[]{ 实际补进弹药表的点数, 池子还剩多少 }
     */
    private static int[] refillFromInventory(ServerPlayer player, int budget) {
        int addedPoints = 0;
        Set<AmmoCategory> done = EnumSet.noneOf(AmmoCategory.class);

        // 2026-11-16（主人定）：模式体系整体删除（ALL / HELD / DEPLOY），
        //   现在只有唯一一种行为 = 扫背包里的枪（含副手），每类各补一次，缺多少补多少。
        //
        // 为什么删：
        //   · HELD 用包时手上必然是包，「只补手持那把枪」永远找不到枪（曾经死锁）
        //   · DEPLOY 要先把包放地上、再拿枪右键，操作绕
        //   · 只剩一种行为，就不会有"模式配错导致补不出去"的坑

        // 2026-12-24（主人定）：扫整个背包，不只快捷栏 1→9。收进背包的枪也要能补到；
        //   丢到地上的不算。getContainerSize() 包含物品栏 36 格 + 盔甲 4 格 + 副手 1 格。
        for (int idx = 0; idx < player.getInventory().getContainerSize() && budget > 0; idx++) {
            ItemStack gun = player.getInventory().getItem(idx);
            if (gun.isEmpty()) {
                continue;
            }
            // 特殊枪（能量枪 + special_pool.json 登记过的）不吃 8 类弹药表，
            // 补给包补的是**特殊池**（隐藏弹药条），不是弹药表
            if (SpecialPool.handles(gun)) {
                int fbNeed = SpecialPool.lack(player);
                if (fbNeed > 0) {
                    int give = Math.min(fbNeed, budget);
                    if (give > 0) {
                        SpecialPool.add(player, give);
                        budget -= give;
                        addedPoints += give;
                    }
                }
                continue;
            }
            if (ReloadHandler.isEnergyGunFor(gun, player)) {
                continue;
            }
            AmmoCategory cat = AmmoCategory.ofGun(gun);
            if (cat == null || !done.add(cat)) {
                continue;
            }
            int cap = AmmoDataStore.capacity(player, cat);
            int cur = AmmoDataStore.get(player, cat);
            int need = cap - cur;              // 这一类还差多少点
            if (need <= 0) {
                continue;
            }
            int give = Math.min(need, budget);   // 池子和表用同一种点，缺多少给多少
            int added = AmmoDataStore.add(player, cat, give);
            budget -= added;
            addedPoints += added;
        }

        // 补不完的点数留在包里，下次接着用
        return new int[]{addedPoints, budget};
    }

    // ==================== 显示：耐久条 = 池子 ====================

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return true;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        int cap = tier.capacity();
        int left = remaining(stack);
        return cap <= 0 ? 0 : Math.round(13.0F * left / cap);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return tier.barColor;
    }

    // ==================== 提示 ====================

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        int cap = tier.capacity();
        int left = remaining(stack);

        tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.pack.title", tier.displayNameComponent())
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.pack.remaining", left, cap)
                .withStyle(ChatFormatting.GREEN));
        tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.pack.how_to_use")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.pack.leftover")
                .withStyle(ChatFormatting.GRAY));
        // 三档各自的使用规则（2026-11-09 主人定）
        if (tier.vanishesWhenEmpty) {
            tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.pack.single_use")
                    .withStyle(ChatFormatting.DARK_GRAY));
        } else if (tier.refillable) {
            tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.pack.reusable_box")
                    .withStyle(ChatFormatting.DARK_GRAY));
        } else if (left > 0) {
            tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.pack.must_empty")
                    .withStyle(ChatFormatting.DARK_GRAY));
        } else {
            tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.pack.empty_tin")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        for (String line : tier.flavor) {
            tooltip.add(Component.translatable(line).withStyle(ChatFormatting.WHITE));
        }
    }

}
