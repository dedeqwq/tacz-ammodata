package com.dsh.taczammodata;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.resource.index.CommonGunIndex;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.loading.FMLPaths;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 特殊池（2026-12-08，从「能量枪无电降级池」升级而来）。
 *
 * <h2>这是什么</h2>
 * 一条**隐藏的弹药条**：不在 {@link AmmoCategory} 那 8 类里，所以弹药箱 / HUD /
 * 弹药袋升级链上**全都看不到它**，但它在后台真实存在、真实扣点。
 *
 * <h2>为什么需要</h2>
 * 有些枪的弹药没法塞进 8 类体系：
 * <ul>
 *   <li><b>能量枪</b>：口径是电池/纳米/核心，整合包没装能源模组时充不上电，
 *       退回 8 类表又会按 {@code ammo_weights} 扣点 —— 能量弹造价是普通弹的 5~10 倍，
 *       权重却一样（甚至落进 fallback=1），出现「基础挂带塞 135 发」的荒唐情况</li>
 *   <li><b>以后任何特殊枪</b>：口径对不上 8 类、或者不想让它污染普通弹药经济的，
 *       都能登记进来吃这条池</li>
 * </ul>
 *
 * <h2>怎么运作</h2>
 * <ul>
 *   <li>满池默认 100 点（{@code special.capacity}），**不可升级**，跟弹药袋等级无关</li>
 *   <li>**每次换弹按口径扣固定点数**，不是按发数扣 —— 这样 800 发大弹匣和单发枪一样对待</li>
 *   <li>扣点表 {@code config/tacz_ammodata/special_pool.json}，键是弹药口径
 *       （{@code namespace:path}），值是每次换弹扣几点</li>
 *   <li>没登记的口径按 {@code special.defaultCost} 算（默认 10）</li>
 * </ul>
 *
 * <h2>怎么补</h2>
 * <ul>
 *   <li><b>弹药箱</b>：点「全部补满」且 8 类都吃饱后，剩下的零头自动补进来（1:1）</li>
 *   <li><b>补给包</b>：扫描快捷栏时给特殊枪补这条池</li>
 *   <li>界面上**永远不出现**，玩家看到的就是「8 类全满 + 特殊枪能用」</li>
 * </ul>
 */
public final class SpecialPool {

    /** NBT 根（跟电量共用，方便死亡规则一起处理） */
    public static final String ROOT_KEY = EnergyStore.ROOT_KEY;
    /** NBT 键：池点数 */
    public static final String KEY_POINTS = "SpecialPool";

    // ==================== 扣点表 ====================

    /** 口径 -> 每次换弹扣点 */
    private static final Map<String, Integer> COSTS = new HashMap<>();

    /**
     * 按枪覆盖：枪 id -> 这把枪每次换弹扣几点（**优先于口径**）。
     *
     * <p>2026-12-09 加的。起因：{@code wz:hvpc}（高压电池）被两把枪共用 ——
     * {@code nmw3:stormender} 是原版无限换弹的充能炮，{@code jak:jak_deathmarch}
     * 是普通 30 发弹匣；一个口径一个价根本没法同时满足。
     *
     * <p>同理 {@code applied_armorer:fluix_battery} 被两把外骨骼共用
     * （EMG-原型 100 发 / HMG-22 80 发），也是这个毛病。
     *
     * <p>所以照 {@code gun_overrides.json}（权重那套）的做法再开一张表，
     * **同样放在 config 里，整合包作者能改**。
     */
    private static final Map<String, Integer> GUN_COSTS = new HashMap<>();

    private static final String RESOURCE = "/data/tacz_ammodata/special_pool.json";
    private static final String FILE_NAME = "special_pool.json";

    private static final String GUN_RESOURCE = "/data/tacz_ammodata/special_guns.json";
    private static final String GUN_FILE_NAME = "special_guns.json";
    private static boolean loaded = false;

    private SpecialPool() {
    }

    /** 配置目录里的扣点表路径 */
    public static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve("tacz_ammodata").resolve(FILE_NAME);
    }

    /** 配置目录里的「按枪覆盖」表路径 */
    public static Path gunFile() {
        return FMLPaths.CONFIGDIR.get().resolve("tacz_ammodata").resolve(GUN_FILE_NAME);
    }

    /** 重读扣点表（{@code /ammodata weights reload} 会调） */
    public static synchronized void reload() {
        COSTS.clear();
        GUN_COSTS.clear();
        Path file = file();
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                String json;
                try (InputStream in = SpecialPool.class.getResourceAsStream(RESOURCE)) {
                    json = in == null ? "{}" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
                Files.writeString(file, json, StandardCharsets.UTF_8);
            }
            try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                com.google.gson.JsonElement root = com.google.gson.JsonParser.parseReader(r);
                if (root.isJsonObject()) {
                    for (Map.Entry<String, com.google.gson.JsonElement> e : root.getAsJsonObject().entrySet()) {
                        if (e.getKey().startsWith("_")) {
                            continue;   // 说明性字段
                        }
                        if (e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isNumber()) {
                            COSTS.put(e.getKey(), Math.max(1, e.getValue().getAsInt()));
                        }
                    }
                }
            }
            TaczAmmoData.LOGGER.info("[弹药数据] 特殊池扣点表已载入：{} 条（{}）", COSTS.size(), file);
        } catch (Exception e) {
            TaczAmmoData.LOGGER.error("[弹药数据] 特殊池扣点表读取失败，用默认值：{}", file, e);
            COSTS.clear();
        }
        reloadGunCosts();
        loaded = true;
    }

    /** 读「按枪覆盖」表；文件不存在就先从 jar 里拷一份出来 */
    private static void reloadGunCosts() {
        Path file = gunFile();
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                String json;
                try (InputStream in = SpecialPool.class.getResourceAsStream(GUN_RESOURCE)) {
                    json = in == null ? "{}" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
                Files.writeString(file, json, StandardCharsets.UTF_8);
            }
            try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                com.google.gson.JsonElement root = com.google.gson.JsonParser.parseReader(r);
                if (root.isJsonObject()) {
                    for (Map.Entry<String, com.google.gson.JsonElement> e : root.getAsJsonObject().entrySet()) {
                        if (e.getKey().startsWith("_")) {
                            continue;
                        }
                        if (e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isNumber()) {
                            GUN_COSTS.put(e.getKey(), Math.max(1, e.getValue().getAsInt()));
                        }
                    }
                }
            }
            TaczAmmoData.LOGGER.info("[弹药数据] 特殊池按枪覆盖已载入：{} 条（{}）", GUN_COSTS.size(), file);
        } catch (Exception e) {
            TaczAmmoData.LOGGER.error("[弹药数据] 特殊池按枪覆盖读取失败：{}", file, e);
            GUN_COSTS.clear();
        }
    }

    private static synchronized void ensureLoaded() {
        if (!loaded) {
            reload();
        }
    }

    /** 这个口径是不是登记过（登记过 = 吃特殊池，不走 8 类弹药表） */
    public static boolean isRegistered(@Nullable ResourceLocation ammoId) {
        if (ammoId == null) {
            return false;
        }
        ensureLoaded();
        return COSTS.containsKey(ammoId.toString());
    }

    /** 这个口径每次换弹扣几点（没登记 = 默认值） */
    public static int costOf(@Nullable ResourceLocation ammoId) {
        if (ammoId == null) {
            return Config.specialDefaultCost;
        }
        ensureLoaded();
        return COSTS.getOrDefault(ammoId.toString(), Config.specialDefaultCost);
    }

    /**
     * **这把枪**每次换弹扣几点。
     *
     * <p>查表顺序（2026-12-09 加第一层）：
     * <ol>
     *   <li>{@code special_guns.json} 里按**枪 id** 登记的值 —— 最高优先，
     *       用来给共用同一口径的两把枪分开定价</li>
     *   <li>否则按口径查 {@code special_pool.json}</li>
     * </ol>
     */
    public static int costOfGun(ItemStack gun) {
        IGun api = gun == null || gun.isEmpty() ? null : IGun.getIGunOrNull(gun);
        if (api != null) {
            ResourceLocation gid = api.getGunId(gun);
            if (gid != null) {
                ensureLoaded();
                Integer perGun = GUN_COSTS.get(gid.toString());
                if (perGun != null) {
                    return perGun;
                }
            }
        }
        return costOf(ammoIdOf(gun));
    }

    /** 这把枪有没有单独的扣点覆盖（调试用） */
    public static boolean hasGunCostOverride(ItemStack gun) {
        IGun api = gun == null || gun.isEmpty() ? null : IGun.getIGunOrNull(gun);
        if (api == null) {
            return false;
        }
        ResourceLocation gid = api.getGunId(gun);
        if (gid == null) {
            return false;
        }
        ensureLoaded();
        return GUN_COSTS.containsKey(gid.toString());
    }

    /** 表里登记了多少条（命令回显用） */
    public static int size() {
        ensureLoaded();
        return COSTS.size();
    }

    /** 按枪覆盖表里登记了多少条（命令回显用） */
    public static int sizeGun() {
        ensureLoaded();
        return GUN_COSTS.size();
    }

    // ==================== 枪 → 口径 ====================

    /** 一把枪用的弹药口径 */
    @Nullable
    public static ResourceLocation ammoIdOf(ItemStack gun) {
        IGun api = IGun.getIGunOrNull(gun);
        if (api == null) {
            return null;
        }
        return TimelessAPI.getCommonGunIndex(api.getGunId(gun))
                .map(idx -> idx.getGunData().getAmmoId())
                .orElse(null);
    }

    /**
     * 这把枪该不该吃特殊池。
     *
     * <p>判定顺序：
     * <ol>
     *   <li>口径在 {@code special_pool.json} 里登记过 → 吃（**最高优先级**，
     *       这样以后想把某把普通枪也塞进来，改 json 就行，不用改代码）</li>
     *   <li>枪 id 在 {@code special_guns.json} 里登记过 → 吃（2026-12-09 加：
     *       只给单把枪定特殊价，不带动同口径的其他枪）</li>
     *   <li>否则看它是不是能量枪（fuel 换弹 / 电池口径）→ 吃</li>
     * </ol>
     */
    public static boolean handles(ItemStack gun) {
        if (gun == null || gun.isEmpty()) {
            return false;
        }
        ResourceLocation ammoId = ammoIdOf(gun);
        if (isRegistered(ammoId)) {
            return true;
        }
        if (hasGunCostOverride(gun)) {
            return true;
        }
        return ReloadHandler.isEnergyGun(gun);
    }

    // ==================== 存点 ====================

    /** 池容量（固定，不受等级影响） */
    public static int capacity() {
        return Math.max(1, Config.specialCapacity);
    }

    private static CompoundTag root(Player player, boolean create) {
        CompoundTag main = player.getPersistentData();
        if (!main.contains(ROOT_KEY) && create) {
            main.put(ROOT_KEY, new CompoundTag());
        }
        return main.getCompound(ROOT_KEY);
    }

    public static int get(Player player) {
        return Math.max(0, root(player, false).getInt(KEY_POINTS));
    }

    /**
     * 读取池点数，**没初始化过就给满池**（2026-12-08 补）。
     *
     * <p>⚠️ 这条是「默认就有 100 点」的实现点。以前新玩家进来是 0，
     * 表现就是「能量枪一发都换不了、弹药箱看不出补没补」。
     * 现在第一次读到就用 {@link #capacity()} 填满并落盘。
     */
    public static int getOrInit(Player player) {
        CompoundTag tag = root(player, true);
        if (!tag.contains(KEY_POINTS)) {
            int cap = capacity();
            tag.putInt(KEY_POINTS, cap);
            return cap;
        }
        return Math.max(0, tag.getInt(KEY_POINTS));
    }

    public static void set(Player player, int points) {
        root(player, true).putInt(KEY_POINTS, Math.max(0, Math.min(points, capacity())));
    }

    /** 加点，返回实际加进去多少 */
    public static int add(Player player, int points) {
        if (points <= 0) {
            return 0;
        }
        int before = getOrInit(player);
        set(player, before + points);
        return get(player) - before;
    }

    /** 扣点，不够则一点不扣并返回 false */
    public static boolean consume(Player player, int points) {
        if (points <= 0) {
            return true;
        }
        int cur = getOrInit(player);
        if (cur < points) {
            return false;
        }
        set(player, cur - points);
        return true;
    }

    /** 还差多少才满 */
    public static int lack(Player player) {
        return Math.max(0, capacity() - getOrInit(player));
    }

    /** 满池能换几次（HUD 上限） */
    public static int maxReloads(int cost) {
        return Math.max(1, capacity() / Math.max(1, cost));
    }

    /** 当前还能换几次（HUD 数字） */
    public static int availableReloads(Player player, int cost) {
        return get(player) / Math.max(1, cost);
    }

    /** 死亡规则：清掉存量 */
    public static void strip(CompoundTag tag) {
        if (tag != null) {
            // 2026-12-26 修：原来 remove 掉这个键，下一次 getOrInit 看到键不在，
            //   会当成「没初始化过的新玩家」直接给满池 —— 掉落模式死一次反而白送一整池。
            //   现在写成 0：键还在，getOrInit 不会再发。
            tag.putInt(KEY_POINTS, 0);
        }
    }

    // ==================== 创造盒联动（2026-12-08 补）====================
    //
    // ⚠️ 这条路以前完全没接。创造弹药盒只认 AmmoCategory 那 8 类，
    //   特殊枪不属于任何一类，所以：装了全类型盒 / 单枪盒的玩家拿了能量枪，
    //   照样被扣特殊池 —— 表现就是「我有创造盒，怎么还是没子弹」。
    //
    // 现在的语义：
    //   · 全类型盒      → 所有特殊枪无限（不扣点）
    //   · 单枪盒绑过这把 → 这把枪无限（不扣点）
    //   · 单类型盒      → 2026-12-19 起解锁「特殊枪这一类」，所有特殊枪无限（见 CreativeAmmoData）
    //                       以前是对特殊枪无效，盒子还会被白消耗掉
    //
    // 2026-12-19：创造解锁对能量枪也管「电」那条路了 —— ReloadHandler.tickEnergyGun 里
    //   创造解锁 = 不收电。以前只管特殊池这条路（没电免费、有电照扣），一换环境消耗就变。

    /** 这把特殊枪是不是被创造盒判成无限了（无限时不该扣点） */
    public static boolean isInfinite(Player player, ItemStack gun) {
        if (gun == null || gun.isEmpty()) {
            return false;
        }
        IGun api = IGun.getIGunOrNull(gun);
        if (api == null) {
            return false;
        }
        return CreativeAmmoData.isSpecialInfinite(player, api.getGunId(gun));
    }
}
