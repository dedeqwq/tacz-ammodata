package com.dsh.taczammodata;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import java.util.List;

/**
 * 弹药台方块对应的物品 —— 只多做一件事：在 tooltip 里写清「怕火」。
 *
 * 2026-11-09 主人要求：弹药台的说明里必须提醒，
 * 放置时周围不准有任何可燃/热源，否则会过热爆炸。
 */
public class AmmoStationBlockItem extends BlockItem {

    public AmmoStationBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("tooltip.tacz_ammodata.station.3"));
        // 2026-11-09 主人要的创造专属「整活」提示
        tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.station.creative_only")
                .withStyle(ChatFormatting.RED));
        tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.station.prefer_portable")
                .withStyle(ChatFormatting.GRAY));
        // 2026-12-10 主人要的：两条爆炸路径都关掉时，所有弹药箱都挂这一串提示，
        //   原来那几句「容易炸到自己的家 / 站远点」在关掉后就是假的，必须撤掉。
        if (Config.stationExplosionDisabled()) {
            tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.station.blast_off")
                    .withStyle(ChatFormatting.AQUA));
            tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.station.blast_off_hint")
                    .withStyle(ChatFormatting.GRAY));
        } else if (!Config.stationDetonateChain) {
            // 默认就是这一档：只会被火烧炸，苦力怕炸不连带
            tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.station.chain_off")
                    .withStyle(ChatFormatting.YELLOW));
            tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.station.chain_off_hint")
                    .withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.station.not_recommended")
                    .withStyle(ChatFormatting.RED));
            tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.station.stubborn_1")
                    .withStyle(ChatFormatting.RED));
            tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.station.stubborn_2")
                    .withStyle(ChatFormatting.RED));
        }
    }
}