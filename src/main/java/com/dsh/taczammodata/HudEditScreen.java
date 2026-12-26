package com.dsh.taczammodata;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * HUD 位置调整屏（设计稿里「拖动方案」那一节）。
 *
 * <p>行为：
 * <ul>
 *   <li>背景压暗，HUD 浮在中间可以拖</li>
 *   <li>松手立即写入 {@code hud.x} / {@code hud.y}（写进 Config 静态字段，关屏时落盘）</li>
 *   <li>ESC 关闭并保存</li>
 *   <li>**不占快捷键** —— 整合包作者会自己加键，避免撞车（主人明确要求）</li>
 *   <li>编辑态强制显示，绕开 {@code hud.hideWhenGuiOpen}</li>
 * </ul>
 *
 * <p>入口：配置界面的「▶ 调整 HUD 位置」开关（没有对应的命令）。</p>
 */
@OnlyIn(Dist.CLIENT)
public final class HudEditScreen extends Screen {

    private static final int DIM_BACKDROP = 0xB0000000;
    private static final int OUTLINE = 0xFFFFF200;
    private static final int HINT_BG = 0xC0000000;

    /** 拖动偏移：按下点相对 HUD 左上角的偏移 */
    private int dragOffX;
    private int dragOffY;
    private boolean dragging;

    /** 当前 HUD 左上角（屏幕坐标） */
    private int originX;
    private int originY;

    /** 这次进编辑界面有没有真的挪过位置（拖过 / V 切过方向） */
    private boolean moved;

    public HudEditScreen() {
        super(net.minecraft.network.chat.Component.translatable("gui.tacz_ammodata.hud_edit.title"));
    }

    @Override
    protected void init() {
        super.init();
        // 进入编辑态：让 overlay 让位，这里自己画
        AmmoHudOverlay.editMode = true;

        AmmoCategory[] cats = AmmoHudOverlay.visibleCategories(minecraft != null ? minecraft.player : null);
        int count = cats.length > 0 ? cats.length : AmmoCategory.values().length;
        int[] o = AmmoHudOverlay.resolveOrigin(count, width, height);
        originX = o[0];
        originY = o[1];
    }

    @Override
    public void removed() {
        // 关屏时退出编辑态并落盘
        AmmoHudOverlay.editMode = false;
        // 2026-12-26 修：只有真挪过位置才写 hud.x / hud.y。
        //   以前进来按个 ESC 也写 —— 写的是 init() 按四角自动算出来的绝对坐标，
        //   hud.position / hud.padding 从此失效，换分辨率 HUD 也不跟着走了。
        //   滚轮调格子大小、V 切方向照样要落盘，所以下面照常保存。
        if (moved) {
            Config.hudX = originX;
            Config.hudY = originY;
        }
        // 和 ConfigScreen 一样的落盘路径：先写进 spec，再让 spec 保存
        Config.pushToSpec();
        Config.SPEC.save();
        super.removed();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // 1) 压暗背景
        graphics.fill(0, 0, width, height, DIM_BACKDROP);

        // 2) 画一块半透明的参考网格，方便对齐
        drawGuideGrid(graphics);

        AmmoCategory[] cats = AmmoHudOverlay.visibleCategories(minecraft != null ? minecraft.player : null);
        if (cats.length == 0) {
            cats = AmmoCategory.values();
        }
        AmmoCategory held = AmmoHudOverlay.heldCategory(minecraft != null ? minecraft.player : null);

        // 3) 画 HUD（带数量小字，便于确认哪格是哪类）
        AmmoHudOverlay.drawPanel(graphics, font, cats, held, originX, originY, true);

        // 4) 外框：黄虚线感，用纯色框示意
        int w = AmmoHudOverlay.totalWidth(cats.length);
        int h = AmmoHudOverlay.totalHeight(cats.length);
        graphics.fill(originX - 2, originY - 2, originX + w + 2, originY - 1, OUTLINE);
        graphics.fill(originX - 2, originY + h + 1, originX + w + 2, originY + h + 2, OUTLINE);
        graphics.fill(originX - 2, originY - 2, originX - 1, originY + h + 2, OUTLINE);
        graphics.fill(originX + w + 1, originY - 2, originX + w + 2, originY + h + 2, OUTLINE);

        // 5) 顶部提示条
        drawHint(graphics, w);

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void drawGuideGrid(GuiGraphics graphics) {
        int step = 16;
        int line = 0x18FFFFFF;
        for (int x = 0; x < width; x += step) {
            graphics.fill(x, 0, x + 1, height, line);
        }
        for (int y = 0; y < height; y += step) {
            graphics.fill(0, y, width, y + 1, line);
        }
        // 屏幕正中十字，做对齐参考
        int cx = width / 2;
        int cy = height / 2;
        graphics.fill(cx, 0, cx + 1, height, 0x30FF0000);
        graphics.fill(0, cy, width, cy + 1, 0x30FF0000);
    }

    private void drawHint(GuiGraphics graphics, int hudWidth) {
        String[] lines = {
                net.minecraft.network.chat.Component.translatable("gui.tacz_ammodata.hud_edit.hint_drag").getString(),
                net.minecraft.network.chat.Component.translatable("gui.tacz_ammodata.hud_edit.hint_scroll").getString(),
                net.minecraft.network.chat.Component.translatable("gui.tacz_ammodata.hud_edit.hint_vkey").getString(),
                net.minecraft.network.chat.Component.translatable("gui.tacz_ammodata.hud_edit.hint_save").getString(),
                net.minecraft.network.chat.Component.translatable("gui.tacz_ammodata.hud_edit.hint_pos", originX, originY, Config.hudCellSize, Config.hudVertical ? net.minecraft.network.chat.Component.translatable("gui.tacz_ammodata.hud_edit.vertical") : net.minecraft.network.chat.Component.translatable("gui.tacz_ammodata.hud_edit.horizontal")).getString()
        };
        int padX = 8;
        int lineH = font.lineHeight + 2;
        int boxW = 0;
        for (String l : lines) {
            boxW = Math.max(boxW, font.width(l));
        }
        boxW += padX * 2;
        int boxH = lines.length * lineH + padX;

        int bx = (width - boxW) / 2;
        int by = 12;
        graphics.fill(bx, by, bx + boxW, by + boxH, HINT_BG);
        graphics.fill(bx, by, bx + boxW, by + 1, OUTLINE);

        for (int i = 0; i < lines.length; i++) {
            String l = lines[i];
            int lx = bx + (boxW - font.width(l)) / 2;
            int ly = by + padX / 2 + i * lineH;
            graphics.drawString(font, l, lx, ly, i == lines.length - 1 ? 0xFFFFF200 : 0xFFFFFFFF, false);
        }
    }

    // ==================== 缩放 / 横竖切换 ====================

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        int step = 2;
        if (delta > 0) {
            Config.hudCellSize = Math.min(96, Config.hudCellSize + step);
        } else if (delta < 0) {
            Config.hudCellSize = Math.max(8, Config.hudCellSize - step);
        }
        // 缩放后可能跑出屏幕，重新夹一下
        clampOrigin();
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // V 键切横竖（KEY_V = 86）
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_V) {
            Config.hudVertical = !Config.hudVertical;
            moved = true;
            Config.hudX = originX;
            Config.hudY = originY;
            clampOrigin();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /** 把当前坐标夹进屏幕范围内（缩放/切方向后调用） */
    private void clampOrigin() {
        AmmoCategory[] cats = AmmoHudOverlay.visibleCategories(minecraft != null ? minecraft.player : null);
        int count = cats.length > 0 ? cats.length : AmmoCategory.values().length;
        int w = AmmoHudOverlay.totalWidth(count);
        int h = AmmoHudOverlay.totalHeight(count);
        originX = Math.max(0, Math.min(originX, Math.max(0, width - w)));
        originY = Math.max(0, Math.min(originY, Math.max(0, height - h)));
    }

    // ==================== 拖动交互 ====================

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        AmmoCategory[] cats = AmmoHudOverlay.visibleCategories(minecraft != null ? minecraft.player : null);
        int count = cats.length > 0 ? cats.length : AmmoCategory.values().length;
        int w = AmmoHudOverlay.totalWidth(count);
        int h = AmmoHudOverlay.totalHeight(count);

        // 点中 HUD 矩形范围内就开始拖
        if (mouseX >= originX && mouseX <= originX + w && mouseY >= originY && mouseY <= originY + h) {
            dragging = true;
            dragOffX = (int) mouseX - originX;
            dragOffY = (int) mouseY - originY;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dragging) {
            AmmoCategory[] cats = AmmoHudOverlay.visibleCategories(minecraft != null ? minecraft.player : null);
            int count = cats.length > 0 ? cats.length : AmmoCategory.values().length;
            int w = AmmoHudOverlay.totalWidth(count);
            int h = AmmoHudOverlay.totalHeight(count);

            int nx = (int) mouseX - dragOffX;
            int ny = (int) mouseY - dragOffY;
            // 夹在屏幕内（留 2px 边框余量）
            originX = Math.max(0, Math.min(nx, Math.max(0, width - w)));
            originY = Math.max(0, Math.min(ny, Math.max(0, height - h)));
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (dragging) {
            dragging = false;
            moved = true;
            // 松手先写静态字段，关屏时统一落盘
            Config.hudX = originX;
            Config.hudY = originY;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
