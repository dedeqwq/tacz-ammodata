package com.dsh.taczammodata;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.util.AttachmentDataUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * 枪械/弹药相关的小工具。
 */
public final class GunHelper {

    private GunHelper() {
    }

    /** 取出枪对应的 GunData（拿口径、容量用） */
    @Nullable
    public static GunData getGunData(ItemStack gunItem) {
        IGun gun = IGun.getIGunOrNull(gunItem);
        if (gun == null) {
            return null;
        }
        ResourceLocation gunId = gun.getGunId(gunItem);
        if (gunId == null) {
            return null;
        }
        Optional<CommonGunIndex> index = TimelessAPI.getCommonGunIndex(gunId);
        return index.map(CommonGunIndex::getGunData).orElse(null);
    }

    /** 枪使用的口径（ammoId） */
    @Nullable
    public static ResourceLocation getAmmoId(ItemStack gunItem) {
        GunData data = getGunData(gunItem);
        return data == null ? null : data.getAmmoId();
    }

    /**
     * 枪的显示名，给服务端发提示用（2026-12-19）。
     *
     * 枪名在客户端资源包里，服务端拿不到；但注册文件（index/guns）的 name 字段就是语言键，
     * 两边都读得到。所以这里只包一个可翻译组件，塞进提示里让客户端按自己的语言翻。
     * 枪包没写语言文件时，客户端显示的就是那个键本身，和 TaCZ 自己物品栏里的显示一致。
     * 找不到这把枪的注册信息（正常不会）才退回内部编号。
     */
    public static MutableComponent gunNameComponent(ResourceLocation gunId) {
        if (gunId != null) {
            Optional<CommonGunIndex> index = TimelessAPI.getCommonGunIndex(gunId);
            if (index.isPresent()) {
                String key = index.get().getPojo().getName();
                if (key != null && !key.isEmpty()) {
                    return Component.translatable(key);
                }
            }
        }
        return Component.literal(String.valueOf(gunId));
    }

    /**
     * 给塞进 lang 占位符的参数上色（2026-12-19 修，主人发现的「括号一半灰一半白」）。
     *
     * MC 的规矩：lang 里写的 § 颜色码只在同一段字面量里生效，管不到 %s 里塞进来的参数
     * （TranslatableContents 是把每一段字面量、每个参数分别拿同一个基础样式去画的）。
     * 所以「§b%s §7已经…」里那个名字不会变青，得在这儿单独上色。
     * 传组件就套一层颜色（动的是副本）；传字符串 / 数字就包成字面量。
     */
    public static MutableComponent colored(net.minecraft.ChatFormatting color, Object text) {
        MutableComponent component = text instanceof Component c ? c.copy() : Component.literal(String.valueOf(text));
        return component.withStyle(color);
    }

    /**
     * 这把枪一次装填需要多少发（考虑扩容弹匣配件）。
     * 这就是「换弹要扣多少弹药数据」。
     */
    public static int getMagazineSize(ItemStack gunItem) {
        GunData data = getGunData(gunItem);
        if (data == null) {
            return 0;
        }
        try {
            return AttachmentDataUtils.getAmmoCountWithAttachment(gunItem, data);
        } catch (Throwable t) {
            // 万一 API 签名有差异，退回基础容量，别让换弹直接崩掉
            return data.getAmmoAmount();
        }
    }

    /** 当前枪里还有多少发 */
    public static int getCurrentAmmo(ItemStack gunItem) {
        IGun gun = IGun.getIGunOrNull(gunItem);
        return gun == null ? 0 : gun.getCurrentAmmoCount(gunItem);
    }

    /** 直接设置枪内弹药数 */
    public static void setCurrentAmmo(ItemStack gunItem, int count) {
        IGun gun = IGun.getIGunOrNull(gunItem);
        if (gun != null) {
            gun.setCurrentAmmoCount(gunItem, Math.max(0, count));
        }
    }

    /** 枪是否装了扩容弹匣（HUD 展示用） */
    public static boolean hasExtendedMag(ItemStack gunItem) {
        IGun gun = IGun.getIGunOrNull(gunItem);
        if (gun == null) {
            return false;
        }
        ResourceLocation id = gun.getAttachmentId(gunItem, AttachmentType.EXTENDED_MAG);
        return id != null && !id.equals(com.tacz.guns.api.DefaultAssets.EMPTY_ATTACHMENT_ID);
    }

    /** 是不是玩家本人（服务端判定，避免动到别的实体） */
    public static boolean isPlayer(LivingEntity entity) {
        return entity instanceof Player;
    }
}