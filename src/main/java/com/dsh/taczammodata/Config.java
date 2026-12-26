package com.dsh.taczammodata;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.EnumMap;
import java.util.Map;

/**
 * 配置。
 *
 * 关键设计（按主人的要求）：
 *  1. **每类弹药有独立的容量**（手枪 30、步枪 90…，各不相同）
 *  2. **升级链**：基础 → 铁 → 金 → 钻石 → 下界合金，每一级各自一个容量值
 *  3. **全部可配置** —— 整合包作者能直接改
 */
public final class Config {

    public enum HudPosition {
        TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT
    }

    // 应急补给包的工作模式已删除（2026-11-16 主人定）：
    //   原来有 ALL / HELD / DEPLOY 三档，全都删了。
    //   现在只有唯一一种行为：**扫快捷栏 1→9 + 副手，每类各补一次**（原 ALL 的行为）。
    //   删掉的原因：
    //     · HELD 用包时手上必然是包，「只补手持那把枪」永远找不到枪（死锁，修过一次）
    //     · DEPLOY 要先把包放地上、再拿枪右键，操作绕，玩家不会用
    //     · 只剩一种行为，就不会有"改错模式导致补不出去"的坑

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    // ==================== 每类弹药的容量表 ====================
    // 主人原话：「手枪基础备弹只有 30，升级成铁的会有 60，等所有的那些不同的枪是不一样的」

    private static final Map<AmmoCategory, ForgeConfigSpec.IntValue> BASE = new EnumMap<>(AmmoCategory.class);
    private static final Map<AmmoCategory, ForgeConfigSpec.IntValue> COPPER = new EnumMap<>(AmmoCategory.class);
    private static final Map<AmmoCategory, ForgeConfigSpec.IntValue> IRON = new EnumMap<>(AmmoCategory.class);
    private static final Map<AmmoCategory, ForgeConfigSpec.IntValue> GOLD = new EnumMap<>(AmmoCategory.class);
    private static final Map<AmmoCategory, ForgeConfigSpec.IntValue> DIAMOND = new EnumMap<>(AmmoCategory.class);
    private static final Map<AmmoCategory, ForgeConfigSpec.IntValue> NETHERITE = new EnumMap<>(AmmoCategory.class);

    /**
     * 弹药箱「各类分配比例」表。
     *
     * <p>2026-12-09 主人定：不许硬编码。原来是 AmmoCrateData 里写死的
     * BASE_WEIGHT（手枪30 / 冲锋120 / 霰弹96 / 步枪90 / 狙击80 / 机枪150 / 重武24），
     * 整合包作者调不了。现在按类别提到 {@code crate.share.<类>}。
     *
     * <p>语义：这些数**只表示相对比例**，不表示绝对点数。
     * 箱子总容量（crate.baseCapacity.*）会按这个比例切给各类。
     */
    private static final Map<AmmoCategory, ForgeConfigSpec.IntValue> CRATE_SHARE = new EnumMap<>(AmmoCategory.class);

    /** 默认值表：基础 / 铜 / 铁 / 金 / 钻石 / 下界合金 */
    private static final Map<AmmoCategory, int[]> DEFAULTS = new EnumMap<>(AmmoCategory.class);

    /** 弹药箱各类分配比例的默认值（对应原来的 BASE_WEIGHT） */
    private static final Map<AmmoCategory, Integer> CRATE_SHARE_DEFAULTS = new EnumMap<>(AmmoCategory.class);

    static {
        //             基础   铁    金    钻石   下界合金
        //
        // ⚠️ 2026-11-08 起，**这里的单位是「点」，不是「发」**（见 AmmoWeights）：
        //     实际发数 = 点数 ÷ 该口径的权重
        //   权重 1 的口径（9mm / 5.56 / 7.62x39…）发的数量和以前一样；
        //   权重高的口径（12g 霰弹 4、.338 4、40mm 5、RPG 火箭 8）占地方更多。
        //
        //   所以霰弹/狙击/特殊三类的数值按「常用口径的权重」放大了，
        //   目的是让它们在**常用弹药下**还是以前那个发数：
        //     霰弹 ×4（12g = 4 点）、狙击 ×4（.338 = 4 点）、特殊 ×8（RPG 火箭 = 8 点）
        //   其余四类的常用口径权重都是 1，数值不动。
        //
        // 倍率：铜/铁/金/钻石/下界合金 = 基础 × 1.5 / × 2 / × 4 / × 8 / × 16
        //
        // 2026-11-19 主人定：**基础容量整体 ×1.5**（原来一直要补，太抠）。
        //   各档倍率不变，只把基础值抬 1.5 倍，其余档顺手对齐到整数。
        //   原值（×1 时）：PISTOL 30/45/60/120/240/480、SMG 120/180/240/480/960/1920 …
        DEFAULTS.put(AmmoCategory.PISTOL,  new int[]{45, 70, 90, 180, 360, 720});
        DEFAULTS.put(AmmoCategory.SMG,     new int[]{180, 270, 360, 720, 1440, 2880});
        DEFAULTS.put(AmmoCategory.SHOTGUN, new int[]{145, 215, 290, 580, 1160, 2320});
        DEFAULTS.put(AmmoCategory.RIFLE,   new int[]{135, 200, 270, 540, 1080, 2160});
        DEFAULTS.put(AmmoCategory.SNIPER,  new int[]{120, 180, 240, 480, 960, 1920});
        DEFAULTS.put(AmmoCategory.MG,      new int[]{225, 340, 450, 900, 1800, 3600});
        // 2026-12-24 主人定：重型武器弹基础 36→60，其余档同比例改（60/90/120/240/480/960），
        // 不然铜档 54 会比基础 60 还小，升档反而降容量。
        DEFAULTS.put(AmmoCategory.RPG,     new int[]{60, 90, 120, 240, 480, 960});
        // 2026-12-19 主人定：射手步枪基础 100（「比步枪小一点」），其余档照常规倍率（×1.5 / 2 / 4 / 8 / 16）
        DEFAULTS.put(AmmoCategory.DMR,     new int[]{100, 150, 200, 400, 800, 1600});

        // 弹药箱分配比例默认值（2026-11-14 主人定的那组，原 AmmoCrateData.BASE_WEIGHT）
        CRATE_SHARE_DEFAULTS.put(AmmoCategory.PISTOL,  30);
        CRATE_SHARE_DEFAULTS.put(AmmoCategory.SMG,    120);
        CRATE_SHARE_DEFAULTS.put(AmmoCategory.SHOTGUN, 96);
        CRATE_SHARE_DEFAULTS.put(AmmoCategory.RIFLE,   90);
        CRATE_SHARE_DEFAULTS.put(AmmoCategory.SNIPER,  80);
        CRATE_SHARE_DEFAULTS.put(AmmoCategory.MG,     150);
        CRATE_SHARE_DEFAULTS.put(AmmoCategory.RPG,     24);
        // 2026-12-19：射手步枪的分配比例，取步枪（90）和狙击（80）中间
        CRATE_SHARE_DEFAULTS.put(AmmoCategory.DMR,      85);
    }

    static {
        BUILDER.comment("========== 弹药容量表 ==========",
                        "每类弹药有独立的容量，升级链：基础 -> 铜 -> 铁 -> 金 -> 钻石 -> 下界合金",
                        "整合包作者可以随意改这些数值")
                .push("capacity");

        for (AmmoCategory c : AmmoCategory.values()) {
            int[] d = DEFAULTS.get(c);
            BUILDER.comment("--- " + c.displayName + " (" + c.key() + ") ---").push(c.key());
            // 2026-11-19 容量 ×1.5 后，注释里的「×1.5 / ×2 / ×4 / ×8 / ×16」实际对应
            // 45→70(1.56×) / 90(2×) / 180(4×) / 360(8×) / 720(16×)，取整后略有出入，属正常
            BASE.put(c, BUILDER.comment("基础容量（出生自带）").defineInRange("base", d[0], 1, 1_000_000));
            COPPER.put(c, BUILDER.comment("铜弹药袋容量").defineInRange("copper", d[1], 1, 1_000_000));
            IRON.put(c, BUILDER.comment("铁弹药袋容量").defineInRange("iron", d[2], 1, 1_000_000));
            GOLD.put(c, BUILDER.comment("金弹药袋容量").defineInRange("gold", d[3], 1, 1_000_000));
            DIAMOND.put(c, BUILDER.comment("钻石弹药袋容量").defineInRange("diamond", d[4], 1, 1_000_000));
            NETHERITE.put(c, BUILDER.comment("下界合金弹药袋容量").defineInRange("netherite", d[5], 1, 1_000_000));
            BUILDER.pop();
        }
        BUILDER.pop();

        // ===== 弹药箱的类别分配比例（2026-12-09 从 AmmoCrateData 提上来的）=====
        BUILDER.comment("========== 弹药箱类别分配比例 ==========",
                        "箱子总容量（见 crate.baseCapacity.*）按这 8 个数的比例切给各类。",
                        "**只表示相对比例，不是绝对点数** —— 想让哪类占更多地方就把它的数调大。",
                        "例：手枪 30、机枪 150 → 机枪分到的容量是手枪的 5 倍。",
                        "全填 0 会让箱子没有容量，别这么干。")
                .push("crate").push("share");
        for (AmmoCategory c : AmmoCategory.values()) {
            int share = CRATE_SHARE_DEFAULTS.getOrDefault(c, 10);
            CRATE_SHARE.put(c, BUILDER
                    .comment(c.displayName + " 的分配比例（默认 " + share + "）")
                    .defineInRange(c.key(), share, 0, 1_000_000));
        }
        BUILDER.pop().pop();
    }

    // ==================== 行为开关 ====================

    private static final ForgeConfigSpec.BooleanValue LOG_RELOAD = BUILDER
            .comment("换弹/消耗时是否打印日志（调试用）",
                    "2026-12-10 发布准备：默认改成 false，每次换弹都写日志会拖慢服务器、刷爆 latest.log",
                    "真要排查问题再手动打开")
            .define("logReload", false);

    private static final ForgeConfigSpec.BooleanValue SHOW_RELOAD_MESSAGE = BUILDER
            .comment("换弹时是否在物品栏上方显示剩余弹药")
            .define("showReloadMessage", true);

    private static final ForgeConfigSpec.BooleanValue AUTO_REFILL_ON_SPAWN = BUILDER
            .comment("玩家首次进游戏时，是否自动把各弹药表填满到基础容量",
                    "⚠️ 2026-11-09 改成默认 false —— 进服就满配会毁掉生存节奏；",
                    "想要便利就自己开成 true（老存档进服会自动补一次，之后走正常消耗）")
            .define("autoRefillOnSpawn", false);

    // ==================== HUD ====================

    private static final ForgeConfigSpec.BooleanValue HUD_ENABLED = BUILDER
            .comment("========== 自制弹药 HUD ==========",
                    "8 类横排的图标 + 黄色计量条，支持拖动位置。",
                    "TaCZ 原生 HUD 显示的是「当前这把枪的备弹」；",
                    "本 HUD 显示的是「8 大类各自的弹药袋存量」，两者互补，可以同时开。",
                    "默认关闭。")
            .define("hud.enabled", false);

    private static final ForgeConfigSpec.EnumValue<HudPosition> HUD_POSITION = BUILDER
            .comment("HUD 显示在屏幕哪个角")
            .defineEnum("hud.position", HudPosition.BOTTOM_RIGHT);

    private static final ForgeConfigSpec.IntValue HUD_PADDING = BUILDER
            .comment("HUD 距屏幕边缘的像素")
            .defineInRange("hud.padding", 8, 0, 200);

    private static final ForgeConfigSpec.BooleanValue HUD_HIDE_WHEN_GUI_OPEN = BUILDER
            .comment("打开任何界面（背包等）时收起 HUD")
            .define("hud.hideWhenGuiOpen", true);

    private static final ForgeConfigSpec.BooleanValue HUD_SHOW_BAR = BUILDER
            .comment("是否在数值下面画一条容量进度条")
            .define("hud.showBar", true);

    private static final ForgeConfigSpec.BooleanValue HUD_SHOW_ALL_CATEGORIES = BUILDER
            .comment("是否显示**全部**弹药表（主人原话：开局就把所有枪的弹药标出来）",
                    "false = 只显示当前手持枪那一类")
            .define("hud.showAllCategories", true);

    private static final ForgeConfigSpec.IntValue HUD_COLOR_TEXT = BUILDER
            .comment("HUD 文字颜色（十进制 RGB）")
            .defineInRange("hud.colorText", 0xFFFFFF, 0, 0xFFFFFF);

    private static final ForgeConfigSpec.IntValue HUD_COLOR_DATA = BUILDER
            .comment("HUD 进度条颜色")
            .defineInRange("hud.colorData", 0xFFAA00, 0, 0xFFFFFF);

    private static final ForgeConfigSpec.IntValue HUD_COLOR_DIM = BUILDER
            .comment("非当前手持类别的暗色（显示全部时用）")
            .defineInRange("hud.colorDim", 0x888888, 0, 0xFFFFFF);

    // ===== 2026-11-21：HUD 自由拖动坐标 =====
    //
    // 设计稿 V2（_明细\TACZ_HUD设计.md）：8 类横排、图标 32×32 在上、黄条 6px 在下，
    // 支持拖动、位置存配置、退出重进还在原处。
    //
    // 坐标存的是**左上角绝对像素**，不是四角枚举 —— 四角模式保留只做「重置」用。
    // -1 = 还没拖过，按 hud.position 的四角逻辑算默认位置。
    private static final ForgeConfigSpec.IntValue HUD_X = BUILDER
            .comment("========== HUD 拖动坐标 ==========",
                    "HUD 左上角的绝对像素坐标。",
                    "-1 = 没拖过，按 hud.position 的四角 + hud.padding 自动摆",
                    "游戏内用配置界面的「调整位置」按钮拖动会自动写入这里")
            .defineInRange("hud.x", -1, -1, 100_000);

    private static final ForgeConfigSpec.IntValue HUD_Y = BUILDER
            .comment("HUD 左上角的纵向绝对像素坐标（-1 = 自动）")
            .defineInRange("hud.y", -1, -1, 100_000);

    // ===== 2026-11-21：HUD V2 版式尺寸 =====
    //
    // ⚠️ 这些是**逻辑像素**，游戏会再乘 GUI Scale。
    //    所以 cellSize=42 在 GUI Scale=2 时实际占 84 屏幕像素 —— 主人实测「太大」就是这个原因。
    //    默认值按「7 格横排 ≈ 物品栏宽度」定：24*7 + 3*6 = 186 逻辑像素。
    private static final ForgeConfigSpec.IntValue HUD_CELL_SIZE = BUILDER
            .comment("每个弹药格子的边长（逻辑像素）",
                    "默认 26 = 图标 16 + 计量条 6 + 上下边框 2×2",
                    "注意：游戏还会乘 GUI Scale，Scale=2 时实际占 2 倍屏幕像素",
                    "觉得太大就往小调，太小就往大调")
            .defineInRange("hud.cellSize", 26, 8, 96);

    private static final ForgeConfigSpec.IntValue HUD_CELL_GAP = BUILDER
            .comment("格子之间的间距（逻辑像素）")
            .defineInRange("hud.cellGap", 3, 0, 32);

    private static final ForgeConfigSpec.IntValue HUD_ICON_SIZE = BUILDER
            .comment("图标显示尺寸（逻辑像素）",
                    "游戏会把源图缩放到这个大小显示",
                    "想要「画得细但占地方小」：源图设 32、这里设 16（2:1 缩小）",
                    "想要「1:1 不缩放最清晰」：源图 32、这里也 32")
            .defineInRange("hud.iconSize", 0, 0, 96);

    private static final ForgeConfigSpec.IntValue HUD_BAR_HEIGHT = BUILDER
            .comment("计量条高度（逻辑像素）")
            .defineInRange("hud.barHeight", 6, 1, 24);

    private static final ForgeConfigSpec.IntValue HUD_BAR_SEGMENTS = BUILDER
            .comment("计量条分成几格（一格一格的那种）",
                    "默认 6 = 分成 6 小格（格子小的时候段数太多会糊）",
                    "设成 1 就是以前那条连续填充的样式")
            .defineInRange("hud.barSegments", 6, 1, 32);

    private static final ForgeConfigSpec.BooleanValue HUD_SEGMENT_GAP = BUILDER
            .comment("格子之间是否留 1px 黑缝（更接近「一格一格」的观感）")
            .define("hud.segmentGap", true);

    private static final ForgeConfigSpec.BooleanValue HUD_VERTICAL = BUILDER
            .comment("排列方向",
                    "false = 横排（8 类从左到右）",
                    "true  = 竖排（8 类从上到下）")
            .define("hud.vertical", false);

    private static final ForgeConfigSpec.BooleanValue HUD_SHOW_AMOUNT = BUILDER
            .comment("格子里是否显示剩余数字",
                    "false = 只有图标 + 计量条（设计稿 V2，干净）",
                    "true  = 右上角再显示数字（设计稿 V3，信息多但更挤）")
            .define("hud.showAmount", false);

    private static final ForgeConfigSpec.IntValue HUD_COLOR_BAR_BG = BUILDER
                .comment("计量条底槽颜色（十六进制 RGB）",
                    "默认 0x000000 纯黑")
            .defineInRange("hud.colorBarBg", 0x000000, 0, 0xFFFFFF);

    private static final ForgeConfigSpec.IntValue HUD_COLOR_BAR_EMPTY = BUILDER
                .comment("计量条已消耗部分的颜色",
                    "默认 0x000000 纯黑")
            .defineInRange("hud.colorBarEmpty", 0x000000, 0, 0xFFFFFF);

    private static final ForgeConfigSpec.IntValue HUD_COLOR_BAR_FRAME = BUILDER
            .comment("计量条的外框和刻度线颜色",
                    "默认纯黑，做出「容器」的观感")
            .defineInRange("hud.colorBarFrame", 0x000000, 0, 0xFFFFFF);

    private static final ForgeConfigSpec.IntValue HUD_COLOR_CELL_BG = BUILDER
                .comment("格子底色",
                    "默认 0x8B8B8B 中灰（原版物品栏格子的颜色）")
            .defineInRange("hud.colorCellBg", 0x8B8B8B, 0, 0xFFFFFF);

    private static final ForgeConfigSpec.IntValue HUD_COLOR_SLOT_SHADOW = BUILDER
            .comment("物品栏槽位的上/左暗边颜色", "默认 0x373737，模仿原版背包格子")
            .defineInRange("hud.colorSlotShadow", 0x373737, 0, 0xFFFFFF);

    private static final ForgeConfigSpec.IntValue HUD_COLOR_SLOT_LIGHT = BUILDER
            .comment("物品栏槽位的下/右亮边颜色", "默认 0xFFFFFF，模仿原版背包格子")
            .defineInRange("hud.colorSlotLight", 0xFFFFFF, 0, 0xFFFFFF);

    private static final ForgeConfigSpec.IntValue HUD_COLOR_BORDER = BUILDER
            .comment("格子边框颜色",
                    "默认 0x1A1A1A，比底色略亮一点点，勾出格子轮廓")
            .defineInRange("hud.colorBorder", 0x1A1A1A, 0, 0xFFFFFF);

    // ==================== 应急补给包 ====================

    private static final ForgeConfigSpec.IntValue EMERGENCY_FLAT_AMOUNT = BUILDER
            .comment("========== 应急弹药补给包 ==========",
                    "拿包右键 = 扫快捷栏 1→9 + 副手，每类缺多少补多少（唯一行为，没有模式可选）",
                    "这条配置现在只是显示用，实际按「缺多少补多少」走")
            .defineInRange("emergency.flatAmount", 30, 1, 100000);

    private static final ForgeConfigSpec.IntValue EMERGENCY_COOLDOWN = BUILDER
            .comment("使用冷却（tick，20 tick = 1 秒）")
            .defineInRange("emergency.cooldownTicks", 40, 0, 72000);

    // ==================== 原版子弹装填（已删，别加回来）====================
    //
    // 2026-11-09 主人拍板：**不要「背包子弹自动压进弹药表」**。
    //   定好的链路是：表空了 → 自动吃背包里的实弹 → 背包也空了 → 停在 0（表说了算）。
    //   子弹提前吸进表会把这个手感整个毁掉。
    //   以后子弹要装的地方是**弹药箱**（按权重存点），不是玩家的表。
    // 原来的 ammoLoad.auto / ammoLoad.fromBoxes 配置和 AmmoAutoLoader 已一并移除。

    // ==================== 能量挂带（能量武器）====================
    //
    // 主人 2026-11-08 定：能量枪（换弹类型 fuel）不吃 8 类弹药表，吃独立的能量池。
    // 容量按扩容链翻倍；充能靠 Forge 的 IEnergyStorage（Mekanism / 龙研 / 通量 都能接）。

    private static final ForgeConfigSpec.IntValue ENERGY_CAP_BASE = BUILDER
            .comment("========== 能量挂带 ==========",
                    "能量池上限（RF），默认每级翻倍：1,000,000 → ... → 16,000,000")
            .defineInRange("energy.capacity.base", 1_000_000, 100, 1_000_000_000);
    private static final ForgeConfigSpec.IntValue ENERGY_CAP_IRON = BUILDER
            .defineInRange("energy.capacity.iron", 2_000_000, 100, 1_000_000_000);
    private static final ForgeConfigSpec.IntValue ENERGY_CAP_GOLD = BUILDER
            .defineInRange("energy.capacity.gold", 4_000_000, 100, 1_000_000_000);
    private static final ForgeConfigSpec.IntValue ENERGY_CAP_DIAMOND = BUILDER
            .defineInRange("energy.capacity.diamond", 8_000_000, 100, 1_000_000_000);
    private static final ForgeConfigSpec.IntValue ENERGY_CAP_NETHERITE = BUILDER
            .defineInRange("energy.capacity.netherite", 16_000_000, 100, 1_000_000_000);

    private static final ForgeConfigSpec.BooleanValue ENERGY_FROM_BLOCKS = BUILDER
            .comment("站在带 Forge 能量的方块上时，自动从方块抽电",
                    "（Mekanism 充电板 / 龙研电容 / 通量网络 …… 只要是 IEnergyStorage 就认）")
            .define("energy.charge.fromBlocks", true);
    private static final ForgeConfigSpec.BooleanValue ENERGY_FROM_ITEMS = BUILDER
            .comment("背包里带 Forge 能量的物品（电容、电池）自动给挂带充电")
            .define("energy.charge.fromItems", true);
    private static final ForgeConfigSpec.IntValue ENERGY_CHARGE_RADIUS = BUILDER
            .comment("找充电方块时扫多大范围（水平格数；垂直固定 ±2）",
                    "站在充电台旁边一两格也能充到，就是靠这个")
            .defineInRange("energy.charge.radius", 2, 0, 8);

    private static final ForgeConfigSpec.IntValue ENERGY_PER_TICK_BLOCK = BUILDER
            .comment("每 tick 从方块抽多少 RF")
            .defineInRange("energy.charge.blockPerTick", 5_000, 1, 1_000_000_000);
    private static final ForgeConfigSpec.IntValue ENERGY_PER_TICK_ITEM = BUILDER
            .comment("每 tick 从背包物品抽多少 RF")
            .defineInRange("energy.charge.itemPerTick", 5_000, 1, 1_000_000_000);
    private static final ForgeConfigSpec.BooleanValue ENERGY_FALLBACK = BUILDER
            .comment("挂带没电时，能量枪是否退回 TaCZ 原生（消耗背包里的电池/纳米弹药物品）",
                    "true  = 没电就先吃实体弹药，不至于卡死",
                    "false = 没电就彻底换不了弹，必须去充电")
            .define("energy.fallbackToAmmo", true);

    private static final ForgeConfigSpec.IntValue ENERGY_FUEL_DEFAULT = BUILDER
            .comment("没登记过的能量弹药，换一次弹默认扣多少 RF")
            .defineInRange("energy.reloadCost.default", 300_000, 0, 10_000_000);

    private static final ForgeConfigSpec.BooleanValue ENERGY_TACZ_HUD = BUILDER
            .comment("能量枪是否用 **TaCZ 原生 HUD** 显示剩余弹药：",
                    "true  = 把「当前电量还能打多少发」写进 DummyAmmo，TaCZ 右上角直接显示真实数字（推荐）",
                    "false = 保持旧行为，DummyAmmo 只写 0/1，HUD 会一直显示 1")
            .define("energy.taczHud", true);

    private static final ForgeConfigSpec.BooleanValue ENERGY_CHAT_STATUS = BUILDER
            .comment("手持能量枪时是否在动作栏刷电量百分比：",
                    "false = 不刷（推荐，电量看 TaCZ HUD 就够了）",
                    "true  = 每 10 秒且百分比变化时才发一条")
            .define("energy.chatStatus", false);

    // ===== 2026-11-19：无电能环境自动降级 =====
    private static final ForgeConfigSpec.BooleanValue ENERGY_AUTO_DETECT = BUILDER
            .comment("========== 无电能环境自动降级 ==========",
                    "有些整合包带一堆 fuel 枪（激光/等离子/电池弹），但没装任何能充电的模组，",
                    "玩家捡到枪充不上电，就永远按不出子弹（红字「电量不足」）。",
                    "",
                    "true  = 自动检测：整个环境里一处电都充不上的话，",
                    "        fuel 枪退回弹药点体系（按 ammo_weights.json 扣点），照样能打",
                    "false = 不检测，维持旧行为（没电就是没电）")
            .define("energy.autoDetect", true);

    // 2026-12-26 主人定：删掉 energy.forceAmmoMode。
    //   12-08 能量枪统一走特殊池以后，这个开关只剩「把枪踢出电量那条路」的效果，
    //   踢出去以后立刻被 SpecialPool.handles() 接走，等于什么都没改。
    //   没挂带 / 没电的能量枪本来就走特殊弹药（燃油、水杯那一类），不需要开关。

    private static final ForgeConfigSpec.IntValue ENERGY_DETECT_INTERVAL = BUILDER
            .comment("多久重新评估一次「这个玩家有没有电可用」（tick，20 = 1 秒）")
            .defineInRange("energy.detectInterval", 200, 20, 20_000);

    private static final ForgeConfigSpec.IntValue ENERGY_DETECT_WINDOW = BUILDER
            .comment("判定窗口：最近这么多 tick 内真充到过电，才算「有电环境」",
                    "默认 1200（1 分钟）。调大可避免偶尔充一次就永久算有电")
            .defineInRange("energy.detectWindow", 1200, 100, 240_000);

    // ===== 2026-12-08：特殊池（隐藏弹药条）=====
    //
    // 原本是「能量枪无电降级池」，2026-12-08 升级成通用特殊池：
    //   任何弹药口径对不上 8 类体系、或者不想让它污染普通弹药经济的枪，
    //   只要在 special_pool.json 里登记口径，就吃这条池。
    //
    // 背景：无电环境里能量枪退回弹药表后，按 ammo_weights 扣点，但能量弹的
    //   造价是普通弹的 5~10 倍，权重却一样（甚至落进 fallback=1），
    //   导致「基础挂带塞 135 发」，价格和容量完全对不上。
    //
    // 设计：
    //   · **隐藏弹药条** —— 不在 AmmoCategory 那 8 类里，弹药箱界面永远不显示
    //   · 满池默认 100 点，**不受弹药袋 / 挂带等级影响，不可升级**
    //   · **每次换弹按口径扣固定点数**，不按发数扣
    //     （800 发大弹匣和单发枪一样对待，避免大弹匣白嫖）

    private static final ForgeConfigSpec.IntValue SPECIAL_CAPACITY = BUILDER
            .comment("特殊弹药口径的容量（点），默认 100",
                    "这条池**不受弹药袋 / 挂带等级影响**，不可升级",
                    "只对 special_pool.json 里登记过的口径生效")
            .defineInRange("special.capacity", 100, 1, 100_000);

    private static final ForgeConfigSpec.IntValue SPECIAL_DEFAULT = BUILDER
            .comment("没在 special_pool.json 里登记的口径，每次换弹默认扣多少点",
                    "默认 10")
            .defineInRange("special.defaultCost", 10, 1, 1_000);

    private static final ForgeConfigSpec.BooleanValue SPECIAL_HUD = BUILDER
            .comment("特殊口径的 HUD 显示口径：",
                    "true  = 显示「还能换几次」（剩余点数 ÷ 每次扣点）",
                    "false = 不显示，只按点数结算")
            .define("special.hud", true);

    private static final ForgeConfigSpec.BooleanValue SPECIAL_CRATE = BUILDER
            .comment("弹药箱「全部补满」之后，本档能收的类别都吃饱了，剩下的零头是否自动补给特殊枪的弹药条",
                    "★ 这件事**完全在后台做，界面上不出现特殊池这一行**，原有各类的行不变",
                    "只有中级和高级箱会给（初级箱只管手枪 / 冲锋枪 / 霰弹，不管特殊枪）；",
                    "只在你点「全部补满」且本档类别全满时才触发，不会抢你手动分配的点数")
            .define("special.crateFill", true);

    private static final ForgeConfigSpec.IntValue SPECIAL_RATIO = BUILDER
            .comment("多少「待分配点数」换 1 点特殊口径，默认 1（1:1）",
                    "满池 100 点 = 100 点待分配点数，也就半份弹料的量",
                    "调大 = 特殊枪更贵；调小 = 更便宜")
            .defineInRange("special.crateRatio", 1, 1, 1000);

    // ===== 2026-11-19：全局弹药容量倍率 =====
    private static final ForgeConfigSpec.DoubleValue CAPACITY_MULTIPLIER = BUILDER
            .comment("========== 全局弹药容量倍率 ==========",
                    "把上面 capacity.<类>.<档> 那 48 个数字**整体**乘这个倍率，",
                    "不用逐个改，一个数就能调「硬核 / 爽包」。",
                    "",
                    "  0.1  = 容量只剩一成（极硬核，打几发就空）",
                    "  1.0  = 按表里的数值（默认）",
                    "  2.0  = 容量翻倍（爽包）",
                    "  10.0 = 容量十倍（超级爽）",
                    "",
                    "只影响**上限**，不改玩家已经存着的点数。调小之后存量会被压到新上限。")
            .defineInRange("capacityMultiplier", 1.0, 0.1, 10.0);

    // ==================== 微调（给整合包作者 / 创作向） ====================
    //
    // 这些以前都写死在代码里，2026-11-09 提上来：
    // 想做「硬核生存」或「爽包」的人，不用改代码，改这里就行。

    private static final ForgeConfigSpec.IntValue TUNE_REFILL_THRESHOLD = BUILDER
            .comment("========== 微调（整合包作者用） ==========",
                    "影子补弹阈值：枪上显示的备弹比账本少多少『发』才去补一次",
                    "调小 = 数字更跟手，但 NBT 写得勤（PvP 服务器建议 ≥ 8）；调大 = 更省性能")
            .defineInRange("tuning.dummyRefillThreshold", 8, 0, 1000);

    private static final ForgeConfigSpec.IntValue TUNE_WEIGHTS_FALLBACK = BUILDER
            .comment("口径权重表里没登记的弹，一发按多少『点』算",
                    "新枪包加了口径又懒得填表时，靠它兜底")
            .defineInRange("tuning.weightsFallback", 1, 1, 2_147_483_647);

    private static final ForgeConfigSpec.IntValue TUNE_WEIGHTS_MIN = BUILDER
            .comment("权重下限：表里填小于这个数的值会被压到这。",
                    "默认 1 —— 小于 1 会让「点数 ÷ 权重」越算越多（打过 1 发反而涨弹药）",
                    "0 = 不限制（⚠️ 0 会导致除零，非必要别动）")
            .defineInRange("tuning.weightsMin", 1, 0, 2_147_483_647);

    private static final ForgeConfigSpec.IntValue TUNE_WEIGHTS_MAX = BUILDER
            .comment("权重上限：表里填大于这个数的值会被压到这。",
                    "默认 2000000 —— 想给某把枪定「一发占满整个弹药袋」的超特权价，把它调大")
            .defineInRange("tuning.weightsMax", 2_000_000, 1, 2_147_483_647);

    // ===== 2026-12-09：危险方块（火焰/岩浆）判定参数 =====
    //
    // 以前这些全写死在 HazardUtil 里，整合包作者想让弹药对火更敏感
    //   （或者干脆做成防火）都得改 jar。现在全部提上来。
    private static final ForgeConfigSpec.IntValue TUNE_HAZARD_WARN_INTERVAL = BUILDER
            .comment("========== 危险方块（火焰/岩浆）==========",
                    "同一条「附近有热源」警告的静默间隔（tick，20 = 1 秒）",
                    "默认 600（30 秒）。调小 = 提醒更勤；调大 = 更少打扰")
            .defineInRange("tuning.hazard.warnIntervalTicks", 600, 0, 72_000);

    private static final ForgeConfigSpec.IntValue TUNE_HAZARD_DETONATE_RADIUS = BUILDER
            .comment("贴身自爆半径（格）：这个范围内有火/岩浆就当场炸掉",
                    "默认 1（贴身 3×3×3）。调大 = 更容易炸；0 = 永不因火自爆")
            .defineInRange("tuning.hazard.detonateRadius", 1, 0, 16);

    private static final ForgeConfigSpec.IntValue TUNE_HAZARD_NEAR_RADIUS = BUILDER
            .comment("近距扫描半径（格）：这个范围内有热源就警告",
                    "默认 5。必须 ≤ 远距半径")
            .defineInRange("tuning.hazard.nearRadius", 5, 0, 64);

    private static final ForgeConfigSpec.IntValue TUNE_HAZARD_FAR_RADIUS = BUILDER
            .comment("远距扫描半径（格）",
                    "默认 16")
            .defineInRange("tuning.hazard.farRadius", 16, 0, 128);

    private static final ForgeConfigSpec.IntValue TUNE_HAZARD_NEAR_INTERVAL = BUILDER
            .comment("近距扫描间隔（tick）。默认 40（2 秒）")
            .defineInRange("tuning.hazard.nearScanIntervalTicks", 40, 1, 72_000);

    private static final ForgeConfigSpec.IntValue TUNE_HAZARD_FAR_INTERVAL = BUILDER
            .comment("远距扫描间隔（tick）。默认 200（10 秒）")
            .defineInRange("tuning.hazard.farScanIntervalTicks", 200, 1, 72_000);

    private static final ForgeConfigSpec.DoubleValue TUNE_HAZARD_NOTIFY_RANGE = BUILDER
            .comment("警告广播给多少格内的玩家（格）。默认 24")
            .defineInRange("tuning.hazard.notifyRange", 24.0, 1.0, 256.0);

    private static final ForgeConfigSpec.BooleanValue TUNE_HAZARD_ENABLED = BUILDER
            .comment("危险方块机制总开关：",
                    "true  = 弹药遇火/岩浆自爆并警告（默认）",
                    "false = 完全关掉（弹药不怕火了，适合纯 PvP 服）")
            .define("tuning.hazard.enabled", true);

    // ===== 2026-12-09：模块系统槽位数 =====
    private static final ForgeConfigSpec.IntValue TUNE_MODULE_SLOTS = BUILDER
            .comment("========== 模块系统 ==========",
                    "每把枪能装几个模块（默认 6）",
                    "只有 ModuleSystem 的数据层在读，调大不会崩，但别设成负数")
            .defineInRange("tuning.moduleSlots", 6, 1, 64);

    private static final ForgeConfigSpec.IntValue TUNE_NANO_UNLOCK = BUILDER
            .comment("纳米通道解锁需要多少个纳米弹药（潜行右键）")
            .defineInRange("tuning.nanoUnlockCount", 10, 0, 1000);

    private static final ForgeConfigSpec.DoubleValue TUNE_ARMOR_BONUS = BUILDER
            .comment("任意一类弹药袋升到下界合金时的护甲加成（不叠加）；0 = 关掉")
            .defineInRange("tuning.netheriteArmorBonus", 8.0, 0.0, 30.0);

    private static final ForgeConfigSpec.IntValue TUNE_STATION_COOLDOWN = BUILDER
            .comment("弹药台 / 弹药台物品右键的冷却（tick，20 = 1 秒）")
            .defineInRange("tuning.stationCooldownTicks", 10, 0, 200);

    private static final ForgeConfigSpec.IntValue TUNE_POOL_BASIC = BUILDER
            .comment("初级补给包的弹药池容量（发）")
            .defineInRange("tuning.emergencyPool.basic", 200, 1, 1_000_000);
    private static final ForgeConfigSpec.IntValue TUNE_POOL_ADVANCED = BUILDER
            .comment("中级补给包的弹药池容量（发）")
            .defineInRange("tuning.emergencyPool.advanced", 400, 1, 1_000_000);
    private static final ForgeConfigSpec.IntValue TUNE_POOL_ELITE = BUILDER
            .comment("高级补给包的弹药池容量（发）")
            .defineInRange("tuning.emergencyPool.elite", 800, 1, 1_000_000);

    private static final ForgeConfigSpec.IntValue TUNE_STATION_SMALL = BUILDER
            .comment("弹药台（1 格）的弹药点容量，默认 5000（放下时是 0 点，要往里存弹）")
            .defineInRange("tuning.stationPoints.small", 5_000, 0, 100_000_000);

    private static final ForgeConfigSpec.IntValue TUNE_EXPLOSION_CAP = BUILDER
            .comment("普通弹药台的爆炸威力上限（默认 64 = 主人 12-10 定的一版上限，原版 TNT 才 4）",
                    "⚠️ 超过 64 在原版里不会让范围变大，只会让计算量爆炸（4096 条射线 × 每个格子），",
                    "   实测威力拉高会明显卡顿一下 —— 主人原话「直接填到 64，它的范围只有 64」")
            .defineInRange("tuning.explosionPowerCap", 64, 4, 128);
    private static final ForgeConfigSpec.IntValue TUNE_EXPLOSION_CREATIVE = BUILDER
            .comment("创造弹药台的爆炸威力（默认 64 = 一版上限）",
                    "⚠️ 同上一档，超过 64 换来的是卡顿而不是范围")
            .defineInRange("tuning.creativeExplosionPower", 64, 4, 128);
    // ===== 2026-12-14：弹药箱殉爆威力（主人定：跟着箱里的量动态变）=====
    //
    // 空箱不炸；威力 = 装满程度 × 这一档的满箱威力 × 扩容加成。
    //   满箱威力：初级 4（= TNT）/ 中级 8 / 高级 16（主人 12-14 报的数）
    //   扩容加成：没扩容 ×1，每升一级扩容加一档，下界合金（满扩容）× crateBlastUpgradeFactor
    //   → 高级箱满扩容后装满 = 16 × 4 = 64，只有它追得上创造弹药箱
    private static final ForgeConfigSpec.DoubleValue TUNE_CRATE_BLAST_BASIC = BUILDER
            .comment("初级弹药箱装满时的殉爆威力（原版 TNT 是 4）")
            .defineInRange("tuning.crateBlastFull.basic", 4.0, 0.0, 64.0);
    private static final ForgeConfigSpec.DoubleValue TUNE_CRATE_BLAST_INTERMEDIATE = BUILDER
            .comment("中级弹药箱装满时的殉爆威力")
            .defineInRange("tuning.crateBlastFull.intermediate", 8.0, 0.0, 64.0);
    private static final ForgeConfigSpec.DoubleValue TUNE_CRATE_BLAST_ADVANCED = BUILDER
            .comment("高级弹药箱装满时的殉爆威力（指没扩容的箱子）")
            .defineInRange("tuning.crateBlastFull.advanced", 16.0, 0.0, 64.0);
    private static final ForgeConfigSpec.DoubleValue TUNE_CRATE_BLAST_UPGRADE_FACTOR = BUILDER
            .comment("满扩容（下界合金）时，满箱威力是没扩容时的几倍；中间几级扩容按级数平均加",
                    "默认 4：高级箱 16 × 4 = 64，和创造弹药箱一样（初级 4 → 16，中级 8 → 32）")
            .defineInRange("tuning.crateBlastUpgradeFactor", 4.0, 1.0, 16.0);

    // ===== 2026-12-10：弹药台两条爆炸路径，拆成两个独立开关 =====
    //
    // 主人原话（12-10 01:40）：
    //   「苦力怕爆炸，它不跟着殉爆，也就这样吧……别等一个苦力怕进去把家炸了之后带着弹药箱一块爆了，
    //    给某些稍微想作弊的玩家留条活路，只有附近有火有岩浆再爆是比较好」
    //
    // 所以默认行为是：
    //   · 热源自爆（火/岩浆烤）→ 开
    //   · 被爆炸波及殉爆（苦力怕/TNT/火箭弹）→ 关
    //
    // 为什么拆成两个：以前共用一个 hazardEnabled，关一个两个都没了。
    //   主人要的是「怕苦力怕连爆，但保留散装弹药遇火会炸的设定」。
    private static final ForgeConfigSpec.BooleanValue TUNE_STATION_DETONATE_HEAT = BUILDER
            .comment("弹药台被火焰/岩浆烤到会不会自爆（默认 true）",
                    "这是「散装弹药易燃易爆」的设定本体，建议留着")
            .define("tuning.station.detonateOnHeat", true);
    private static final ForgeConfigSpec.BooleanValue TUNE_STATION_DETONATE_CHAIN = BUILDER
            .comment("弹药台被别的爆炸波及时会不会二次爆炸·殉爆（默认 false）",
                    "主人 2026-12-10 定：默认关。苦力怕/火箭弹炸到台子只毁台子本身，不带着家一起走",
                    "两条都关掉时，台子被点着、被炸都只是普通方块；提示文案改「爆破配置已关闭」")
            .define("tuning.station.detonateOnChain", false);

    private static final ForgeConfigSpec.IntValue TUNE_CHARGE_INTERVAL = BUILDER
            .comment("挂带自动充电的扫描间隔（tick）。调大省性能，调小充得快")
            .defineInRange("tuning.chargeScanIntervalTicks", 20, 1, 200);

    // ===== 生存弹药箱（2026-11-14 全部可配置）=====
    private static final ForgeConfigSpec.IntValue CRATE_BASE_BASIC = BUILDER
            .comment("初级弹药箱基础总容量（点）")
            .defineInRange("crate.baseCapacity.basic", 300, 1, 1_000_000);
    private static final ForgeConfigSpec.IntValue CRATE_BASE_INTERMEDIATE = BUILDER
            .comment("中级弹药箱基础总容量（点）")
            .defineInRange("crate.baseCapacity.intermediate", 600, 1, 1_000_000);
    private static final ForgeConfigSpec.IntValue CRATE_BASE_ADVANCED = BUILDER
            .comment("高级弹药箱基础总容量（点）")
            .defineInRange("crate.baseCapacity.advanced", 1000, 1, 1_000_000);

    private static final ForgeConfigSpec.DoubleValue CRATE_UP_IRON = BUILDER
            .comment("铁扩容倍率")
            .defineInRange("crate.upgrade.iron", 2.0, 1.0, 1000.0);
    private static final ForgeConfigSpec.DoubleValue CRATE_UP_GOLD = BUILDER
            .comment("金扩容倍率")
            .defineInRange("crate.upgrade.gold", 4.0, 1.0, 1000.0);
    private static final ForgeConfigSpec.DoubleValue CRATE_UP_DIAMOND = BUILDER
            .comment("钻石扩容倍率")
            .defineInRange("crate.upgrade.diamond", 6.0, 1.0, 1000.0);
    private static final ForgeConfigSpec.DoubleValue CRATE_UP_NETHERITE = BUILDER
            .comment("下界扩容倍率（下界之星太贵，默认直接 ×20）")
            .defineInRange("crate.upgrade.netherite", 20.0, 1.0, 1000.0);

    private static final ForgeConfigSpec.IntValue CRATE_COOK_TICKS = BUILDER
            .comment("一个复合弹料的制作时间（tick，20=1 秒）")
            .defineInRange("crate.cookTicks", 40, 1, 20_000);
    private static final ForgeConfigSpec.IntValue CRATE_SPEED_COOK_TICKS = BUILDER
            .comment("装了快速制作后的制作时间（tick）")
            .defineInRange("crate.speedCookTicks", 20, 1, 20_000);
    private static final ForgeConfigSpec.IntValue CRATE_POINTS_PER_MATERIAL = BUILDER
            .comment("一个复合弹料产出多少弹药点")
            .defineInRange("crate.pointsPerMaterial", 200, 1, 1_000_000);
    private static final ForgeConfigSpec.IntValue CRATE_EFFICIENCY_PCT = BUILDER
            .comment("高效产出加成百分比（默认 +30）")
            .defineInRange("crate.efficiencyBonusPct", 30, 0, 1000);
    private static final ForgeConfigSpec.IntValue CRATE_LUCKY_PCT = BUILDER
            .comment("幸运升级：制作完成不消耗弹料的概率（百分比）")
            .defineInRange("crate.luckyChancePct", 25, 0, 100);
    private static final ForgeConfigSpec.IntValue CRATE_BUTTON_STEP = BUILDER
            .comment("界面 [+N] 按钮一次分配多少点")
            .defineInRange("crate.buttonStep", 50, 1, 1_000_000);
    private static final ForgeConfigSpec.BooleanValue CRATE_DROP_FOLLOWS_KEEP = BUILDER
            .comment("死亡时弹药要不要保留（只管弹药点，不管物品）：",
                    "true = 跟随「死亡不掉落」规则：开了就保留弹药表，没开就清零",
                    "false = 无论开不开都保留弹药表")
            .define("crate.dropOnDeathFollowsKeepInventory", true);

    // ===== 无限弹药的 HUD 显示值（2026-11-20）=====
    //
    // 创造弹药盒解锁的枪/类别，弹药表不会掉，但 HUD 如果还按「点数 ÷ 权重」算，
    // 权重 70 的弹在基础容量下只显示 1 发，看着像坏了。
    // 所以无限状态直接写一个固定数字顶满进度条。
    //
    // ⚠️ 不是硬编码：整合包作者可以改，TaCZ 的 HUD 自己也有 min(ammoCount, 9999) 上限，
    // 填超过 9999 会被它截断，所以默认 9999。
    private static final ForgeConfigSpec.IntValue TUNE_INFINITE_HUD = BUILDER
            .comment("无限弹药的枪，HUD 上显示多少发",
                    "默认 9999 —— TaCZ 的 HUD 内部用 min(ammoCount, 9999)，填更大也会被截断",
                    "想显示小一点（比如 999）就改这里")
            .defineInRange("tuning.infiniteHudAmount", 9999, 1, 9999);

    // ===== 死亡规则：等级 vs 存量（2026-11-16 主人定，全部可配）=====
    //
    // 等级（弹药袋铜/铁/金/钻/下界、挂带基础/铁/金/钻/下界、纳米解锁）
    //   是花材料换来的**能力**，不是可掉落的物品 → 默认永久保留，跟 keepInventory 无关。
    // 存量（弹药点数、挂带电量的 RF）
    //   是可消耗的东西 → 默认跟随「死亡不掉落」规则，掉了就清零。

    private static final ForgeConfigSpec.BooleanValue KEEP_TIER_ON_DEATH = BUILDER
            .comment("死亡时是否永久保留弹药袋 / 挂带的**等级**（跟死亡不掉落规则无关）：",
                    "true  = 等级永远不丢，死了也还是铜/铁/金/钻/下界（默认）",
                    "false = 等级跟存量一起按下面的 keepStoredOnDeath 规则处理")
            .define("death.keepTier", true);

    private static final ForgeConfigSpec.BooleanValue KEEP_STORED_ON_DEATH = BUILDER
            .comment("死亡时是否保留**存量**（弹药点数 / 挂带电量 RF）：",
                    "true  = 跟随「死亡不掉落」规则：开了 keepInventory 才保留，没开就清零（默认）",
                    "false = 无论开不开都清零",
                    "如果想「无论怎样都保留存量」，把 crate.dropOnDeathFollowsKeepInventory 设成 false")
            .define("death.keepStored", true);

    private static final ForgeConfigSpec.BooleanValue KEEP_NANO_ON_DEATH = BUILDER
            .comment("死亡时是否保留纳米通道解锁状态 / 已收集样本：",
                    "true  = 永久保留（默认，和等级同待遇）",
                    "false = 跟随 death.keepTier 一起按死亡规则处理")
            .define("death.keepNanoUnlock", true);

    public static final ForgeConfigSpec SPEC = BUILDER.build();

    // ==================== 运行时缓存 ====================

    private static final Map<AmmoCategory, int[]> CAP = new EnumMap<>(AmmoCategory.class);
    public static boolean logReload = false;
    public static boolean showReloadMessage = true;
    public static boolean autoRefillOnSpawn = false;

    public static boolean hudEnabled = false;
    public static HudPosition hudPosition = HudPosition.BOTTOM_RIGHT;
    public static int hudPadding = 8;
    public static boolean hideWhenGuiOpen = true;
    public static boolean showBar = true;
    public static boolean showAllCategories = true;
    public static int colorText = 0xFFFFFF;
    public static int colorData = 0xFFAA00;
    public static int colorDim = 0x888888;

    // ===== 2026-11-21：HUD 拖动坐标 + V2 版式 =====
    /** HUD 左上角绝对 X（-1 = 按四角自动摆） */
    public static int hudX = -1;
    /** HUD 左上角绝对 Y（-1 = 按四角自动摆） */
    public static int hudY = -1;
    /** 单个弹药格子边长 */
    public static int hudCellSize = 26;
    /** 格子间距 */
    public static int hudCellGap = 3;
    /** 图标显示边长（16×16 源图按整数倍放大） */
    public static int hudIconSize = 0;
    /** 计量条高度 */
    public static int hudBarHeight = 6;
    /** 计量条分成几格 */
    public static int hudBarSegments = 6;
    /** 分段之间是否留 1px 黑缝 */
    public static boolean hudSegmentGap = true;
    /** 竖排（true）还是横排（false） */
    public static boolean hudVertical = false;
    /** 格子里是否显示剩余数字 */
    public static boolean hudShowAmount = false;
    /** 计量条底槽色 */
    public static int colorBarBg = 0x000000;
    /** 计量条已消耗部分色 */
    public static int colorBarEmpty = 0x000000;
    /** 计量条外框/刻度色 */
    public static int colorBarFrame = 0x000000;
    /** 格子底色 */
    public static int colorCellBg = 0x8B8B8B;
    /** 槽位上/左暗边 */
    public static int colorSlotShadow = 0x373737;
    /** 槽位下/右亮边 */
    public static int colorSlotLight = 0xFFFFFF;
    /** 格子边框色 */
    public static int colorBorder = 0x1A1A1A;

    // 应急补给包
    // 应急补给包（模式体系已删，见上方注释）
    public static int emergencyFlatAmount = 30;
    public static int emergencyCooldownTicks = 40;

    // 能量挂带
    public static int[] energyCapacity = {1_000_000, 2_000_000, 4_000_000, 8_000_000, 16_000_000};
    public static boolean energyFromBlocks = true;
    public static boolean energyFromItems = true;
    public static int energyBlockPerTick = 5_000;
    public static int energyChargeRadius = 2;
    public static int energyItemPerTick = 5_000;
    public static int energyFuelCostDefault = 300_000;
    public static boolean energyFallbackToAmmo = true;
    /** 能量枪是否用 TaCZ 原生 HUD 显示真实剩余弹药 */
    public static boolean energyTaczHud = true;
    /** 手持能量枪时是否刷电量百分比到动作栏 */
    public static boolean energyChatStatus = false;

    // ===== 2026-11-19 新增：无电能环境自动降级 =====
    // 背景：整合包可能带一堆 fuel 枪（激光/等离子/电池弹），却没有任何能充电的模组，
    //   玩家捡到枪充不上电 → 红字「电量不足」→ 永远废。实测「逆转未来2.3.3」
    //   有 38 把 fuel 枪、0 个能源模组，就是这个情况。
    // 做法：检测不到任何电能来源时，让 fuel 枪退回弹药点体系（按 ammo_weights 扣点），
    //   这样没电也能正常打，只是吃弹药袋而已。
    /** 是否自动检测电能环境（false = 永远当作有电，维持旧行为） */
    public static boolean energyAutoDetect = true;
    /** 探测间隔（tick）：多久重新评估一次「这个玩家有没有电可用」 */
    public static int energyDetectInterval = 200;
    /** 判定窗口（tick）：最近这么多 tick 内真充到过电，才算「有电环境」 */
    public static int energyDetectWindow = 1200;

    // ===== 2026-12-08：特殊池（隐藏弹药条）=====
    /** 特殊池容量（点），不可升级，弹药箱界面不显示 */
    public static int specialCapacity = 100;
    /** 没登记口径的默认扣点 */
    public static int specialDefaultCost = 10;
    /** 特殊池是否写 HUD（显示还能换几次） */
    public static boolean specialHud = true;
    /** 弹药箱「全部补满」后是否后台补特殊池 */
    public static boolean specialCrateFill = true;
    /** 多少待分配点数换 1 点特殊池 */
    public static int specialCrateRatio = 1;

    /** 全局弹药容量倍率 */
    public static double capacityMultiplier = 1.0;

    /** 无限弹药的 HUD 显示值（配置项 tuning.infiniteHudAmount） */
    public static int infiniteHudAmount = 9999;

    // 微调
    public static int refillThreshold = 8;
    public static int weightsFallback = 1;
    /** 权重下限 / 上限（配置项 tuning.weightsMin / weightsMax） */
    public static int weightsMin = 1;
    public static int weightsMax = 2_000_000;
    public static int nanoUnlockCount = 10;
    public static double netheriteArmorBonus = 8.0;
    public static int stationCooldownTicks = 10;
    public static int poolBasic = 200;
    public static int poolAdvanced = 400;
    public static int poolElite = 800;
    /** 弹药台的弹药点容量 */
    public static int stationPointsSmall = 5_000;
    /** 爆炸威力上限（可随便填，后果自负） */
    public static int explosionPowerCap = 64;
    public static int creativeExplosionPower = 64;
    /** 弹药箱装满时的殉爆威力（2026-12-14）：初级 / 中级 / 高级，空箱不炸 */
    public static double crateBlastFullBasic = 4.0;
    public static double crateBlastFullIntermediate = 8.0;
    public static double crateBlastFullAdvanced = 16.0;
    /** 满扩容时弹药箱的满箱威力是没扩容时的几倍（2026-12-14） */
    public static double crateBlastUpgradeFactor = 4.0;
    /** 2026-12-10：弹药台被火/岩浆烤到会不会自爆 */
    public static boolean stationDetonateHeat = true;
    /** 2026-12-10：弹药台被别的爆炸波及时会不会殉爆（默认关） */
    public static boolean stationDetonateChain = false;
    /** 两条都关掉 = 完全不炸，文案要跟着变 */
    public static boolean stationExplosionDisabled() {
        return !stationDetonateHeat && !stationDetonateChain;
    }
    public static int chargeScanInterval = 20;

    // ===== 2026-12-09：危险方块（火焰/岩浆）运行时值 =====
    public static boolean hazardEnabled = true;
    public static int hazardWarnInterval = 600;
    public static int hazardDetonateRadius = 1;
    public static int hazardNearRadius = 5;
    public static int hazardFarRadius = 16;
    public static int hazardNearInterval = 40;
    public static int hazardFarInterval = 200;
    public static double hazardNotifyRange = 24.0;

    /** 每把枪的模块槽位数（配置项 tuning.moduleSlots） */
    public static int moduleSlots = 6;

    /** 弹药箱各类分配比例（配置项 crate.share.*），启动时填充 */
    private static final Map<AmmoCategory, Integer> CRATE_SHARE_RUNTIME = new EnumMap<>(AmmoCategory.class);

    /**
     * 弹药箱某一类的分配比例。
     *
     * <p>不再有「写死的那张 BASE_WEIGHT 表」—— 读的是 {@code crate.share.<类>}。
     * 配置没加载完（早期调用）时退回内置默认值，保证不会算出 0 容量。
     */
    public static int crateShare(AmmoCategory c) {
        Integer v = CRATE_SHARE_RUNTIME.get(c);
        if (v == null) {
            return CRATE_SHARE_DEFAULTS.getOrDefault(c, 10);
        }
        return Math.max(0, v);
    }

    // ===== 生存弹药箱运行时值（2026-11-14 全部可配置）=====
    public static int crateBaseBasic = 300;
    public static int crateBaseIntermediate = 600;
    public static int crateBaseAdvanced = 1000;
    public static double crateUpgradeIron = 2.0;
    public static double crateUpgradeGold = 4.0;
    public static double crateUpgradeDiamond = 6.0;
    public static double crateUpgradeNetherite = 20.0;
    public static int crateCookTicks = 40;
    public static int crateSpeedCookTicks = 20;
    public static int cratePointsPerMaterial = 200;
    public static int crateEfficiencyBonusPct = 30;
    public static int crateLuckyChancePct = 25;
    public static int crateButtonStep = 50;
    public static boolean crateDropFollowsKeepInventory = true;
    /** 死亡时永久保留等级（弹药袋 / 挂带），跟 keepInventory 无关 */
    public static boolean keepTierOnDeath = true;
    /** 死亡时保留存量（弹药点数 / 电量），true = 跟随 keepInventory */
    public static boolean keepStoredOnDeath = true;
    /** 死亡时永久保留纳米解锁状态 */
    public static boolean keepNanoOnDeath = true;

    private Config() {
    }

    /** 某级能量挂带的容量（RF） */
    public static int energyCapacity(int tier) {
        int[] a = energyCapacity;
        int t = Math.max(0, Math.min(tier, a.length - 1));
        return a[t];
    }

    // ==================== 容量查询 ====================

    public static int baseCapacity(AmmoCategory c) {
        return cap(c, 0);
    }

    /**
     * 某类某一级**没乘倍率**的容量（配置界面显示 / 重置用）。
     *
     * <p>2026-12-26 修：界面以前拿 {@link #capacityFor}（已乘 capacityMultiplier）填输入框，
     * 保存时原样写回配置，下一次 bake 又乘一遍 —— 倍率不是 1 时，点一次保存容量就翻一次倍。
     * 界面要显示 / 写回的是配置里的原始值，走这两个方法。
     */
    public static int rawCapacity(AmmoCategory c, int tier) {
        int t = Math.max(0, Math.min(tier, 5));
        int[] arr = CAP.get(c);
        return arr == null ? DEFAULTS.get(c)[t] : arr[t];
    }

    /** 某类某一级容量的出厂默认值（配置界面「重置」用） */
    public static int defaultCapacity(AmmoCategory c, int tier) {
        return DEFAULTS.get(c)[Math.max(0, Math.min(tier, 5))];
    }

    public static int copperCapacity(AmmoCategory c) {
        return cap(c, 1);
    }

    public static int ironCapacity(AmmoCategory c) {
        return cap(c, 2);
    }

    public static int goldCapacity(AmmoCategory c) {
        return cap(c, 3);
    }

    public static int diamondCapacity(AmmoCategory c) {
        return cap(c, 4);
    }

    public static int netheriteCapacity(AmmoCategory c) {
        return cap(c, 5);
    }

    /**
     * 按等级取容量。
     *
     * @param tier 0=基础 1=铜 2=铁 3=金 4=钻石 5=下界合金
     */
    public static int capacityFor(AmmoCategory c, int tier) {
        return cap(c, Math.max(0, Math.min(tier, 5)));
    }

    private static int cap(AmmoCategory c, int tier) {
        int[] arr = CAP.get(c);
        int base;
        if (arr == null) {
            int[] d = DEFAULTS.get(c);
            base = d[tier];
        } else {
            base = arr[tier];
        }
        return applyCapacityMultiplier(base);
    }

    /**
     * 2026-11-19：**全局弹药容量倍率**。
     *
     * <p>主人要的功能：基础弹药容量可以整体缩放，0.1 ~ 10 倍，
     * 这样整合包作者想调「硬核/爽包」不用逐个改 8 类 × 6 档共 48 个数字，
     * 一个倍率全搞定。
     *
     * <p>作用点选在 {@link #cap(AmmoCategory, int)} —— 这是所有容量读取的**唯一入口**
     * （{@link #capacityFor}、HUD、补给包、弹药箱全走它），所以乘在这里一处生效。
     *
     * <p>⚠️ 不退化成 0：倍率再小也保底 1 点，否则「容量 0」会让弹药表彻底不能用
     * （打不了任何一发，玩家会以为模组坏了）。
     */
    public static int applyCapacityMultiplier(int base) {
        double m = capacityMultiplier;
        if (m == 1.0) {
            return base;   // 常规路径，不动
        }
        int scaled = (int) Math.round(base * m);
        return Math.max(1, scaled);
    }

    /**
     * 写回某类某一级的容量 —— **给配置界面用的**。
     *
     * 两件事一起做：
     *  ① 改 Forge 的 IntValue（这样保存时会写进 toml）
     *  ② 同步改运行时缓存 CAP（这样当场就生效，不用等重载）
     */
    public static void setCapacityValue(AmmoCategory c, int tier, int value) {
        ForgeConfigSpec.IntValue target = switch (tier) {
            case 1 -> COPPER.get(c);
            case 2 -> IRON.get(c);
            case 3 -> GOLD.get(c);
            case 4 -> DIAMOND.get(c);
            case 5 -> NETHERITE.get(c);
            default -> BASE.get(c);
        };
        if (target == null) {
            return;
        }
        int clamped = Math.max(1, Math.min(value, 1_000_000));
        target.set(clamped);

        int[] arr = CAP.get(c);
        if (arr != null) {
            // 2026-12-26 修：缓存和配置写同一个夹过的值（以前缓存存的是没夹的）
            arr[Math.max(0, Math.min(tier, 5))] = clamped;
        }
    }

    /**
     * 把当前静态字段的值写回 Forge 配置。
     *
     * 2026-11-09 修：Cloth 配置界面里除了容量，其它开关改完点保存本来不生效 ——
     * 因为保存只调了 {@link #bake()}，而它从配置文件读旧值，把界面改的静态值又覆盖回去。
     * 现在界面保存时先调用这里把静态值写进 spec，再由界面调 {@code SPEC.save()} 落盘。
     */
    public static void pushToSpec() {
        LOG_RELOAD.set(logReload);
        SHOW_RELOAD_MESSAGE.set(showReloadMessage);
        AUTO_REFILL_ON_SPAWN.set(autoRefillOnSpawn);

        HUD_ENABLED.set(hudEnabled);
        HUD_POSITION.set(hudPosition);
        HUD_PADDING.set(hudPadding);
        HUD_HIDE_WHEN_GUI_OPEN.set(hideWhenGuiOpen);
        HUD_SHOW_BAR.set(showBar);
        HUD_SHOW_ALL_CATEGORIES.set(showAllCategories);
        HUD_COLOR_TEXT.set(colorText);
        HUD_COLOR_DATA.set(colorData);
        HUD_COLOR_DIM.set(colorDim);
        HUD_X.set(hudX);
        HUD_Y.set(hudY);
        HUD_CELL_SIZE.set(hudCellSize);
        HUD_CELL_GAP.set(hudCellGap);
        HUD_ICON_SIZE.set(hudIconSize);
        HUD_BAR_HEIGHT.set(hudBarHeight);
        HUD_BAR_SEGMENTS.set(hudBarSegments);
        HUD_SEGMENT_GAP.set(hudSegmentGap);
        HUD_VERTICAL.set(hudVertical);
        HUD_SHOW_AMOUNT.set(hudShowAmount);
        HUD_COLOR_BAR_BG.set(colorBarBg);
        HUD_COLOR_BAR_EMPTY.set(colorBarEmpty);

        HUD_COLOR_BAR_FRAME.set(colorBarFrame);
        HUD_COLOR_CELL_BG.set(colorCellBg);

        HUD_COLOR_SLOT_SHADOW.set(colorSlotShadow);

        HUD_COLOR_SLOT_LIGHT.set(colorSlotLight);
        HUD_COLOR_BORDER.set(colorBorder);

        EMERGENCY_FLAT_AMOUNT.set(emergencyFlatAmount);
        EMERGENCY_COOLDOWN.set(emergencyCooldownTicks);

        ENERGY_CAP_BASE.set(energyCapacity[0]);
        ENERGY_CAP_IRON.set(energyCapacity[1]);
        ENERGY_CAP_GOLD.set(energyCapacity[2]);
        ENERGY_CAP_DIAMOND.set(energyCapacity[3]);
        ENERGY_CAP_NETHERITE.set(energyCapacity[4]);
        ENERGY_FROM_BLOCKS.set(energyFromBlocks);
        ENERGY_FROM_ITEMS.set(energyFromItems);
        ENERGY_CHARGE_RADIUS.set(energyChargeRadius);
        ENERGY_PER_TICK_BLOCK.set(energyBlockPerTick);
        ENERGY_PER_TICK_ITEM.set(energyItemPerTick);
        ENERGY_FALLBACK.set(energyFallbackToAmmo);
        ENERGY_FUEL_DEFAULT.set(energyFuelCostDefault);
        ENERGY_TACZ_HUD.set(energyTaczHud);
        ENERGY_CHAT_STATUS.set(energyChatStatus);

        TUNE_REFILL_THRESHOLD.set(refillThreshold);
        TUNE_WEIGHTS_FALLBACK.set(weightsFallback);
        TUNE_WEIGHTS_MIN.set(weightsMin);
        TUNE_WEIGHTS_MAX.set(weightsMax);
        TUNE_NANO_UNLOCK.set(nanoUnlockCount);
        TUNE_ARMOR_BONUS.set(netheriteArmorBonus);
        TUNE_STATION_COOLDOWN.set(stationCooldownTicks);
        TUNE_POOL_BASIC.set(poolBasic);
        TUNE_POOL_ADVANCED.set(poolAdvanced);
        TUNE_POOL_ELITE.set(poolElite);
        TUNE_STATION_SMALL.set(stationPointsSmall);
        TUNE_EXPLOSION_CAP.set(explosionPowerCap);
        TUNE_EXPLOSION_CREATIVE.set(creativeExplosionPower);
        TUNE_CRATE_BLAST_BASIC.set(crateBlastFullBasic);
        TUNE_CRATE_BLAST_INTERMEDIATE.set(crateBlastFullIntermediate);
        TUNE_CRATE_BLAST_ADVANCED.set(crateBlastFullAdvanced);
        TUNE_CRATE_BLAST_UPGRADE_FACTOR.set(crateBlastUpgradeFactor);
        TUNE_STATION_DETONATE_HEAT.set(stationDetonateHeat);
        TUNE_STATION_DETONATE_CHAIN.set(stationDetonateChain);
        TUNE_CHARGE_INTERVAL.set(chargeScanInterval);
        TUNE_HAZARD_ENABLED.set(hazardEnabled);
        TUNE_HAZARD_WARN_INTERVAL.set(hazardWarnInterval);
        TUNE_HAZARD_DETONATE_RADIUS.set(hazardDetonateRadius);
        TUNE_HAZARD_NEAR_RADIUS.set(hazardNearRadius);
        TUNE_HAZARD_FAR_RADIUS.set(hazardFarRadius);
        TUNE_HAZARD_NEAR_INTERVAL.set(hazardNearInterval);
        TUNE_HAZARD_FAR_INTERVAL.set(hazardFarInterval);
        TUNE_HAZARD_NOTIFY_RANGE.set(hazardNotifyRange);
        TUNE_MODULE_SLOTS.set(moduleSlots);
        for (AmmoCategory c : AmmoCategory.values()) {
            CRATE_SHARE.get(c).set(crateShare(c));
        }
        CRATE_BASE_BASIC.set(crateBaseBasic);
        CRATE_BASE_INTERMEDIATE.set(crateBaseIntermediate);
        CRATE_BASE_ADVANCED.set(crateBaseAdvanced);
        CRATE_UP_IRON.set(crateUpgradeIron);
        CRATE_UP_GOLD.set(crateUpgradeGold);
        CRATE_UP_DIAMOND.set(crateUpgradeDiamond);
        CRATE_UP_NETHERITE.set(crateUpgradeNetherite);
        CRATE_COOK_TICKS.set(crateCookTicks);
        CRATE_SPEED_COOK_TICKS.set(crateSpeedCookTicks);
        CRATE_POINTS_PER_MATERIAL.set(cratePointsPerMaterial);
        CRATE_EFFICIENCY_PCT.set(crateEfficiencyBonusPct);
        CRATE_LUCKY_PCT.set(crateLuckyChancePct);
        CRATE_BUTTON_STEP.set(crateButtonStep);
        CRATE_DROP_FOLLOWS_KEEP.set(crateDropFollowsKeepInventory);
        KEEP_TIER_ON_DEATH.set(keepTierOnDeath);
        KEEP_STORED_ON_DEATH.set(keepStoredOnDeath);
        KEEP_NANO_ON_DEATH.set(keepNanoOnDeath);
    }

    /** 等级显示名 */
    /** 给玩家看的档位名（走 lang：tier.tacz_ammodata.<档位>）；日志和命令仍用 tierName */
    public static net.minecraft.network.chat.MutableComponent tierNameComponent(int tier) {
        return net.minecraft.network.chat.Component.translatable("tier.tacz_ammodata." + Math.max(0, Math.min(tier, 5)));
    }

    public static String tierName(int tier) {
        return switch (tier) {
            case 1 -> "铜";
            case 2 -> "铁";
            case 3 -> "金";
            case 4 -> "钻石";
            case 5 -> "下界合金";
            default -> "基础";
        };
    }

    // ==================== 加载 ====================

    public static void bake() {
        try {
            // 配置变了容量表也跟着变，模块系统的容量缓存必须整体作废
            ModuleSystem.clearCapacityCache();
            for (AmmoCategory c : AmmoCategory.values()) {
                CAP.put(c, new int[]{
                        BASE.get(c).get(),
                        COPPER.get(c).get(),
                        IRON.get(c).get(),
                        GOLD.get(c).get(),
                        DIAMOND.get(c).get(),
                        NETHERITE.get(c).get()
                });
                CRATE_SHARE_RUNTIME.put(c, CRATE_SHARE.get(c).get());
            }
            logReload = LOG_RELOAD.get();
            showReloadMessage = SHOW_RELOAD_MESSAGE.get();
            autoRefillOnSpawn = AUTO_REFILL_ON_SPAWN.get();

            hudEnabled = HUD_ENABLED.get();
            hudPosition = HUD_POSITION.get();
            hudPadding = HUD_PADDING.get();
            hideWhenGuiOpen = HUD_HIDE_WHEN_GUI_OPEN.get();
            showBar = HUD_SHOW_BAR.get();
            showAllCategories = HUD_SHOW_ALL_CATEGORIES.get();
            colorText = HUD_COLOR_TEXT.get();
            colorData = HUD_COLOR_DATA.get();
            colorDim = HUD_COLOR_DIM.get();
            hudX = HUD_X.get();
            hudY = HUD_Y.get();
            hudCellSize = HUD_CELL_SIZE.get();
            hudCellGap = HUD_CELL_GAP.get();
            hudIconSize = HUD_ICON_SIZE.get();
            hudBarHeight = HUD_BAR_HEIGHT.get();
            hudBarSegments = HUD_BAR_SEGMENTS.get();
            hudSegmentGap = HUD_SEGMENT_GAP.get();
            hudVertical = HUD_VERTICAL.get();
            hudShowAmount = HUD_SHOW_AMOUNT.get();
            colorBarBg = HUD_COLOR_BAR_BG.get();
            colorBarEmpty = HUD_COLOR_BAR_EMPTY.get();

            colorBarFrame = HUD_COLOR_BAR_FRAME.get();
            colorCellBg = HUD_COLOR_CELL_BG.get();

            colorSlotShadow = HUD_COLOR_SLOT_SHADOW.get();

            colorSlotLight = HUD_COLOR_SLOT_LIGHT.get();
            colorBorder = HUD_COLOR_BORDER.get();
            emergencyFlatAmount = EMERGENCY_FLAT_AMOUNT.get();
            emergencyCooldownTicks = EMERGENCY_COOLDOWN.get();
            energyCapacity = new int[]{
                    ENERGY_CAP_BASE.get(), ENERGY_CAP_IRON.get(), ENERGY_CAP_GOLD.get(),
                    ENERGY_CAP_DIAMOND.get(), ENERGY_CAP_NETHERITE.get()
            };
            energyFromBlocks = ENERGY_FROM_BLOCKS.get();
            energyFromItems = ENERGY_FROM_ITEMS.get();
            energyBlockPerTick = ENERGY_PER_TICK_BLOCK.get();
            energyChargeRadius = ENERGY_CHARGE_RADIUS.get();
            energyItemPerTick = ENERGY_PER_TICK_ITEM.get();
            energyFuelCostDefault = ENERGY_FUEL_DEFAULT.get();
            energyFallbackToAmmo = ENERGY_FALLBACK.get();
            energyTaczHud = ENERGY_TACZ_HUD.get();
            energyChatStatus = ENERGY_CHAT_STATUS.get();
            energyAutoDetect = ENERGY_AUTO_DETECT.get();
            energyDetectInterval = ENERGY_DETECT_INTERVAL.get();
            energyDetectWindow = ENERGY_DETECT_WINDOW.get();
            specialCapacity = SPECIAL_CAPACITY.get();
            specialDefaultCost = SPECIAL_DEFAULT.get();
            specialHud = SPECIAL_HUD.get();
            specialCrateFill = SPECIAL_CRATE.get();
            specialCrateRatio = SPECIAL_RATIO.get();
            capacityMultiplier = CAPACITY_MULTIPLIER.get();
            infiniteHudAmount = TUNE_INFINITE_HUD.get();
            refillThreshold = TUNE_REFILL_THRESHOLD.get();
            weightsFallback = TUNE_WEIGHTS_FALLBACK.get();
            weightsMin = TUNE_WEIGHTS_MIN.get();
            weightsMax = TUNE_WEIGHTS_MAX.get();
            nanoUnlockCount = TUNE_NANO_UNLOCK.get();
            netheriteArmorBonus = TUNE_ARMOR_BONUS.get();
            stationCooldownTicks = TUNE_STATION_COOLDOWN.get();
            poolBasic = TUNE_POOL_BASIC.get();
            poolAdvanced = TUNE_POOL_ADVANCED.get();
            poolElite = TUNE_POOL_ELITE.get();
            stationPointsSmall = TUNE_STATION_SMALL.get();
            explosionPowerCap = TUNE_EXPLOSION_CAP.get();
            creativeExplosionPower = TUNE_EXPLOSION_CREATIVE.get();
            crateBlastFullBasic = TUNE_CRATE_BLAST_BASIC.get();
            crateBlastFullIntermediate = TUNE_CRATE_BLAST_INTERMEDIATE.get();
            crateBlastFullAdvanced = TUNE_CRATE_BLAST_ADVANCED.get();
            crateBlastUpgradeFactor = TUNE_CRATE_BLAST_UPGRADE_FACTOR.get();
            stationDetonateHeat = TUNE_STATION_DETONATE_HEAT.get();
            stationDetonateChain = TUNE_STATION_DETONATE_CHAIN.get();
            chargeScanInterval = TUNE_CHARGE_INTERVAL.get();
            hazardEnabled = TUNE_HAZARD_ENABLED.get();
            hazardWarnInterval = TUNE_HAZARD_WARN_INTERVAL.get();
            hazardDetonateRadius = TUNE_HAZARD_DETONATE_RADIUS.get();
            hazardNearRadius = TUNE_HAZARD_NEAR_RADIUS.get();
            hazardFarRadius = TUNE_HAZARD_FAR_RADIUS.get();
            hazardNearInterval = TUNE_HAZARD_NEAR_INTERVAL.get();
            hazardFarInterval = TUNE_HAZARD_FAR_INTERVAL.get();
            hazardNotifyRange = TUNE_HAZARD_NOTIFY_RANGE.get();
            moduleSlots = TUNE_MODULE_SLOTS.get();
            crateBaseBasic = CRATE_BASE_BASIC.get();
            crateBaseIntermediate = CRATE_BASE_INTERMEDIATE.get();
            crateBaseAdvanced = CRATE_BASE_ADVANCED.get();
            crateUpgradeIron = CRATE_UP_IRON.get();
            crateUpgradeGold = CRATE_UP_GOLD.get();
            crateUpgradeDiamond = CRATE_UP_DIAMOND.get();
            crateUpgradeNetherite = CRATE_UP_NETHERITE.get();
            crateCookTicks = CRATE_COOK_TICKS.get();
            crateSpeedCookTicks = CRATE_SPEED_COOK_TICKS.get();
            cratePointsPerMaterial = CRATE_POINTS_PER_MATERIAL.get();
            crateEfficiencyBonusPct = CRATE_EFFICIENCY_PCT.get();
            crateLuckyChancePct = CRATE_LUCKY_PCT.get();
            crateButtonStep = CRATE_BUTTON_STEP.get();
            crateDropFollowsKeepInventory = CRATE_DROP_FOLLOWS_KEEP.get();
            keepTierOnDeath = KEEP_TIER_ON_DEATH.get();
            keepStoredOnDeath = KEEP_STORED_ON_DEATH.get();
            keepNanoOnDeath = KEEP_NANO_ON_DEATH.get();
        } catch (IllegalStateException ignored) {
            // 配置尚未加载完，先用默认值顶着
        }
    }
}
