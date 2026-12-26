package com.dsh.taczammodata;

import com.tacz.guns.api.item.IGun;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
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

import java.util.List;

/**
 * 扩容拆卸器 —— 把身上那颗「弹药扩容包」拆下来。
 *
 * ===== 主人 2026-11-07 定的规矩 =====
 *
 * 扩容包用掉以后不是真的消失，而是「挂在玩家身上」——
 * 也就是 {@link AmmoDataStore} 里那个按类别存的等级，人死了重进游戏都还在。
 *
 * 这把拆卸器就是那个「拆」的动作：
 *   副手拿枪 → 右键 → 该类等级 -1，并把拆下来的那颗扩容包**原样退回背包**
 *   （4 级拆下来退下界合金包，1 级拆下来退铁包）
 *
 * 拆卸器本身**不会被消耗**（它是装备，不是耗材），只有 10 tick 冷却防连点。
 * 所以它是可逆的：装上去 → 拆下来 → 再装回去都能走。
 *
 * ===== 主人 2026-12-19 加的：创造永远第一个拆 =====
 *
 * 单枪创造盒 / 单类型创造盒的解锁也能拆，而且排在最前面 ——
 * 不管身上升过几级扩容，第一次右键拆下来的一定是创造解锁。
 * 一次右键拆一层、退回同一种盒子，拆卸器照样不消耗。
 * 一把枪同时有单枪和单类型两层时，先拆单枪的，再拆单类型盒的。
 * 拆掉以后不再无限，存量里超出上限的部分直接消失。
 * 全类型盒是放在背包里就生效的物品，不往玩家身上记东西，没有「拆」这一说。
 */
public class AmmoDetachItem extends Item {

    public AmmoDetachItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack strap = player.getItemInHand(hand);

        ItemStack gun = player.getOffhandItem();
        AmmoCategory cat = AmmoCategory.ofGun(gun);

        if (level.isClientSide()) {
            return InteractionResultHolder.success(strap);
        }
        if (!(player instanceof ServerPlayer sp)) {
            return InteractionResultHolder.success(strap);
        }
        if (player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.fail(strap);
        }

        // ===== 创造永远第一个拆（主人 2026-12-19 定）=====
        // 先拆只管这一把枪的单枪盒，再拆管一整类的单类型盒，一次右键一层。
        // 单类型盒解放的是 8 大类里的一类，特殊枪不吃那一类（它走特殊池），
        // 所以类别这层只对普通枪算，免得拿着能量枪把「步枪类」的解锁拆掉。
        boolean special = SpecialPool.handles(gun);
        IGun gunApi = IGun.getIGunOrNull(gun);
        ResourceLocation gunId = gunApi == null ? null : gunApi.getGunId(gun);
        if (gunId != null && CreativeAmmoData.isGunInfinite(sp, gunId)) {
            return detachCreativeGun(sp, level, strap, gunId, special ? null : cat);
        }
        // 特殊枪的第二层是「特殊枪这一类」（2026-12-19 主人定，能量枪也算在里面），
        // 拆完它才轮到下面的电源。
        if (special && CreativeAmmoData.isSpecialClassInfinite(sp)) {
            return detachCreativeSpecial(sp, level, strap);
        }
        if (!special && cat != null && CreativeAmmoData.isCategoryInfinite(sp, cat)) {
            return detachCreativeCategory(sp, level, strap, cat);
        }

        // ===== 副手是能量枪 → 拆能量挂带 =====
        if (ReloadHandler.isEnergyGun(gun)) {
            return detachEnergy(sp, level, strap);
        }

        if (cat == null) {
            sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.detach.need_gun")
                    .withStyle(ChatFormatting.GRAY), true);
            return InteractionResultHolder.fail(strap);
        }

        int tier = AmmoDataStore.getTier(sp, cat);
        if (tier <= 0) {
            sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.detach.still_basic", cat.displayNameComponent())
                    .withStyle(ChatFormatting.YELLOW), true);
            return InteractionResultHolder.fail(strap);
        }

        // ===== 拆！等级 -1，扩容包退回 =====
        int oldCap = AmmoDataStore.capacity(sp, cat);
        AmmoDataStore.setTier(sp, cat, tier - 1);
        int newCap = AmmoDataStore.capacity(sp, cat);

        ItemStack refund = new ItemStack(TaczAmmoData.AMMO_BAGS[tier - 1].get());
        if (!sp.getInventory().add(refund)) {
            // 背包满了就掉在脚下，别凭空吞掉玩家的东西
            sp.drop(refund, false);
        }

        ReloadHandler.syncGunsToTable(sp);
        AmmoNetwork.syncAll(sp);

        level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 0.8F, 0.9F);

        sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.detach.pouch_removed", cat.displayNameComponent(), Config.tierNameComponent(tier), Config.tierNameComponent(tier - 1), oldCap, newCap)
                .withStyle(ChatFormatting.YELLOW), true);
        sp.getCooldowns().addCooldown(this, 10);

        if (Config.logReload) {
            TaczAmmoData.LOGGER.info("[弹药数据] {} 用拆卸器把 {} 从 {}级拆到 {}级，退还 {}",
                    sp.getName().getString(), cat.displayName,
                    Config.tierName(tier), Config.tierName(tier - 1),
                    refund.getItem().getDescriptionId());
        }
        return InteractionResultHolder.success(strap);
    }

    /**
     * 拆掉这一把枪的单枪创造解锁：解锁撤掉、单枪盒原样退回。
     * 普通枪顺手把账本夹回上限（多出来的存量直接消失）；特殊枪走特殊池，池不会超上限，不用管。
     */
    private static InteractionResultHolder<ItemStack> detachCreativeGun(ServerPlayer sp, Level level, ItemStack strap,
                                                                        ResourceLocation gunId, AmmoCategory cat) {
        CreativeAmmoData.revokeGunInfinite(sp, gunId);
        giveBack(sp, new ItemStack(TaczAmmoData.CREATIVE_AMMO_BOX_GUN.get()));
        if (cat != null) {
            AmmoDataStore.set(sp, cat, AmmoDataStore.get(sp, cat));
        }
        if (Config.logReload) {
            TaczAmmoData.LOGGER.info("[弹药数据] {} 用拆卸器拆掉 {} 的单枪创造解锁，退还单枪创造盒",
                    sp.getName().getString(), gunId);
        }
        return finishDetach(sp, level, strap, Component.translatable(
                "message.tacz_ammodata.detach.creative_gun_removed", GunHelper.gunNameComponent(gunId))
                .withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    /** 拆掉某一类的单类型创造解锁：解锁撤掉、单类型盒原样退回、这一类的存量夹回上限 */
    private static InteractionResultHolder<ItemStack> detachCreativeCategory(ServerPlayer sp, Level level, ItemStack strap,
                                                                              AmmoCategory cat) {
        CreativeAmmoData.revokeCategoryInfinite(sp, cat);
        giveBack(sp, new ItemStack(TaczAmmoData.CREATIVE_AMMO_BOX.get()));
        AmmoDataStore.set(sp, cat, AmmoDataStore.get(sp, cat));
        if (Config.logReload) {
            TaczAmmoData.LOGGER.info("[弹药数据] {} 用拆卸器拆掉 {} 类的单类型创造解锁，退还单类型创造盒",
                    sp.getName().getString(), cat.displayName);
        }
        return finishDetach(sp, level, strap, Component.translatable(
                "message.tacz_ammodata.detach.creative_category_removed", cat.displayNameComponent())
                .withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    /** 拆掉「特殊枪这一类」的单类型创造解锁：解锁撤掉、单类型盒原样退回。特殊池不会超上限，不用夹存量 */
    private static InteractionResultHolder<ItemStack> detachCreativeSpecial(ServerPlayer sp, Level level, ItemStack strap) {
        CreativeAmmoData.revokeSpecialClassInfinite(sp);
        giveBack(sp, new ItemStack(TaczAmmoData.CREATIVE_AMMO_BOX.get()));
        if (Config.logReload) {
            TaczAmmoData.LOGGER.info("[弹药数据] {} 用拆卸器拆掉「特殊枪这一类」的单类型创造解锁，退还单类型创造盒",
                    sp.getName().getString());
        }
        return finishDetach(sp, level, strap, Component.translatable(
                "message.tacz_ammodata.detach.creative_category_removed",
                Component.translatable("category.tacz_ammodata.special"))
                .withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    /** 退回的物品放进背包，背包满了就掉在脚下，别凭空吞掉玩家的东西 */
    private static void giveBack(ServerPlayer sp, ItemStack stack) {
        if (!sp.getInventory().add(stack)) {
            sp.drop(stack, false);
        }
    }

    /** 拆完一层的收尾：账本抄到枪上、推给客户端、响一声、弹提示、上冷却。拆卸器本身不消耗 */
    private static InteractionResultHolder<ItemStack> finishDetach(ServerPlayer sp, Level level, ItemStack strap,
                                                                   MutableComponent msg) {
        ReloadHandler.syncGunsToTable(sp);
        AmmoNetwork.syncAll(sp);
        level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 0.8F, 0.9F);
        sp.displayClientMessage(msg, true);
        sp.getCooldowns().addCooldown(TaczAmmoData.AMMO_DETACH.get(), 10);
        return InteractionResultHolder.success(strap);
    }

    /**
     * 拆一级背包电源：等级降一级，并把被拆的这一级电源**原样退回背包**。
     *
     * 2026-12-14 改。以前这里**不退物品** —— 那是 11-08 的防刷规矩：
     * 当时电源装上不消耗、一直留在背包里，拆了再退就能 装 → 拆 无限复制。
     * 但 11-16 起「装上后一律消耗」（见 {@link EnergyHarnessItem#use}），防刷的理由早就不成立，
     * 结果变成：装上去吃掉一个，拆下来什么都不还（主人 12-14 在游戏里发现「拆完直接消失」）。
     * 现在和扩容包一个待遇：金级拆下退金电源，基础级拆下退基础电源。
     */
    private static InteractionResultHolder<ItemStack> detachEnergy(ServerPlayer sp, Level level, ItemStack strap) {
        int tier = EnergyStore.getTier(sp);
        if (tier < 0) {
            sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.detach.no_harness")
                    .withStyle(ChatFormatting.YELLOW), true);
            return InteractionResultHolder.fail(strap);
        }

        int oldCap = EnergyStore.capacity(sp);
        if (tier == 0) {
            EnergyStore.clear(sp);
        } else {
            EnergyStore.setTier(sp, tier - 1);
        }

        // ===== 退回被拆的这一级电源（数组下标 = 等级：0 基础 … 4 下界合金）=====
        ItemStack refund = new ItemStack(TaczAmmoData.ENERGY_HARNESSES[tier].get());
        if (!sp.getInventory().add(refund)) {
            // 背包满了就掉在脚下，别凭空吞掉玩家的东西
            sp.drop(refund, false);
        }

        level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 0.8F, 0.9F);
        sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.detach.harness_removed", Config.tierNameComponent(tier), tier == 0 ? net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.detach.none") : net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.detach.level_suffix", Config.tierNameComponent(tier - 1)), oldCap, EnergyStore.capacity(sp))
                .withStyle(ChatFormatting.YELLOW), true);
        sp.getCooldowns().addCooldown(TaczAmmoData.AMMO_DETACH.get(), 10);

        if (Config.logReload) {
            TaczAmmoData.LOGGER.info("[弹药数据] {} 用拆卸器把背包电源从 {}级拆到 {}，退还 {}",
                    sp.getName().getString(), Config.tierName(tier),
                    tier == 0 ? "未装" : Config.tierName(tier - 1) + "级",
                    refund.getItem().getDescriptionId());
        }
        return InteractionResultHolder.success(strap);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        // 文案走 lang（2026-11-16 主人写的），方便以后自己改字不用重编译
        tooltip.add(Component.translatable("tooltip.tacz_ammodata.detach.desc"));
        tooltip.add(Component.translatable("tooltip.tacz_ammodata.detach.usage"));
        tooltip.add(Component.translatable("tooltip.tacz_ammodata.detach.creative"));
        tooltip.add(Component.translatable("tooltip.tacz_ammodata.detach.reusable"));
        tooltip.add(Component.translatable("tooltip.tacz_ammodata.detach.more"));
    }
}
