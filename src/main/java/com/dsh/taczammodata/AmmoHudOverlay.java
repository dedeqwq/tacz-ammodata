package com.dsh.taczammodata;

import com.tacz.guns.api.item.IGun;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 自制弹药 HUD —— 版式 V2（2026-11-21 主人拍板）。
 *
 * <pre>
 * ┌────┬────┬────┬────┬────┬────┬────┐
 * │ 🅘 │ 🅘 │ 🅘 │ 🅘 │ 🅘 │ 🅘 │ 🅘 │  ← 图标区 32×32
 * ├────┼────┼────┼────┼────┼────┼────┤
 * │████│██░░│█░░░│█░░░│▌░░░│▏░░░│░░░░│  ← 计量条 6px 黄条 #FFF200 连续填充
 * └────┴────┴────┴────┴────┴────┴────┘
 *  手枪  冲锋  霰弹  步枪  狙击  机枪  火箭
 * </pre>
 *
 * ===== 关键设计 =====
 * <ul>
 *   <li>格子默认 42×42（图标 32 + 条 6 + 边框 4），间距 6，7 类横排</li>
 *   <li>图标源文件是 16×16，**按整数倍**放大到 32（非整数倍会让像素画变糊）</li>
 *   <li>黄条按剩余**比例连续**填充，不是 10% 一档；打掉部分灰、底槽深灰</li>
 *   <li>可拖动：坐标存 {@code hud.x} / {@code hud.y}，-1 = 按四角自动摆</li>
 *   <li>编辑态由 {@link HudEditScreen} 打开，强制显示（绕开 hideWhenGuiOpen）</li>
 * </ul>
 *
 * ===== 为什么默认关闭 =====
 * TaCZ 原生 HUD 显示的「备弹数」**本来就是本模组写进 DummyAmmo 的值**
 * （GunHudOverlay.java:189 {@code cacheInventoryAmmoCount = iGun.getDummyAmmoAmount(stack)}），
 * 所以功能上一点没少，还省得两个 HUD 打架、也不用为它适配所有枪包。
 *
 * ===== 为什么不关掉 TaCZ 那个 =====
 * TaCZ 有配置开关（RenderConfig.GUN_HUD_ENABLE / tacz-client.toml 的 GunHUDEnable），
 * 但靠改配置文件对小白不友好，靠 mixin 又会跟 TaCZ 版本绑死
 * （主人原话：「TaCZ 那个版本特别多，改了之后版本就会爆炸」）。
 * 所以本模组**不动 TaCZ 任何东西**。
 */
@Mod.EventBusSubscriber(modid = TaczAmmoData.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AmmoHudOverlay implements IGuiOverlay {

    public static final AmmoHudOverlay INSTANCE = new AmmoHudOverlay();

    /** 编辑态：由 HudEditScreen 置位，强制显示并接管位置 */
    public static boolean editMode = false;

    /** 黄条主色 #FFF200 */
    private static final int COLOR_BAR_FILL = 0xFFFFF200;
    /** 黄条亮边（顶部 1px） */
    private static final int COLOR_BAR_HILIGHT = 0xFFFFFF66;
    /** 无数据时的图标色调（乘算），偏灰 */
    private static final float DIM_FACTOR = 0.45f;

    /** 图标贴图路径，按 AmmoCategory 顺序 */
    private static final ResourceLocation[] ICONS = new ResourceLocation[AmmoCategory.values().length];

    static {
        AmmoCategory[] cats = AmmoCategory.values();
        for (int i = 0; i < cats.length; i++) {
            ICONS[i] = new ResourceLocation(TaczAmmoData.MODID, "textures/hud/" + cats[i].key() + ".png");
        }
    }

    private static int DEBUG_COUNTER = 0;

    private AmmoHudOverlay() {
    }

    @SubscribeEvent
    public static void registerOverlays(RegisterGuiOverlaysEvent event) {
        // ⚠️ 2026-11-14 改：原来用 registerAbove("tacz:tac_gun_hud_overlay")，
        //    而 Forge 的 register() 里对「参照物没注册过」是直接 checkState 抛异常的 ——
        //    只要 TaCZ 的 ClientSetupEvent 比我们晚跑（mod 加载顺序一变就会），
        //    客户端启动阶段就崩。改成 registerAboveAll 不依赖任何别的模组的注册顺序。
        event.registerAboveAll("ammo_data_hud", INSTANCE);
    }

    // ==================== 几何计算（拖动屏也要用，抽成静态） ====================

    /** 当前应该显示几个格子 */
    public static AmmoCategory[] visibleCategories(Player player) {
        if (Config.showAllCategories) {
            return AmmoCategory.values();
        }
        AmmoCategory held = heldCategory(player);
        return held != null ? new AmmoCategory[]{held} : new AmmoCategory[0];
    }

    /** 手上那把枪属于哪一类，没有则 null */
    public static AmmoCategory heldCategory(Player player) {
        if (player == null) {
            return null;
        }
        return heldCategoryFromStacks(player.getMainHandItem(), player.getOffhandItem());
    }

    public static AmmoCategory heldCategoryFromStacks(ItemStack main, ItemStack off) {
        if (IGun.getIGunOrNull(main) != null) {
            return AmmoCategory.ofGun(main);
        }
        if (IGun.getIGunOrNull(off) != null) {
            return AmmoCategory.ofGun(off);
        }
        return null;
    }

    /** 整块 HUD 的总宽度 */
    public static int totalWidth(int cellCount) {
        if (cellCount <= 0) {
            return 0;
        }
        if (Config.hudVertical) {
            return Config.hudCellSize;
        }
        return cellCount * Config.hudCellSize + (cellCount - 1) * Config.hudCellGap;
    }

    /** 整块 HUD 的总高度 */
    public static int totalHeight(int cellCount) {
        if (cellCount <= 0) {
            return 0;
        }
        if (Config.hudVertical) {
            return cellCount * Config.hudCellSize + (cellCount - 1) * Config.hudCellGap;
        }
        return Config.hudCellSize;
    }

    /**
     * 算出 HUD 左上角坐标。
     *
     * <p>hud.x / hud.y >= 0 时直接用（拖过的位置）；
     * 否则按 hud.position 的四角 + hud.padding 自动摆。
     */
    public static int[] resolveOrigin(int cellCount, int screenWidth, int screenHeight) {
        int w = totalWidth(cellCount);
        int h = totalHeight(cellCount);
        int pad = Config.hudPadding;

        if (Config.hudX >= 0 && Config.hudY >= 0) {
            // 拖过：直接用，但夹在屏幕内，防止分辨率变了之后 HUD 跑到屏幕外
            int x = Math.max(0, Math.min(Config.hudX, Math.max(0, screenWidth - w)));
            int y = Math.max(0, Math.min(Config.hudY, Math.max(0, screenHeight - h)));
            return new int[]{x, y};
        }

        return switch (Config.hudPosition) {
            case TOP_LEFT -> new int[]{pad, pad};
            case TOP_RIGHT -> new int[]{Math.max(pad, screenWidth - w - pad), pad};
            case BOTTOM_LEFT -> new int[]{pad, Math.max(pad, screenHeight - h - pad)};
            default -> new int[]{Math.max(pad, screenWidth - w - pad), Math.max(pad, screenHeight - h - pad)};
        };
    }

    // ==================== 渲染 ====================

    @Override
    public void render(ForgeGui gui, GuiGraphics graphics,
                       float partialTick, int screenWidth, int screenHeight) {
        // 编辑态由 HudEditScreen 自己画（那屏是 Screen，不经过 overlay）
        if (editMode) {
            return;
        }
        if (!Config.hudEnabled) {
            return;   // 默认就是这里返回（关闭状态）
        }

        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.options.hideGui) {
            return;
        }
        if (Config.hideWhenGuiOpen && mc.screen != null) {
            return;
        }
        if (!AmmoNetwork.ClientAmmoCache.hasData()) {
            return;
        }

        AmmoCategory[] cats = visibleCategories(player);
        if (cats.length == 0) {
            return;
        }

        AmmoCategory held = heldCategory(player);
        int[] origin = resolveOrigin(cats.length, screenWidth, screenHeight);
        // 数字显示由配置控制（设计稿 V2 默认不显示，V3 才显示）
        drawPanel(graphics, mc.font, cats, held, origin[0], origin[1], Config.hudShowAmount);
    }

    /**
     * 画整块 HUD。拖动屏也用这个方法，保证「拖动时看到的就是最终效果」。
     *
     * @param showNumbers true = 画剩余数量小字
     */
    public static void drawPanel(GuiGraphics graphics, Font font, AmmoCategory[] cats,
                                 AmmoCategory held, int originX, int originY, boolean showNumbers) {
        int cell = Config.hudCellSize;
        int gap = Config.hudCellGap;
        int iconSize = Config.hudIconSize;
        int barH = Config.hudBarHeight;
        int segs = Config.hudBarSegments;
        boolean segGap = Config.hudSegmentGap;
        boolean vertical = Config.hudVertical;

        // ---- 整排连通的灰底（2026-11-22 主人要求：不要镂空，用灰条连成一整排）----
        // 先把整块 HUD 区域铺一层灰色底板，格子之间的缝隙就变成同色，不再是"镂空"
        int panelW = totalWidth(cats.length);
        int panelH = totalHeight(cats.length);
        graphics.fill(originX, originY, originX + panelW, originY + panelH,
                opaque(Config.colorCellBg));

        // ===== 临时诊断（2026-11-22，确认条为什么看不见）=====
        // 每 256 帧往日志写一次关键值，查完就删
        if ((DEBUG_COUNTER++ & 0xFF) == 0 && cats.length > 0) {
            AmmoCategory c0 = cats[0];
            int a0 = AmmoNetwork.ClientAmmoCache.amount(c0);
            int cp0 = AmmoNetwork.ClientAmmoCache.capacity(c0);
            float r0 = cp0 > 0 ? Math.min(1.0f, a0 / (float) cp0) : 0f;
            TaczAmmoData.LOGGER.info(
                    "[HUD-DEBUG] cell={} barH={} segs={} showBar={} | {} amt={} cap={} ratio={} | barY={} originY={}",
                    cell, barH, segs, Config.showBar,
                    c0.key(), a0, cp0, r0,
                    originY + cell - barH - 1, originY);
        }

        for (int i = 0; i < cats.length; i++) {
            AmmoCategory c = cats[i];
            int x = originX + (vertical ? 0 : i * (cell + gap));
            int y = originY + (vertical ? i * (cell + gap) : 0);

            boolean active = (c == held);
            int amt = AmmoNetwork.ClientAmmoCache.amount(c);
            int cap = AmmoNetwork.ClientAmmoCache.capacity(c);
            float ratio = cap > 0 ? Math.min(1.0f, amt / (float) cap) : 0f;

            // ---- 格子边框：只画凹槽的暗/亮边，底色已经由整块底板铺好了 ----
            drawInventorySlot(graphics, x, y, cell, false);

            // ---- 图标：吸附到源图的整数倍，永不糊 ----
            // 像素画只有整数倍才是清晰的：16→16/32/48，32→32/64
            // 格子可以连续缩放，图标在整数倍之间跳，格子内多出来的部分留白
            int avail = cell - barH - 2;
            int srcSize = iconSourceSize(ICONS[c.ordinal()]);
            int isz;
            if (iconSize > 0) {
                // 用户手动指定：取不超过格子和不大于指定值的最大整数倍
                int limit = Math.min(iconSize, avail);
                isz = snapToMultiple(limit, srcSize);
            } else {
                // 自动：在格子容得下的前提下取最大整数倍
                isz = snapToMultiple(avail, srcSize);
            }
            isz = Math.max(1, isz);
            int iconX = x + (cell - isz) / 2;
            int iconY = y + 1 + Math.max(0, (avail - isz) / 2);
            blitIcon(graphics, ICONS[c.ordinal()], iconX, iconY, isz, 0);

            // ---- 分段计量条（一格一格）----
            int barX = x + 2;
            int barY = y + cell - barH - 1;
            int barW = cell - 4;
            if (Config.showBar && barW > 0 && barH > 0) {
                drawSegmentedBar(graphics, barX, barY, barW, barH, segs, ratio, active);
            }

            // ---- 数量小字（可选）----
            if (showNumbers) {
                String txt = String.valueOf(amt);   // 2026-11-22 主人要求：显示当前数量，不要 MAX
                int tw = font.width(txt);
                if (tw + 4 <= cell) {
                    graphics.drawString(font, txt, x + cell - tw - 2, y + 2, 0xFF000000, false);
                    graphics.drawString(font, txt, x + cell - tw - 3, y + 1,
                            active ? 0xFFFFFFFF : 0xFFAAAAAA, false);
                }
            }
        }
    }

    /**
     * 画槽位的边框（MC 物品栏那种凹陷感）。
     *
     * @param fillBase true = 连底色一起画；false = 只画边框（底板已经统一铺过）
     */
    private static void drawInventorySlot(GuiGraphics graphics, int x, int y, int cell,
                                          boolean fillBase) {
        int base   = opaque(Config.colorCellBg);
        int shadow = opaque(Config.colorSlotShadow);
        int light  = opaque(Config.colorSlotLight);
        int b = 2;

        if (fillBase) {
            graphics.fill(x, y, x + cell, y + cell, base);
        }
        // 上 + 左 暗（内阴影）
        graphics.fill(x, y, x + cell, y + b, shadow);
        graphics.fill(x, y, x + b, y + cell, shadow);
        // 下 + 右 亮（高光）
        graphics.fill(x, y + cell - b, x + cell, y + cell, light);
        graphics.fill(x + cell - b, y, x + cell, y + cell, light);
    }

    /**
     * 画计量条（2026-11-22 按主人的手绘稿重做）。
     *
     * <p>核心区别（之前做错了）：
     * <ul>
     *   <li><b>黄色是连续填充</b>，可以停在任意位置（25% / 75% 都行），不是一格一格开关</li>
     *   <li><b>黑色竖线只是装饰</b>，像容器的刻度，固定等距，不参与填充判断</li>
     *   <li><b>外圈有 1px 黑框</b>，做出「容器」的感觉</li>
     * </ul>
     *
     * <p>绘制顺序：容器底 → 连续黄条 → 装饰竖线 → 外框（竖线画在黄条上面，所以会「切断」黄条）
     */
    private static void drawSegmentedBar(GuiGraphics graphics, int barX, int barY,
                                         int barW, int barH, int segs,
                                         float ratio, boolean active) {
        int frame = opaque(Config.colorBarFrame);
        int bgColor = opaque(Config.colorBarBg);

        // 1) 容器底
        graphics.fill(barX, barY, barX + barW, barY + barH, bgColor);

        // 2) 连续填充（内缩 1px，给外框让位）
        int innerX = barX + 1;
        int innerY = barY + 1;
        int innerW = barW - 2;
        int innerH = barH - 2;
        if (innerW > 0 && innerH > 0) {
            int filled = Math.round(innerW * ratio);
            if (filled > 0) {
                int yellow = COLOR_BAR_FILL;   // 2026-11-22 修：不再按 active 变暗，否则在黑色容器里看成黑色
                graphics.fill(innerX, innerY, innerX + filled, innerY + innerH, yellow);
                // 液面高光：顶部 1px 更亮
                if (innerH >= 3) {
                    int hi = COLOR_BAR_HILIGHT;
                    graphics.fill(innerX, innerY, innerX + filled, innerY + 1, hi);
                }
            }
        }

        // 3) 装饰竖线（等距刻度，盖在黄条上）
        if (segs > 1 && innerW > 0) {
            for (int s = 1; s < segs; s++) {
                int lx = innerX + (innerW * s) / segs;
                graphics.fill(lx, innerY, lx + 1, innerY + innerH, frame);
            }
        }

        // 4) 外框（1px）
        graphics.fill(barX, barY, barX + barW, barY + 1, frame);                    // 上
        graphics.fill(barX, barY + barH - 1, barX + barW, barY + barH, frame);      // 下
        graphics.fill(barX, barY, barX + 1, barY + barH, frame);                    // 左
        graphics.fill(barX + barW - 1, barY, barX + barW, barY + barH, frame);      // 右
    }

    /** 图标源图尺寸缓存：ResourceLocation → 边长（正图，取宽高较小值） */
    private static final java.util.Map<ResourceLocation, Integer> ICON_SRC_SIZE =
            new java.util.HashMap<>();

    /**
     * 自动读出 PNG 的真实边长（2026-11-22 主人要求「不要配，别容易出错」）。
     *
     * <p>做法：直接读 PNG 文件头。PNG 前 8 字节是魔数，紧接着 4 字节长度 + "IHDR"，
     * 然后 offset 16..19 是宽、20..23 是高（都是大端 32 位）。
     * 只读 24 字节，不解析整张图，开销可以忽略，而且读一次就缓存。
     *
     * <p>想换成 32×32 的图标，直接把 png 换成 32×32 就行，代码零改动。
     */
    private static int iconSourceSize(ResourceLocation tex) {
        Integer cached = ICON_SRC_SIZE.get(tex);
        if (cached != null) {
            return cached;
        }
        int size = 16;   // 读失败就按 16 兜底，保证不会崩
        try {
            var mc = Minecraft.getInstance();
            var res = mc.getResourceManager().getResource(tex);
            if (res.isPresent()) {
                try (var in = res.get().open()) {
                    byte[] head = new byte[24];
                    if (in.readNBytes(head, 0, 24) == 24
                            && (head[0] & 0xFF) == 0x89 && head[1] == 'P'
                            && head[2] == 'N' && head[3] == 'G') {
                        int w = beInt(head, 16);
                        int h = beInt(head, 20);
                        int v = Math.min(w, h);
                        if (v > 0) {
                            size = v;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // 资源还没加载完 / 路径不对 —— 走兜底值，下一帧会再试
        }
        ICON_SRC_SIZE.put(tex, size);
        return size;
    }

    /** 大端 32 位整数 */
    private static int beInt(byte[] b, int off) {
        return ((b[off] & 0xFF) << 24) | ((b[off + 1] & 0xFF) << 16)
                | ((b[off + 2] & 0xFF) << 8) | (b[off + 3] & 0xFF);
    }

    /**
     * 把「想要的显示尺寸」吸附到源图的整数倍档位。
     *
     * <p>像素画的铁律：整数倍才清晰。源图 16 的档位是 16/32/48，源图 32 的是 32/64。
     *
     * <p>⚠️ 2026-11-22 修的 bug：原来放不下 1 倍就返回 0，
     * 导致 32×32 的图标塞进 16px 空间时被画成 1×1 像素 —— 看起来就是「图标丢失」。
     * 现在放不下整数倍时会缩到可用尺寸（会丢点细节，但至少能看见）。
     *
     * @param want 格子里能用的空间
     * @param src  源图像素尺寸
     */
    private static int snapToMultiple(int want, int src) {
        if (src <= 0 || want <= 0) {
            return 0;
        }
        // 优先：能放下的最大整数倍
        for (int mul = 3; mul >= 1; mul--) {
            int v = src * mul;
            if (v <= want) {
                return v;
            }
        }
        // 连 1 倍都放不下：缩到可用空间，绝不返回 0
        return want;
    }

    /**
     * 用 blit 画图标。
     *
     * <p>最后两个参数是**源图的实际像素尺寸**，由 {@link #iconSourceSize} 自动读出。
     * 所以图标是 16×16 还是 32×32 都不用管，换图即可。
     */
    private static void blitIcon(GuiGraphics graphics, ResourceLocation tex,
                                 int x, int y, int size, int tintIgnored) {
        int src = iconSourceSize(tex);
        graphics.blit(tex, x, y, 0, 0, size, size, src, src);
    }

    /** ARGB 里塞满 alpha，避免 fill 时被当成透明 */
    private static int opaque(int rgb) {
        return 0xFF000000 | (rgb & 0xFFFFFF);
    }

    /** 把颜色按系数压暗（同时压 RGB，保留 alpha） */
    private static int dimColor(int argb, float factor) {
        int a = (argb >>> 24) & 0xFF;
        int r = (int) (((argb >> 16) & 0xFF) * factor);
        int g = (int) (((argb >> 8) & 0xFF) * factor);
        int b = (int) ((argb & 0xFF) * factor);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int dimTint(float factor) {
        int v = (int) (255 * factor);
        return (0xFF << 24) | (v << 16) | (v << 8) | v;
    }

    // 兼容旧的调用点（如果有别处引用）
    public static void invalidate() {
        // 图标是静态路径，无需缓存清理；留个空方法方便以后加贴图重载
    }
}
