package com.dsh.taczammodata;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.HashSet;
import java.util.Set;

/**
 * 创造弹药盒的运行时状态。
 *
 * <h2>三种解锁粒度</h2>
 * <ol>
 *   <li><b>单把枪</b>（{@link CreativeAmmoBoxGunItem}）—— 消耗品。只解锁「副手这一把枪」，
 *       换另一把同口径的枪不生效。</li>
 *   <li><b>单类型</b>（{@link CreativeAmmoBoxItem}）—— 消耗品。解锁**一整个类别**
 *       （{@link AmmoCategory}：手枪 / 冲锋 / 霰弹 / 步枪 / 狙击 / 机枪 / 火箭），
 *       这一类下面的所有枪、所有口径都无限。
 *       2026-12-19 起对着<b>特殊枪</b>用，解锁的是「特殊枪这一类」，不是它名义上所属的那一类。</li>
 *   <li><b>全类型</b>（{@link CreativeAmmoBoxAllItem}）—— 只要在背包里（不用手持），
 *       8 大类全部无限。</li>
 * </ol>
 *
 * <h2>⚠️「类型」的定义（2026-11-20 主人澄清）</h2>
 * 指的是我们自己的 <b>8 大类弹药</b>（{@code AmmoCategory}），
 * <b>不是</b> TaCZ 的口径（{@code tacz:9mm} 这种）。
 * 换句话说：拿机枪去解锁"单类型"，解锁的是**整个机枪类**，
 * 之后所有机枪（不管什么口径、哪个枪包）全都无限。
 *
 * <h2>数据存哪</h2>
 * 存在玩家的 {@code PersistentData} 里，和弹药表同一个根（{@link AmmoDataStore#ROOT_KEY}）：
 * <pre>
 * TaczAmmoData {
 *   Amount: { pistol: 45, ...}
 *   Infinite: { "pistol": 1, "mg": 1, ... }        ← 类别级解锁（键是 AmmoCategory.key()）
 *   InfiniteGun: { "tacz:ak47": 1, ... }           ← 单枪级解锁
 *   InfiniteSpecial: 1b                            ← 特殊枪这一类（2026-12-19 加）
 * }
 * </pre>
 * 全类型不存盘，每次现查背包（玩家扔掉盒子立刻失效，不用额外同步）。
 */
public final class CreativeAmmoData {

    private static final String INFINITE_KEY = "Infinite";
    private static final String INFINITE_GUN_KEY = "InfiniteGun";
    /** 特殊枪这一类的解锁标记（2026-12-19），直接挂在根上，是个开关不是表 */
    private static final String INFINITE_SPECIAL_KEY = "InfiniteSpecial";

    private CreativeAmmoData() {
    }

    // ==================== 类别级（持久化） ====================

    /** 这一类弹药是不是被解放了 */
    public static boolean isCategoryInfinite(Player player, AmmoCategory cat) {
        if (cat == null) {
            return false;
        }
        return map(player, INFINITE_KEY, false).getBoolean(cat.key());
    }

    /** 把某一类弹药标成无限 */
    public static void grantCategoryInfinite(Player player, AmmoCategory cat) {
        if (cat == null) {
            return;
        }
        map(player, INFINITE_KEY, true).putBoolean(cat.key(), true);
    }

    public static boolean revokeCategoryInfinite(Player player, AmmoCategory cat) {
        if (cat == null) {
            return false;
        }
        CompoundTag m = map(player, INFINITE_KEY, false);
        if (!m.contains(cat.key())) {
            return false;
        }
        m.remove(cat.key());
        return true;
    }

    // ==================== 单枪级（持久化） ====================

    /** 这一把枪是不是被解放了 */
    public static boolean isGunInfinite(Player player, ResourceLocation gunId) {
        if (gunId == null) {
            return false;
        }
        return map(player, INFINITE_GUN_KEY, false).getBoolean(gunId.toString());
    }

    /** 把某一把枪标成无限 */
    public static void grantGunInfinite(Player player, ResourceLocation gunId) {
        if (gunId == null) {
            return;
        }
        map(player, INFINITE_GUN_KEY, true).putBoolean(gunId.toString(), true);
    }

    // ==================== 特殊枪这一类（持久化，2026-12-19）====================
    //
    // 主人 2026-12-19 定：单类型盒对着特殊枪用 → 解锁「特殊枪这一类」。
    // 范围 = 特殊池管的所有枪（能量枪、登记过特殊口径的枪、按枪登记过的枪），
    // 和 SpecialPool.handles() 完全一致，不另立规矩。
    // 以前对着特殊枪用，盒子会被消耗、却只解锁它名义上所属的那一类，特殊枪自己并不无限。

    /** 特殊枪这一类是不是被解放了 */
    public static boolean isSpecialClassInfinite(Player player) {
        return root(player, false).getBoolean(INFINITE_SPECIAL_KEY);
    }

    /** 把特殊枪这一类标成无限 */
    public static void grantSpecialClassInfinite(Player player) {
        root(player, true).putBoolean(INFINITE_SPECIAL_KEY, true);
    }

    /** 撤掉特殊枪这一类的解锁（拆卸器用）。原本就没解锁返回 false */
    public static boolean revokeSpecialClassInfinite(Player player) {
        CompoundTag r = root(player, false);
        if (!r.contains(INFINITE_SPECIAL_KEY)) {
            return false;
        }
        r.remove(INFINITE_SPECIAL_KEY);
        return true;
    }

    // ==================== 撤销 / 查询（给命令用） ====================

    public static boolean revokeGunInfinite(Player player, ResourceLocation gunId) {
        if (gunId == null) {
            return false;
        }
        CompoundTag m = map(player, INFINITE_GUN_KEY, false);
        if (!m.contains(gunId.toString())) {
            return false;
        }
        m.remove(gunId.toString());
        return true;
    }

    /** 已解放的类别 key 列表（pistol / mg / …） */
    public static Set<String> grantedCategories(Player player) {
        return trueKeys(map(player, INFINITE_KEY, false));
    }

    /** 已解放的枪列表 */
    public static Set<String> grantedGuns(Player player) {
        return trueKeys(map(player, INFINITE_GUN_KEY, false));
    }

    public static void clearAll(Player player) {
        root(player, true).put(INFINITE_KEY, new CompoundTag());
        root(player, true).put(INFINITE_GUN_KEY, new CompoundTag());
        root(player, true).remove(INFINITE_SPECIAL_KEY);
    }

    // ==================== 全类型（现查背包，不持久化） ====================

    /** 玩家背包里有没有全类型创造弹药盒（放身上就生效，不用手持） */
    public static boolean hasAllTypeBoxInInventory(Player player) {
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && stack.getItem() instanceof CreativeAmmoBoxAllItem) {
                return true;
            }
        }
        return false;
    }

    // ==================== 统一查询 ====================

    /**
     * 这个玩家手上这把枪的弹药，现在是不是无限的。
     *
     * <p>判定顺序：
     * <ol>
     *   <li>背包里有全类型盒子 → 是（最高优先，全解锁）</li>
     *   <li>这一把枪被单枪盒子绑过 → 是</li>
     *   <li>这把枪所属的<b>类别</b>被单类型盒子绑过 → 是</li>
     *   <li>否则 → 否</li>
     * </ol>
     */
    public static boolean isInfinite(Player player, AmmoCategory cat, ResourceLocation gunId) {
        if (hasAllTypeBoxInInventory(player)) {
            return true;
        }
        if (isGunInfinite(player, gunId)) {
            return true;
        }
        return isCategoryInfinite(player, cat);
    }

    // ==================== 特殊池（2026-12-08 新增）====================
    //
    // 特殊枪不吃 8 类弹药表，所以 isInfinite(cat, gunId) 对它们没意义
    // （cat 可能为 null，或者判定的是「它本来就不该用的那类表」）。
    //
    // 创造盒对特殊枪的语义：
    //   · 全类型盒  → 所有特殊枪无限
    //   · 单枪盒    → 这一把特殊枪无限
    //   · 单类型盒  → 2026-12-19 起解锁「特殊枪这一类」，所有特殊枪无限
    //                 （以前是对特殊枪无效，盒子还会被白消耗掉）
    //
    // ⚠️ 2026-12-08 补：以前完全没接这条，创造盒玩家拿了能量枪照样被扣特殊池，
    //   表现就是「装了创造盒还是没子弹」。

    /**
     * 这一把特殊枪的弹药是不是无限的（按「全类型盒 / 特殊枪这一类 / 单枪盒」判定）。
     *
     * @param gunId 枪的注册名
     */
    public static boolean isSpecialInfinite(Player player, ResourceLocation gunId) {
        if (hasAllTypeBoxInInventory(player)) {
            return true;
        }
        if (isSpecialClassInfinite(player)) {
            return true;
        }
        return isGunInfinite(player, gunId);
    }

    // ==================== 死亡搬运 ====================

    /**
     * 掉落模式死亡时，把创造盒解锁搬给新玩家（2026-11-30 修）。
     *
     * <p>解锁（类别级 {@code Infinite} / 单枪级 {@code InfiniteGun}）和弹药表存在同一个根
     * {@link AmmoDataStore#ROOT_KEY} 下。以前掉落模式死亡走
     * {@code AmmoDataStore.carryTiersOnly()} 只搬弹药袋等级，这两张表留在旧实体上 ——
     * 「永久无限」就变成了「活多久无限多久」。
     *
     * <p>keepInventory 开着（存量全留）时整根已经复制，不走这里；
     * {@code death.keepTier = false} 时等级都不留，解锁同理也不搬。
     *
     * @return 搬过去的解锁条数（类别 + 单枪）
     */
    public static int carryUnlocks(Player from, Player to) {
        CompoundTag srcRoot = from.getPersistentData().getCompound(AmmoDataStore.ROOT_KEY);
        if (!srcRoot.contains(INFINITE_KEY) && !srcRoot.contains(INFINITE_GUN_KEY)
                && !srcRoot.contains(INFINITE_SPECIAL_KEY)) {
            return 0;
        }
        CompoundTag dstPersistent = to.getPersistentData();
        if (!dstPersistent.contains(AmmoDataStore.ROOT_KEY)) {
            dstPersistent.put(AmmoDataStore.ROOT_KEY, new CompoundTag());
        }
        CompoundTag dstRoot = dstPersistent.getCompound(AmmoDataStore.ROOT_KEY);
        int n = 0;
        if (srcRoot.getBoolean(INFINITE_SPECIAL_KEY)) {
            dstRoot.putBoolean(INFINITE_SPECIAL_KEY, true);
            n++;
        }
        if (srcRoot.contains(INFINITE_KEY)) {
            CompoundTag m = srcRoot.getCompound(INFINITE_KEY).copy();
            if (!m.isEmpty()) {
                dstRoot.put(INFINITE_KEY, m);
                n += trueKeys(m).size();
            }
        }
        if (srcRoot.contains(INFINITE_GUN_KEY)) {
            CompoundTag m = srcRoot.getCompound(INFINITE_GUN_KEY).copy();
            if (!m.isEmpty()) {
                dstRoot.put(INFINITE_GUN_KEY, m);
                n += trueKeys(m).size();
            }
        }
        return n;
    }

    // ==================== 内部 ====================

    private static Set<String> trueKeys(CompoundTag tag) {
        Set<String> out = new HashSet<>();
        for (String k : tag.getAllKeys()) {
            if (tag.getBoolean(k)) {
                out.add(k);
            }
        }
        return out;
    }

    private static CompoundTag root(Player player, boolean create) {
        CompoundTag persistent = player.getPersistentData();
        if (!persistent.contains(AmmoDataStore.ROOT_KEY)) {
            if (!create) {
                return new CompoundTag();
            }
            persistent.put(AmmoDataStore.ROOT_KEY, new CompoundTag());
        }
        return persistent.getCompound(AmmoDataStore.ROOT_KEY);
    }

    private static CompoundTag map(Player player, String key, boolean create) {
        CompoundTag r = root(player, create);
        if (!r.contains(key)) {
            if (!create) {
                return new CompoundTag();
            }
            r.put(key, new CompoundTag());
        }
        return r.getCompound(key);
    }
}
