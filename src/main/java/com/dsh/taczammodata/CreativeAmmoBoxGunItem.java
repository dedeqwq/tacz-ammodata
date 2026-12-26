package com.dsh.taczammodata;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * <b>单枪创造弹药盒</b> —— 消耗品，只解锁「这一把枪」。
 *
 * <h2>和另外两个的区别</h2>
 * <table border="1">
 *   <tr><th>物品</th><th>粒度</th><th>换一把同口径的枪</th></tr>
 *   <tr><td>单枪盒</td><td>一把枪（gunId）</td><td><b>不无限</b>，还得再解一次</td></tr>
 *   <tr><td>单类型盒</td><td>一个口径</td><td>无限 ✓</td></tr>
 *   <tr><td>全类型盒</td><td>全部</td><td>无限 ✓</td></tr>
 * </table>
 *
 * <h2>用法</h2>
 * 主手拿盒子、副手拿枪 → 右键 → 盒子消耗掉，副手那把枪永久无限。
 * 已经在背包里重复解锁同一把枪时不消耗。
 */
public class CreativeAmmoBoxGunItem extends Item {

    public CreativeAmmoBoxGunItem(Properties props) {
        super(props.stacksTo(1));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack box = player.getItemInHand(hand);
        if (!(player instanceof ServerPlayer sp)) {
            return InteractionResultHolder.success(box);
        }

        InteractionHand other = hand == InteractionHand.MAIN_HAND
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack gun = player.getItemInHand(other);

        IGun gunApi = IGun.getIGunOrNull(gun);
        ResourceLocation gunId = gunApi == null ? null : gunApi.getGunId(gun);
        if (gunId == null) {
            sp.displayClientMessage(Component.translatable(
                    "message.tacz_ammodata.creative.no_gun").withStyle(ChatFormatting.YELLOW), true);
            return InteractionResultHolder.fail(box);
        }

        // 已经解锁过这一把 → 不消耗
        if (CreativeAmmoData.isGunInfinite(sp, gunId)) {
            sp.displayClientMessage(Component.translatable(
                    "message.tacz_ammodata.creative.already", GunHelper.colored(ChatFormatting.AQUA, GunHelper.gunNameComponent(gunId)))
                    .withStyle(ChatFormatting.GRAY), true);
            return InteractionResultHolder.fail(box);
        }

        CreativeAmmoData.grantGunInfinite(sp, gunId);

        sp.displayClientMessage(Component.translatable(
                "message.tacz_ammodata.creative.gun_unlocked", GunHelper.colored(ChatFormatting.WHITE, GunHelper.gunNameComponent(gunId)))
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);

        if (!sp.isCreative()) {
            box.shrink(1);
        }

        // 立刻补满这块表，玩家马上能感受到
        AmmoCategory cat = AmmoCategory.ofGun(gun);
        if (cat != null) {
            AmmoDataStore.set(sp, cat, AmmoDataStore.capacity(sp, cat));
            AmmoNetwork.syncAll(sp);
        }
        // ⚠️ 2026-12-08 补：特殊枪（能量枪 / 登记过的特殊口径）不吃 8 类表，
        //   上面那段对它无效（cat 可能为 null）。这把枪要是吃特殊池，就直接把池拉满。
        if (SpecialPool.handles(gun)) {
            SpecialPool.set(sp, SpecialPool.capacity());
            if (Config.logReload) {
                TaczAmmoData.LOGGER.info("[弹药数据] {} 用单枪创造盒解锁特殊枪 {}，特殊池已拉满",
                        sp.getName().getString(), gunId);
            }
        }

        return InteractionResultHolder.success(box);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tips, TooltipFlag flag) {
        tips.add(Component.translatable("tooltip.tacz_ammodata.creative_ammo_box_gun.1"));
        tips.add(Component.translatable("tooltip.tacz_ammodata.creative_ammo_box_gun.2"));
        tips.add(Component.translatable("tooltip.tacz_ammodata.creative_ammo_box_gun.3"));
    }
}
