package com.dsh.taczammodata;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 「这个玩家所在的环境到底有没有电」探测器。
 *
 * <h2>为什么需要这个</h2>
 * 有些整合包塞了一堆 fuel 枪（激光 / 等离子 / 电池弹），却一个能源模组都没装。
 * TaCZ 判定「能量枪」只看 {@code reload.type == FUEL}，不看环境，
 * 于是玩家捡到枪 → 换弹 → 要求 RF → 没处充 → 红字「电量不足」→ 这把枪永远废掉。
 *
 * 实测案例：整合包「逆转未来2.3.3」有 38 把 fuel 枪、220 个模组里 0 个能源模组。
 *
 * <h2>判定方法</h2>
 * 每 {@link Config#energyDetectInterval} tick 评估一次，以下三条**任一**成立就算「有电」：
 * <ol>
 *   <li>玩家自己的能量池（{@link EnergyStore}）里还有电</li>
 *   <li>背包里有物品带 {@code ForgeCapabilities.ENERGY} 且抽得动</li>
 *   <li>周围 {@link Config#energyChargeRadius} 格的方块带 ENERGY 且抽得动</li>
 * </ol>
 * 另外，只要 {@link EnergyChargeHandler} 在最近 {@link Config#energyDetectWindow}
 * tick 内真的充到过电，也记为有电（避免「电刚好用光」时误判成无电环境）。
 *
 * <p>判定结果是**每个玩家独立**的：服务器上有人家里有 Mekanism、有人在荒野，
 * 不能一刀切。
 *
 * <h2>注意</h2>
 * 这个类是「只读探测」，不会抽走任何电 —— 所有抽电调用都带 {@code simulate=true}。
 */
@Mod.EventBusSubscriber(modid = TaczAmmoData.MODID)
public final class EnergyProbe {

    /** 每个玩家上次「确认有电」的 tick */
    private static final Map<UUID, Long> LAST_POWERED = new HashMap<>();
    /** 每个玩家上次评估的 tick（用于节流） */
    private static final Map<UUID, Long> LAST_SCAN = new HashMap<>();

    private EnergyProbe() {
    }

    /** 由 {@link EnergyChargeHandler} 在真充到电时调用，记一笔「这里有电」 */
    static void markCharged(ServerPlayer player) {
        LAST_POWERED.put(player.getUUID(), (long) player.tickCount);
    }

    /** 玩家退出时清掉缓存 */
    static void forget(UUID id) {
        LAST_POWERED.remove(id);
        LAST_SCAN.remove(id);
    }

    /**
     * 这个玩家现在能不能用上电？
     *
     * <p>「有电」的含义是「换上能量枪之后，有办法把电搞进来」，
     * 不是「此刻电量 > 0」—— 后者会让玩家打完最后一发就被判成无电环境。
     */
    public static boolean hasPowerEnvironment(ServerPlayer player) {
        if (!Config.energyAutoDetect) {
            return true;   // 关掉检测 = 永远当作有电，维持旧行为
        }
        UUID id = player.getUUID();
        long now = player.tickCount;

        // 节流：没到间隔就复用上次结论
        Long lastScan = LAST_SCAN.get(id);
        if (lastScan != null && now - lastScan < Config.energyDetectInterval) {
            return isRecentPowered(id, now);
        }
        LAST_SCAN.put(id, now);

        // ① 能量池里有电
        if (EnergyStore.get(player) > 0) {
            LAST_POWERED.put(id, now);
            return true;
        }

        // ② 背包里有能抽电的物品
        if (Config.energyFromItems && hasEnergyItem(player)) {
            LAST_POWERED.put(id, now);
            return true;
        }

        // ③ 周围有能抽电的方块
        if (Config.energyFromBlocks && hasEnergyBlockNearby(player)) {
            LAST_POWERED.put(id, now);
            return true;
        }

        // ④ 最近真的充到过电（防止刚好用完那一下误判）
        return isRecentPowered(id, now);
    }

    /** 最近一次「确认有电」是否还在窗口内 */
    private static boolean isRecentPowered(UUID id, long now) {
        Long at = LAST_POWERED.get(id);
        if (at == null) {
            return false;
        }
        // 玩家 tickCount 会随重生重置，负数差值当作过期
        long delta = now - at;
        if (delta < 0) {
            LAST_POWERED.remove(id);
            return false;
        }
        return delta <= Config.energyDetectWindow;
    }

    /** 背包里有没有能抽电的物品（只空转，不真抽） */
    private static boolean hasEnergyItem(ServerPlayer player) {
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            IEnergyStorage storage = stack.getCapability(ForgeCapabilities.ENERGY, null).orElse(null);
            if (storage == null) {
                continue;
            }
            if (storage.getEnergyStored() > 0 && storage.extractEnergy(1, true) > 0) {
                return true;
            }
        }
        return false;
    }

    /** 周围有没有能抽电的方块（只空转，不真抽） */
    private static boolean hasEnergyBlockNearby(ServerPlayer player) {
        int r = Math.max(0, Config.energyChargeRadius);
        BlockPos base = player.blockPosition();
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    BlockPos p = base.offset(dx, dy, dz);
                    BlockEntity be = player.level().getBlockEntity(p);
                    if (be == null) {
                        continue;
                    }
                    IEnergyStorage storage = be.getCapability(ForgeCapabilities.ENERGY, null).orElse(null);
                    if (storage == null) {
                        continue;
                    }
                    if (storage.getEnergyStored() > 0 && storage.extractEnergy(1, true) > 0) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** 玩家登出时清缓存，避免 UUID 复用导致误判 */
    @SubscribeEvent
    public static void onPlayerLogout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            forget(sp.getUUID());
        }
    }

    /** 玩家重生时 tickCount 归零，缓存要清掉 */
    @SubscribeEvent
    public static void onClone(net.minecraftforge.event.entity.player.PlayerEvent.Clone event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            LAST_POWERED.remove(sp.getUUID());
            LAST_SCAN.remove(sp.getUUID());
        }
    }
}
