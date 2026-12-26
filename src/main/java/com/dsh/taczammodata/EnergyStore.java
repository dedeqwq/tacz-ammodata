package com.dsh.taczammodata;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;

/**
 * 能量槽存储层（能量武器专用）。
 *
 *   TaczAmmoEnergy
 *     ├─ Tier   ：能量挂带等级（0~4，没这个 key = 还没装挂带）
 *     └─ Energy ：当前电量（RF，上限由等级决定）
 *
 * 和 {@link AmmoDataStore}（8 类实弹）完全分开：能量枪换弹扣这里，不扣弹药表。
 */
public final class EnergyStore {

    public static final String ROOT_KEY = "TaczAmmoEnergy";
    private static final String KEY_ENERGY = "Energy";
    private static final String KEY_TIER = "Tier";
    private static final String KEY_NANO = "NanoSamples";
    private static final String KEY_NANO_OK = "NanoUnlocked";
    private static final String KEY_HINTED = "NanoHinted";

    /** 解锁纳米通道要几个纳米弹药 —— 见 Config.nanoUnlockCount（2026-11-09 提成配置） */

    private EnergyStore() {
    }

    private static CompoundTag root(Player player, boolean create) {
        CompoundTag persistent = player.getPersistentData();
        if (!persistent.contains(ROOT_KEY)) {
            if (!create) {
                return new CompoundTag();
            }
            persistent.put(ROOT_KEY, new CompoundTag());
        }
        return persistent.getCompound(ROOT_KEY);
    }

    // ==================== 挂带 ====================

    /** 身上有没有装能量挂带 */
    public static boolean isUnlocked(Player player) {
        return root(player, false).contains(KEY_TIER);
    }

    /** 挂带等级 0~4（没装时返回 -1） */
    public static int getTier(Player player) {
        if (!isUnlocked(player)) {
            return -1;
        }
        return Math.max(0, Math.min(root(player, false).getInt(KEY_TIER), 4));
    }

    public static void setTier(Player player, int tier) {
        CompoundTag r = root(player, true);
        r.putInt(KEY_TIER, Math.max(0, Math.min(tier, 4)));
        if (get(player) > capacity(player)) {
            set(player, capacity(player));
        }
    }

    /** 把挂带整个拆掉（删掉等级键 = 回到「没装」） */
    public static void clear(Player player) {
        CompoundTag r = root(player, true);
        r.remove(KEY_TIER);
        r.remove(KEY_ENERGY);
    }

    /**
     * 死亡掉落模式专用：**只清电量，等级 / 纳米状态全保留**（2026-11-16 主人定）。
     *
     * 和弹药表一个规矩：等级是花材料换来的能力，不该跟物品一起掉；
     * 但「电量」是可消耗的存量，掉落模式下乡下清零，和弹药数量一起走。
     *
     * @param tag EnergyStore 根标签（通常是 src.getCompound(ROOT_KEY) 的副本）
     */
    public static void stripEnergy(CompoundTag tag) {
        if (tag != null) {
            tag.remove(KEY_ENERGY);
        }
    }

    /** 电量这个字段在 NBT 里叫什么（给外部读日志 / 判定用） */
    public static String energyKeyName() {
        return KEY_ENERGY;
    }

    /** 死亡规则用：清掉纳米解锁状态和已收集样本（按 death.keepNanoUnlock 控制） */
    public static void stripNano(CompoundTag tag) {
        if (tag != null) {
            tag.remove(KEY_NANO);
            tag.remove(KEY_NANO_OK);
            tag.remove(KEY_HINTED);
        }
    }

    /** 死亡规则用：清掉挂带等级（death.keepTier=false 时走这条，等级归零到「没装」） */
    public static void stripTier(CompoundTag tag) {
        if (tag != null) {
            tag.remove(KEY_TIER);
            tag.remove(KEY_ENERGY);
        }
    }

    /** 电量上限（RF） */
    public static int capacity(Player player) {
        int tier = getTier(player);
        return tier < 0 ? 0 : Config.energyCapacity(tier);
    }

    // ==================== 电量 ====================

    public static int get(Player player) {
        if (!isUnlocked(player)) {
            return 0;
        }
        return Math.max(0, root(player, false).getInt(KEY_ENERGY));
    }

    public static void set(Player player, int rf) {
        int max = capacity(player);
        root(player, true).putInt(KEY_ENERGY, Math.max(0, Math.min(rf, max)));
    }

    /** 加电，返回实际加进去多少 */
    public static int add(Player player, int rf) {
        if (rf <= 0) {
            return 0;
        }
        int before = get(player);
        set(player, before + rf);
        return get(player) - before;
    }

    /** 扣电，不够则一点不扣并返回 false */
    public static boolean consume(Player player, int rf) {
        if (rf <= 0) {
            return true;
        }
        int cur = get(player);
        if (cur < rf) {
            return false;
        }
        set(player, cur - rf);
        return true;
    }

    /** 还能装多少 */
    public static int space(Player player) {
        return Math.max(0, capacity(player) - get(player));
    }

    /** 百分比（0~100），给显示用 */
    public static int percent(Player player) {
        int cap = capacity(player);
        return cap <= 0 ? 0 : (int) Math.round(100.0 * get(player) / cap);
    }

    // ==================== 能量弹药 → 换弹耗电 ====================
    //
    // 2026-12-09：这张表**彻底外置**了。
    // 以前代码里还有一份 putDefaults() 硬编码 10 条，等于「整合包作者改了 json 也白改，
    // 读失败就退回老祖宗写的 10 条」，而且新装枪包的电池根本不在里面。
    // 现在默认值唯一的来源就是 jar 里的 data/tacz_ammodata/energy_costs.json ——
    // 想改就改 config 里那份，代码里一个数字都不留。

    private static final Map<String, Integer> FUEL_COST = new HashMap<>();

    /**
     * 按枪覆盖：枪 id -> 这把枪换一次弹要多少 RF（**优先于口径价**）。
     *
     * <p>2026-12-09 加。起因：{@code applied_armorer:fluix_battery} 被两把枪共用 ——
     * EMG-原型 外骨骼机枪 和 HMG-22，主人要分别定成 40 万 / 20 万，一个口径一个价做不到。
     *
     * <p>跟 {@code special_guns.json}（特殊池那侧）对称：一层按口径，一层按枪。
     * 表放 {@code config/tacz_ammodata/energy_gun_costs.json}，整合包作者能改。
     */
    private static final Map<String, Integer> GUN_COST = new HashMap<>();

    private static final String COST_RESOURCE = "/data/tacz_ammodata/energy_costs.json";
    private static final String COST_NAME = "energy_costs.json";

    private static final String GUN_COST_RESOURCE = "/data/tacz_ammodata/energy_gun_costs.json";
    private static final String GUN_COST_NAME = "energy_gun_costs.json";
    private static boolean costsLoaded = false;

    /** 配置目录里的能量弹药成本表 */
    public static java.nio.file.Path costFile() {
        return net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get()
                .resolve("tacz_ammodata").resolve(COST_NAME);
    }

    /** 配置目录里的「按枪覆盖」耗电表 */
    public static java.nio.file.Path gunCostFile() {
        return net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get()
                .resolve("tacz_ammodata").resolve(GUN_COST_NAME);
    }

    /**
     * 读 jar 内置的默认表。
     *
     * <p>只在「config 里那份不存在」或「读失败」时用，作为兜底。
     * 内容是 jar 里的 {@code energy_costs.json}，不是写死在代码里的常量。
     */
    private static void putDefaults(Map<String, Integer> m) {
        try (java.io.InputStream in = EnergyStore.class.getResourceAsStream(COST_RESOURCE)) {
            if (in == null) {
                return;
            }
            String json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            com.google.gson.JsonElement root = com.google.gson.JsonParser.parseString(json);
            if (root.isJsonObject()) {
                for (Map.Entry<String, com.google.gson.JsonElement> e : root.getAsJsonObject().entrySet()) {
                    if (e.getKey().startsWith("_")) {
                        continue;
                    }
                    if (e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isNumber()) {
                        m.put(e.getKey(), Math.max(0, e.getValue().getAsInt()));
                    }
                }
            }
        } catch (Exception e) {
            TaczAmmoData.LOGGER.error("[弹药数据] jar 内置 energy_costs.json 读取失败：{}", COST_RESOURCE, e);
        }
    }

    private static synchronized void ensureCosts() {
        if (!costsLoaded) {
            reloadCosts();
        }
    }

    /**
     * 重读能量弹药成本表。
     *
     * **2026-11-09 提成 json**：以前这张表写死在代码里，
     * 新枪包加了电池弹就得改代码重编译。现在放
     * `config/tacz_ammodata/energy_costs.json`，加一条就认。
     * 表里没有的，回落到 `energy.reloadCost.default`。
     */
    public static synchronized void reloadCosts() {
        FUEL_COST.clear();
        GUN_COST.clear();
        putDefaults(FUEL_COST);
        java.nio.file.Path file = costFile();
        try {
            if (!java.nio.file.Files.exists(file)) {
                java.nio.file.Files.createDirectories(file.getParent());
                String json;
                try (java.io.InputStream in = EnergyStore.class.getResourceAsStream(COST_RESOURCE)) {
                    json = in == null ? "{}" : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                }
                java.nio.file.Files.writeString(file, json, java.nio.charset.StandardCharsets.UTF_8);
            }
            try (java.io.Reader r = java.nio.file.Files.newBufferedReader(file, java.nio.charset.StandardCharsets.UTF_8)) {
                com.google.gson.JsonElement root = com.google.gson.JsonParser.parseReader(r);
                if (root.isJsonObject()) {
                    for (Map.Entry<String, com.google.gson.JsonElement> e : root.getAsJsonObject().entrySet()) {
                        // 2026-12-09：跳过 _ 开头的说明字段，跟 special_pool.json 一个规矩。
                        // 以前没跳，靠「说明是字符串不是数字」侥幸避开；写个数字注释就炸。
                        if (e.getKey().startsWith("_")) {
                            continue;
                        }
                        if (e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isNumber()) {
                            FUEL_COST.put(e.getKey(), Math.max(0, e.getValue().getAsInt()));
                        }
                    }
                }
            }
            TaczAmmoData.LOGGER.info("[弹药数据] 能量弹药成本表已载入：{} 条（{}）", FUEL_COST.size(), file);
        } catch (Exception e) {
            TaczAmmoData.LOGGER.error("[弹药数据] 能量成本表读取失败，用内置默认值：{}", file, e);
            FUEL_COST.clear();
            putDefaults(FUEL_COST);
        }
        reloadGunCosts();
        costsLoaded = true;
    }

    /** 读「按枪覆盖」耗电表；文件不存在就先从 jar 里拷一份出来 */
    private static void reloadGunCosts() {
        java.nio.file.Path file = gunCostFile();
        try {
            if (!java.nio.file.Files.exists(file)) {
                java.nio.file.Files.createDirectories(file.getParent());
                String json;
                try (java.io.InputStream in = EnergyStore.class.getResourceAsStream(GUN_COST_RESOURCE)) {
                    json = in == null ? "{}" : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                }
                java.nio.file.Files.writeString(file, json, java.nio.charset.StandardCharsets.UTF_8);
            }
            try (java.io.Reader r = java.nio.file.Files.newBufferedReader(file, java.nio.charset.StandardCharsets.UTF_8)) {
                com.google.gson.JsonElement root = com.google.gson.JsonParser.parseReader(r);
                if (root.isJsonObject()) {
                    for (Map.Entry<String, com.google.gson.JsonElement> e : root.getAsJsonObject().entrySet()) {
                        if (e.getKey().startsWith("_")) {
                            continue;
                        }
                        if (e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isNumber()) {
                            GUN_COST.put(e.getKey(), Math.max(0, e.getValue().getAsInt()));
                        }
                    }
                }
            }
            TaczAmmoData.LOGGER.info("[弹药数据] 按枪耗电表已载入：{} 条（{}）", GUN_COST.size(), file);
        } catch (Exception e) {
            TaczAmmoData.LOGGER.error("[弹药数据] 按枪耗电表读取失败：{}", file, e);
            GUN_COST.clear();
        }
    }

    /** 这种能量弹药换一次弹要多少 RF；没登记过就用配置里的默认值 */
    public static int fuelCost(ResourceLocation ammoId) {
        if (ammoId == null) {
            return Config.energyFuelCostDefault;
        }
        ensureCosts();
        return FUEL_COST.getOrDefault(ammoId.toString(), Config.energyFuelCostDefault);
    }

    /**
     * **这把枪**换一次弹要多少 RF。
     *
     * <p>查表顺序（2026-12-09 加第一层）：
     * <ol>
     *   <li>{@code energy_gun_costs.json} 里按**枪 id** 登记的值 —— 最高优先，
     *       用来给共用同一电池的两把枪分开定价</li>
     *   <li>否则按口径查 {@code energy_costs.json}</li>
     *   <li>都没有 → {@code energy.reloadCost.default}</li>
     * </ol>
     */
    public static int fuelCostFor(com.tacz.guns.api.item.IGun gunApi, net.minecraft.world.item.ItemStack gun, ResourceLocation ammoId) {
        if (gunApi != null && gun != null && !gun.isEmpty()) {
            ResourceLocation gid = gunApi.getGunId(gun);
            if (gid != null) {
                ensureCosts();
                Integer perGun = GUN_COST.get(gid.toString());
                if (perGun != null) {
                    return perGun;
                }
            }
        }
        return fuelCost(ammoId);
    }

    /** 按枪耗电表登记了多少条（命令回显用） */
    public static int sizeGun() {
        ensureCosts();
        return GUN_COST.size();
    }

    // ==================== 能量弹药识别 ====================

    /** 这种弹药是不是能量类（电池/纳米/核心）—— 是的话不吃 8 类弹药表 */
    public static boolean isEnergyAmmo(ResourceLocation ammoId) {
        if (ammoId == null) {
            return false;
        }
        ensureCosts();
        return FUEL_COST.containsKey(ammoId.toString());
    }

    /** 是不是纳米弹药（需要先解锁纳米通道） */
    public static boolean isNanoAmmo(ResourceLocation ammoId) {
        return ammoId != null && ammoId.getPath().startsWith("nano");
    }

    // ==================== 纳米通道解锁 ====================

    public static int getNanoSamples(Player player) {
        return Math.max(0, root(player, false).getInt(KEY_NANO));
    }

    public static boolean isNanoUnlocked(Player player) {
        return root(player, false).getBoolean(KEY_NANO_OK);
    }

    /** 塞样本，满了自动解锁；返回是否「这次」解锁了 */
    public static boolean addNanoSample(Player player, int count) {
        CompoundTag r = root(player, true);
        int now = Math.min(Config.nanoUnlockCount, r.getInt(KEY_NANO) + count);
        r.putInt(KEY_NANO, now);
        if (now >= Config.nanoUnlockCount && !r.getBoolean(KEY_NANO_OK)) {
            r.putBoolean(KEY_NANO_OK, true);
            return true;
        }
        return false;
    }

    /** 首次拾取纳米弹药的提示，只弹一次 */
    public static boolean markNanoHinted(Player player) {
        CompoundTag r = root(player, true);
        if (r.getBoolean(KEY_HINTED)) {
            return false;
        }
        r.putBoolean(KEY_HINTED, true);
        return true;
    }
}
