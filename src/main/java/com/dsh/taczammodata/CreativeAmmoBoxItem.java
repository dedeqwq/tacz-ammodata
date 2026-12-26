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
 * <b>单类型创造弹药盒</b> —— 消耗品，解锁**一整个类别**。
 *
 * <h2>⚠️「类型」= 8 大类，不是口径</h2>
 * 2026-11-20 主人澄清：这里解锁的是我们自己的 {@link AmmoCategory}
 * （手枪 / 冲锋 / 霰弹 / 步枪 / 狙击 / 机枪 / 火箭），
 * <b>不是</b> TaCZ 的口径（{@code tacz:9mm} 这种）。
 *
 * <p>举例：副手拿一把机枪去解锁，解锁的是**整个机枪类**——
 * 之后不管什么口径的机枪、哪个枪包里的机枪，全部无限。
 *
 * <h2>用法</h2>
 * 主手拿盒子、副手拿枪 → 右键使用 → 盒子消耗掉，
 * 副手那把枪**所属的类别**永久无限。
 *
 * <h2>为什么做成纯创造物品（没配方）</h2>
 * 主人的考虑：整合包作者会往任务奖励里塞这类道具，
 * 没有合成表反而方便他们直接用，不用改配方。
 * 所以这个盒子**只能从创造物品栏拿**。
 */
public class CreativeAmmoBoxItem extends Item {

    public CreativeAmmoBoxItem(Properties props) {
        super(props.stacksTo(1));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack box = player.getItemInHand(hand);

        if (!(player instanceof ServerPlayer sp)) {
            return InteractionResultHolder.success(box);
        }

        // ===== 找副手那把枪 =====
        InteractionHand other = hand == InteractionHand.MAIN_HAND
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack gun = player.getItemInHand(other);

        IGun gunApi = IGun.getIGunOrNull(gun);
        if (gunApi == null || gunApi.getGunId(gun) == null) {
            sp.displayClientMessage(Component.translatable(
                    "message.tacz_ammodata.creative.no_gun").withStyle(ChatFormatting.YELLOW), true);
            return InteractionResultHolder.fail(box);
        }

        // ===== 特殊枪：解锁「特殊枪这一类」（主人 2026-12-19 定）=====
        // 特殊枪（能量枪、登记过特殊口径的枪）不归 8 大类，走的是特殊池。
        // 以前对着它用，盒子被消耗、却只解锁它名义上所属的那一类，特殊枪自己并不无限 —— 等于白扔一个盒子。
        if (SpecialPool.handles(gun)) {
            Component specialName = Component.translatable("category.tacz_ammodata.special");
            if (CreativeAmmoData.isSpecialClassInfinite(sp)) {
                sp.displayClientMessage(Component.translatable(
                        // 2026-12-19 修：lang 里的 § 颜色码够不着占位符，名字的颜色单独给（已无限 = 青色）
                        "message.tacz_ammodata.creative.already", GunHelper.colored(ChatFormatting.AQUA, specialName))
                        .withStyle(ChatFormatting.GRAY), true);
                return InteractionResultHolder.fail(box);
            }
            CreativeAmmoData.grantSpecialClassInfinite(sp);
            sp.displayClientMessage(Component.translatable(
                        "message.tacz_ammodata.creative.category_unlocked", GunHelper.colored(ChatFormatting.WHITE, specialName))
                    .withStyle(ChatFormatting.LIGHT_PURPLE), true);

            if (!sp.isCreative()) {
                box.shrink(1);
            }
            // 特殊池拉满，玩家马上能感受到
            SpecialPool.set(sp, SpecialPool.capacity());
            ReloadHandler.syncGunsToTable(sp);
            AmmoNetwork.syncAll(sp);
            if (Config.logReload) {
                TaczAmmoData.LOGGER.info("[弹药数据] {} 用单类型创造盒解锁了「特殊枪这一类」（拿着 {}）",
                        sp.getName().getString(), gunApi.getGunId(gun));
            }
            return InteractionResultHolder.success(box);
        }

        // ===== 取出这把枪所属的类别 =====
        AmmoCategory cat = AmmoCategory.ofGun(gun);
        if (cat == null) {
            sp.displayClientMessage(Component.translatable(
                    "message.tacz_ammodata.creative.no_category").withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.fail(box);
        }

        // ===== 已解锁就不消耗 =====
        if (CreativeAmmoData.isCategoryInfinite(sp, cat)) {
            sp.displayClientMessage(Component.translatable(
                        "message.tacz_ammodata.creative.already", GunHelper.colored(ChatFormatting.AQUA, cat.displayName))
                    .withStyle(ChatFormatting.GRAY), true);
            return InteractionResultHolder.fail(box);
        }

        // ===== 解锁 =====
        CreativeAmmoData.grantCategoryInfinite(sp, cat);

        sp.displayClientMessage(Component.translatable(
                "message.tacz_ammodata.creative.category_unlocked", GunHelper.colored(ChatFormatting.WHITE, cat.displayName))
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);

        if (!sp.isCreative()) {
            box.shrink(1);
        }

        // 立刻把这一类弹药补满，玩家马上能感受到
        AmmoDataStore.set(sp, cat, AmmoDataStore.capacity(sp, cat));
        AmmoNetwork.syncAll(sp);

        // 特殊枪在方法开头就分流去解锁「特殊枪这一类」了（2026-12-19），走到这里的都是 8 大类的枪。

        return InteractionResultHolder.success(box);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tips, TooltipFlag flag) {
        tips.add(Component.translatable("tooltip.tacz_ammodata.creative_ammo_box.1"));
        tips.add(Component.translatable("tooltip.tacz_ammodata.creative_ammo_box.2"));
        tips.add(Component.translatable("tooltip.tacz_ammodata.creative_ammo_box.6"));
        tips.add(Component.translatable("tooltip.tacz_ammodata.creative_ammo_box.3"));
    }
}
