package com.dsh.taczammodata;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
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
 * 弹药台（物品）—— 右键「一键把所有弹药表补满」。
 *
 * 主人原话：「去专门的弹药台里一键获取所有的弹药」。
 * 用 SF2403 的物资箱贴图。
 */
public class AmmoStationItem extends Item {

    public AmmoStationItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide()) {
            return InteractionResultHolder.success(stack);
        }

        // 便携版：副手拿着补给包 → 先灌包；否则补满玩家的弹药表
        ItemStack off = player.getOffhandItem();
        if (off.getItem() instanceof EmergencyPackItem pack) {
            int added = pack.fillFull(off);
            if (player instanceof ServerPlayer sp) {
                AmmoNetwork.syncAll(sp);
            }
            // 2026-12-19 修：lang 里的 § 颜色码管不到占位符后面的字，灌满那条的颜色在这儿给
            player.displayClientMessage(added > 0 ? net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.station_tool.packs_filled", off.getCount(), added)
                    .withStyle(net.minecraft.ChatFormatting.GREEN) : pack.isFull(off) ? net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.station_tool.full") : net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.station_tool.tin_must_empty"), true);
            player.getCooldowns().addCooldown(this, Config.stationCooldownTicks);
            return InteractionResultHolder.success(stack);
        }

        int filled = AmmoDataStore.refillAll(player);

        // 2026-12-08 修：便携版也漏了特殊池，和方块版同一个毛病。
        //   「一键补满」得把能量枪那 11 条口径一起算上，否则手持能量枪右键就是空操作。
        int spCap = SpecialPool.capacity();
        int spBefore = SpecialPool.getOrInit(player);
        int spAdded = 0;
        if (Config.specialCrateFill && spBefore < spCap) {
            SpecialPool.set(player, spCap);
            spAdded = spCap - spBefore;
        }

        if (player instanceof ServerPlayer sp) {
            AmmoNetwork.syncAll(sp);
        }

        if (Config.logReload) {
            TaczAmmoData.LOGGER.info("[弹药台] 玩家 {} 补满 {}/{} 类弹药表，特殊池 +{} → {}/{}",
                    player.getName().getString(), filled, AmmoCategory.values().length,
                    spAdded, SpecialPool.get(player), spCap);
        }
        if (spAdded > 0) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.station_tool.refilled_tables", filled)
                    .withStyle(net.minecraft.ChatFormatting.GREEN), true);
        } else {
            player.displayClientMessage(
                    Component.translatable("msg.tacz_ammodata.station_filled",
                            filled, AmmoCategory.values().length), true);
        }

        player.getCooldowns().addCooldown(this, Config.stationCooldownTicks);
        return InteractionResultHolder.success(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.tacz_ammodata.station.1"));
        tooltip.add(Component.translatable("tooltip.tacz_ammodata.station.2"));
        // 2026-12-10：便携版本身不会炸，殉爆关掉后更不该挂恐吓文案
        if (Config.stationExplosionDisabled()) {
            tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.station_tool.blast_off")
                    .withStyle(ChatFormatting.AQUA));
        } else {
            tooltip.add(Component.translatable("tooltip.tacz_ammodata.station.3"));
        }
        tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.station_tool.is_portable")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.station_tool.still_curious")
                .withStyle(ChatFormatting.RED));
    }
}