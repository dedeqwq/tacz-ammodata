package com.dsh.taczammodata;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * <b>全类型创造弹药盒</b> —— 放在背包里就生效，不用手持。
 *
 * <h2>怎么用</h2>
 * 塞进背包（快捷栏、背包格都行），**所有口径立刻无限**。扔掉盒子效果立刻消失。
 *
 * <h2>为什么不消耗、不绑定</h2>
 * 主人定的：这个就是「全解锁」道具，本身不需要消耗。
 * 而且不存盘 —— 每次现查背包，玩家扔掉盒子就自然失效，不用写额外的同步逻辑。
 *
 * <h2>和单类型的区别</h2>
 * <table border="1">
 *   <tr><th></th><th>单类型</th><th>全类型</th></tr>
 *   <tr><td>用法</td><td>主手盒子 + 副手拿枪，右键</td><td>放背包就行</td></tr>
 *   <tr><td>消耗</td><td>是（用掉就没了）</td><td>否（一直在）</td></tr>
 *   <tr><td>范围</td><td>一个口径</td><td>全部口径</td></tr>
 *   <tr><td>存盘</td><td>是（永久解锁）</td><td>否（扔掉就失效）</td></tr>
 * </table>
 */
public class CreativeAmmoBoxAllItem extends Item {

    public CreativeAmmoBoxAllItem(Properties props) {
        super(props.stacksTo(1));
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tips, TooltipFlag flag) {
        tips.add(Component.translatable("tooltip.tacz_ammodata.creative_ammo_box_all.1"));
        tips.add(Component.translatable("tooltip.tacz_ammodata.creative_ammo_box_all.2"));
        tips.add(Component.translatable("tooltip.tacz_ammodata.creative_ammo_box_all.3"));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        // 附魔光效，一眼看出是特殊道具
        return true;
    }
}
