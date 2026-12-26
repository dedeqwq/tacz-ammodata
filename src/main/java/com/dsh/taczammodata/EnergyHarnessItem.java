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
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 背包电源 —— 装上之后能量武器走电量。
 *
 * ===== 2026-11-08 改版（主人实测充电台充不进去）=====
 *
 * 旧版：用一次就变成玩家身上的等级，物品消失 → 充电台「往物品里充电」，我们身上没东西可充。
 * 新版：**物品留着，自带 Forge 能量能力**（IEnergyStorage）。
 *   - 充电台 / 能量立方 会直接给它充电（Mekanism 的充能逻辑就是遍历背包物品）
 *   - 我们每 tick 把它里面的电倒进玩家的能量池（{@link EnergyStore}）
 *
 * 所以现在挂带既是「等级证书」，也是「电池」。
 *
 * ===== 2026-11-16 再改（主人定稿）：装上后一律消耗 =====
 *
 * ⚠️ 上面「物品留着」那套**已经作废**：现在五档电源装上后都和扩容包一样消耗掉，
 * 等级记在玩家身上（消耗规则见 {@link #use}）。
 * 拆下来由 {@link AmmoDetachItem#detachEnergy} 退回同档电源（2026-12-14 起）。
 */
public class EnergyHarnessItem extends Item {

    /** 每级风味文案（0=基础 1=铁 2=金 3=钻石 4=下界合金），主人 2026-11-08 写的 */
    private static final String[][] FLAVOR = {
            {},
            {
                    "message.tacz_ammodata.harness.flavor.1.1",
                    "message.tacz_ammodata.harness.flavor.1.2",
            },
            {
                    "message.tacz_ammodata.harness.flavor.2.1",
                    "message.tacz_ammodata.harness.flavor.2.2",
                    "message.tacz_ammodata.harness.flavor.2.3",
            },
            {
                    "message.tacz_ammodata.harness.flavor.3.1",
                    "message.tacz_ammodata.harness.flavor.3.2",
                    "message.tacz_ammodata.harness.flavor.3.3",
                    "message.tacz_ammodata.harness.flavor.3.4",
            },
            {
                    "message.tacz_ammodata.harness.flavor.4.1",
                    "message.tacz_ammodata.harness.flavor.4.2",
                    "message.tacz_ammodata.harness.flavor.4.3",
                    "message.tacz_ammodata.harness.flavor.4.4",
            },
    };


    private static final String KEY_ENERGY = "Energy";

    private final int targetTier;

    public EnergyHarnessItem(Properties properties, int targetTier) {
        super(properties.stacksTo(1));
        this.targetTier = Math.max(0, Math.min(targetTier, 4));
    }

    public int getTargetTier() {
        return targetTier;
    }

    public int capacity() {
        return Config.energyCapacity(targetTier);
    }

    // ==================== 物品自带的电量 ====================

    public int getStored(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : Math.max(0, Math.min(tag.getInt(KEY_ENERGY), capacity()));
    }

    public void setStored(ItemStack stack, int rf) {
        stack.getOrCreateTag().putInt(KEY_ENERGY, Math.max(0, Math.min(rf, capacity())));
    }

    /** 把物品里的电抽出来（给能量池用） */
    public int drain(ItemStack stack, int max) {
        int stored = getStored(stack);
        int move = Math.min(stored, Math.max(0, max));
        if (move > 0) {
            setStored(stack, stored - move);
        }
        return move;
    }

    @Override
    public @Nullable ICapabilityProvider initCapabilities(ItemStack stack, @Nullable CompoundTag nbt) {
        return new HarnessCapabilityProvider(this, stack);
    }

    /**
     * 能量能力提供者 —— **必须是具名静态内部类**。
     *
     * 2026-11-09 崩溃教训：原来写成匿名 `ICapabilityProvider` + 匿名 `IEnergyStorage`，
     * 编出来是 `EnergyHarnessItem$1` 和 `$1$1`。jar 里明明有这俩 class、
     * 本地 javap 也能解析，但 Forge 的 ModuleClassLoader 运行时就是
     * `NoClassDefFoundError: EnergyHarnessItem$1$1`（新地图一进就崩）。
     * 换成具名静态内部类后类名不再是编译器自动编号，绕开这个坑。
     */
    private static final class HarnessCapabilityProvider implements ICapabilityProvider {
        private final EnergyHarnessItem item;
        private final ItemStack stack;
        private final LazyOptional<IEnergyStorage> holder;

        private HarnessCapabilityProvider(EnergyHarnessItem item, ItemStack stack) {
            this.item = item;
            this.stack = stack;
            this.holder = LazyOptional.of(() -> new HarnessEnergyStorage(item, stack));
        }

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable net.minecraft.core.Direction side) {
            return cap == ForgeCapabilities.ENERGY ? holder.cast() : LazyOptional.empty();
        }
    }

    /** 背包电源的 IEnergyStorage 实现（同样不用匿名类） */
    private static final class HarnessEnergyStorage implements IEnergyStorage {
        private final EnergyHarnessItem item;
        private final ItemStack stack;

        private HarnessEnergyStorage(EnergyHarnessItem item, ItemStack stack) {
            this.item = item;
            this.stack = stack;
        }

        @Override
        public int receiveEnergy(int maxReceive, boolean simulate) {
            int space = item.capacity() - item.getStored(stack);
            int add = Math.min(space, Math.max(0, maxReceive));
            if (add > 0 && !simulate) {
                item.setStored(stack, item.getStored(stack) + add);
            }
            return add;
        }

        @Override
        public int extractEnergy(int maxExtract, boolean simulate) {
            int stored = item.getStored(stack);
            int take = Math.min(stored, Math.max(0, maxExtract));
            if (take > 0 && !simulate) {
                item.setStored(stack, stored - take);
            }
            return take;
        }

        @Override
        public int getEnergyStored() {
            return item.getStored(stack);
        }

        @Override
        public int getMaxEnergyStored() {
            return item.capacity();
        }

        @Override
        public boolean canExtract() {
            return true;
        }

        @Override
        public boolean canReceive() {
            return true;
        }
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

        int cur = EnergyStore.getTier(sp);
        if (cur >= targetTier) {
            sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.harness.already", Config.tierNameComponent(cur))
                    .withStyle(ChatFormatting.YELLOW), true);
            return InteractionResultHolder.fail(stack);
        }
        if (cur != targetTier - 1) {
            sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.harness.need_previous", Config.tierNameComponent(targetTier - 1), cur < 0 ? net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.harness.none") : net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.harness.level_suffix", Config.tierNameComponent(cur)))
                    .withStyle(ChatFormatting.YELLOW), true);
            return InteractionResultHolder.fail(stack);
        }

        EnergyStore.setTier(sp, targetTier);

        // ===== 消耗规则（2026-11-16 主人定稿）=====
        //
        //   全部等级（基础 0 / 铁 1 / 金 2 / 钻 3 / 下界 4）→ **装上后一律消耗**。
        //
        //   和弹药袋（AmmoTierItem）完全一致的模型：
        //     · 物品是"一次性的升级凭证"
        //     · 等级记在玩家身上（EnergyStore.Tier），死了也不丢（death.keepTier）
        //     · 背包里没装的那件，死了就正常掉落
        //
        //   为什么不再"基础挂带保留"：
        //     主人原话 —— 「他和那个普通挂带一样，装备了之后等级可以升上去」。
        //     弹药袋就是这么做的（铜/铁/金/钻/下界都消耗），挂带跟它统一。
        //     电量来源不依赖身上带物品：背包里的通量容器/电容/电池，
        //     或者站在充电方块旁边，EnergyChargeHandler 本来就支持这些。
        if (!sp.isCreative()) {
            stack.shrink(1);
        }

        level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                SoundEvents.ARMOR_EQUIP_CHAIN, SoundSource.PLAYERS, 0.9F, 1.1F);

        sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.tacz_ammodata.harness.installed", Config.tierNameComponent(targetTier), EnergyStore.capacity(sp))
                .withStyle(ChatFormatting.AQUA), true);
        sp.getCooldowns().addCooldown(this, 10);

        if (Config.logReload) {
            TaczAmmoData.LOGGER.info("[弹药数据] {} 装上 {}级背包电源（上限 {} RF）",
                    sp.getName().getString(), Config.tierName(targetTier), EnergyStore.capacity(sp));
        }
        return InteractionResultHolder.success(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(targetTier == 0 ? net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.harness.entry") : net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.harness.upgrade_next")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.harness.charge", getStored(stack), capacity())
                .withStyle(ChatFormatting.GREEN));
        tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.harness.needs_power")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.harness.no_generation")
                .withStyle(ChatFormatting.DARK_GRAY));
        // 2026-12-23：这两条划掉的旧说明在 r6 搬语言文件时漏掉了，按原样补回来
        tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.harness.shortout.1")
                .withStyle(ChatFormatting.GRAY, ChatFormatting.STRIKETHROUGH));
        tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.harness.shortout.2")
                .withStyle(ChatFormatting.GRAY, ChatFormatting.STRIKETHROUGH));
        tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.tacz_ammodata.harness.how_to")
                .withStyle(ChatFormatting.DARK_GRAY));
        for (String line : FLAVOR[Math.max(0, Math.min(targetTier, 4))]) {
            tooltip.add(Component.translatable(line).withStyle(ChatFormatting.WHITE));
        }
    }
}
