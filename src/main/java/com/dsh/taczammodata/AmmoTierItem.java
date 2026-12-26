package com.dsh.taczammodata;

import net.minecraft.ChatFormatting;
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

import java.util.List;

/**
 * 弹药袋（升级物品）—— 把某一类弹药袋的**等级**往上推一格。
 *
 * ===== 主人要的 5 级升级链 =====
 *
 *   基础(0) → 铁(1) → 金(2) → 钻石(3) → 下界合金(4)
 *
 * 每类弹药各走各的（手枪升到钻石，步枪还是基础）。
 * 以前只能靠 `/ammodata upgrade` 命令，生存里根本走不了这条链；
 * 这个物品就是给它补上「能拿到」的那一环。
 *
 * ===== 怎么用（为什么不直接拿在手上）=====
 *
 * 等级是「哪一类」的等级，所以必须先知道你想升哪一类 —— 那就让玩家把枪拿出来：
 *
 *   **主手拿弹药袋，副手拿要升级的那把枪，右键。**
 *
 * 为什么不「主手拿枪右键」：枪的主手右键是开火/瞄准，根本轮不到我们；
 * 副手物品的 use 也只在主手没动作时才触发。副手放枪才是最干净的方式。
 *
 * 链是**严格顺序**的：铁袋只认「当前是基础」的类别，跳级不给用。
 * 这样和合成链（铁→金→钻石→下界合金，每级拿上一级的袋子当材料）对得上。
 */
public class AmmoTierItem extends Item {

    /**
     * 每级的风味文案（2026-11-08 主人写的）。
     * 钻石那句的「稀世珍宝」用逐字换色做了彩虹效果。
     */
    private static final String[][] FLAVOR = {
            {},
            {
                    "message.tacz_ammodata.pouch.flavor.1.1",
                    "message.tacz_ammodata.pouch.flavor.1.2",
            },
            {
                    "message.tacz_ammodata.pouch.flavor.2.1",
                    "message.tacz_ammodata.pouch.flavor.2.2",
            },
            {
                    "message.tacz_ammodata.pouch.flavor.3.1",
                    "message.tacz_ammodata.pouch.flavor.3.2",
                    "message.tacz_ammodata.pouch.flavor.3.3",
            },
            {
                    "message.tacz_ammodata.pouch.flavor.4.1",
                    "message.tacz_ammodata.pouch.flavor.4.2",
                    "message.tacz_ammodata.pouch.flavor.4.3",
            },
            {
                    "message.tacz_ammodata.pouch.flavor.5.1",
                    "message.tacz_ammodata.pouch.flavor.5.2",
                    "message.tacz_ammodata.pouch.flavor.5.3",
            },
    };


    /** 这个袋子能把弹药袋升到第几级（1=铜 2=铁 3=金 4=钻石 5=下界合金） */
    private final int targetTier;

    public AmmoTierItem(Properties properties, int targetTier) {
        // 可堆叠：每件都一样，没有各自的 NBT（跟补给包不一样，别学它 stacksTo(1)）
        super(properties.stacksTo(16));
        this.targetTier = Math.max(1, Math.min(targetTier, 5));
    }

    public int getTargetTier() {
        return targetTier;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack bag = player.getItemInHand(hand);

        // 目标：副手那把枪的类别
        ItemStack gunStack = player.getOffhandItem();
        AmmoCategory cat = AmmoCategory.ofGun(gunStack);

        if (level.isClientSide()) {
            return InteractionResultHolder.success(bag);
        }
        if (!(player instanceof ServerPlayer sp)) {
            return InteractionResultHolder.success(bag);
        }
        if (player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.fail(bag);
        }

        if (cat == null) {
            sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.pouch.need_gun")
                    .withStyle(ChatFormatting.GRAY), true);
            return InteractionResultHolder.fail(bag);
        }

        int current = AmmoDataStore.getTier(sp, cat);
        if (current >= targetTier) {
            sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.pouch.already", cat.displayNameComponent(), Config.tierNameComponent(current))
                    .withStyle(ChatFormatting.YELLOW), true);
            return InteractionResultHolder.fail(bag);
        }
        if (current != targetTier - 1) {
            sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.pouch.must_upgrade_first", cat.displayNameComponent(), Config.tierNameComponent(current), Config.tierNameComponent(targetTier - 1))
                    .withStyle(ChatFormatting.YELLOW), true);
            return InteractionResultHolder.fail(bag);
        }

        // ===== 升！ =====
        int oldCap = AmmoDataStore.capacity(sp, cat);
        AmmoDataStore.setTier(sp, cat, targetTier);
        int newCap = AmmoDataStore.capacity(sp, cat);

        // 创造模式白嫖，不扣物品
        if (!sp.isCreative()) {
            bag.shrink(1);
        }

        // 枪上的 MaxDummyAmmo 还是老上限，得抄一遍新的，
        // 否则 TaCZ 那边显示的上限要等下次 tick 才跟上（会闪一下）
        ReloadHandler.syncGunsToTable(sp);
        AmmoNetwork.syncAll(sp);

        level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                SoundEvents.ARMOR_EQUIP_IRON, SoundSource.PLAYERS, 0.9F, 1.2F);

        sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.pouch.upgraded", cat.displayNameComponent(), Config.tierNameComponent(targetTier), oldCap, newCap)
                .withStyle(ChatFormatting.GREEN), true);
        sp.getCooldowns().addCooldown(this, 10);

        if (Config.logReload) {
            TaczAmmoData.LOGGER.info("[弹药数据] {} 用弹药扩容包把 {} 升到 {}级，容量 {} → {}",
                    sp.getName().getString(), cat.displayName,
                    Config.tierName(targetTier), oldCap, newCap);
        }
        return InteractionResultHolder.success(bag);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.pouch.upgrade_to", Config.tierNameComponent(targetTier))
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.pouch.how_to")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.pouch.in_order")
                .withStyle(ChatFormatting.DARK_GRAY));
        for (String line : FLAVOR[Math.max(0, Math.min(targetTier, 5))]) {
            tooltip.add(Component.translatable(line).withStyle(ChatFormatting.WHITE));
        }
        if (targetTier == 5) {
            tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.pouch.netherite_bonus"));
        }
    }
}
