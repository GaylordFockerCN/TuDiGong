package com.p1nero.tudigong.client.widget;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.p1nero.tudigong.ClientPreferences;
import com.p1nero.tudigong.TuDiGongMod;
import com.p1nero.tudigong.client.render.TDGShaders;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

public final class TudiGongUiTheme {
    public static final ResourceLocation INK_LANDSCAPE =
            ResourceLocation.fromNamespaceAndPath(TuDiGongMod.MOD_ID, "textures/gui/ink_landscape.png");
    public static final ResourceLocation UI_ORNAMENTS =
            ResourceLocation.fromNamespaceAndPath(TuDiGongMod.MOD_ID, "textures/gui/ui_ornaments.png");

    private TudiGongUiTheme() {
    }

    public static boolean isDark() {
        return ClientPreferences.DARK_THEME.get();
    }

    public static int inkPrimary() {
        return isDark() ? 0xFFF3EAD8 : 0xFF261E18;
    }

    public static int inkSecondary() {
        return isDark() ? 0xFFBFAEA0 : 0xFF5B4D3F;
    }

    public static int inkMuted() {
        return isDark() ? 0xFF84776B : 0xFF847461;
    }

    public static int goldBright() {
        return isDark() ? 0xFFF7DFA1 : 0xFF9E6E24;
    }

    public static int gold() {
        return isDark() ? 0xFFD5AF63 : 0xFF9A7132;
    }

    public static int goldDim() {
        return isDark() ? 0x58D5AF63 : 0x6B8A662E;
    }

    public static int goldHairline() {
        return isDark() ? 0x38D5AF63 : 0x4776582A;
    }

    public static int cinnabar() {
        return isDark() ? 0xFFB8352B : 0xFFA82C24;
    }

    public static int cinnabarBright() {
        return isDark() ? 0xFFD6473B : 0xFFC43B31;
    }

    public static int cinnabarDark() {
        return isDark() ? 0xFF6D1D18 : 0xFF741C16;
    }

    public static int jade() {
        return isDark() ? 0xFF6DB39B : 0xFF2F7563;
    }

    public static int panelBgTop() {
        return isDark() ? 0xE6110F0E : 0xF5F1E8D4;
    }

    public static int panelBgBot() {
        return isDark() ? 0xF20B0A0A : 0xFAE6DAC1;
    }

    public static int inputBgTop() {
        return isDark() ? 0xC8090808 : 0xE2FAF5E9;
    }

    public static int inputBgBot() {
        return isDark() ? 0xDC12100E : 0xECF4ECDA;
    }

    public static int listBgTop() {
        return isDark() ? 0x800B0908 : 0x66D6C7AA;
    }

    public static int listBgBot() {
        return isDark() ? 0x990F0D0B : 0x80CEBD9D;
    }

    public static int cardBgEven() {
        return isDark() ? 0xB8181412 : 0x9EE0D3B8;
    }

    public static int cardBgOdd() {
        return isDark() ? 0xA613100E : 0x8CD8C9AC;
    }

    public static int cardHoverTop() {
        return isDark() ? 0xE02A1F18 : 0xD9D6C5A3;
    }

    public static int cardHoverBot() {
        return isDark() ? 0xE61E1611 : 0xDFCCB892;
    }

    public static int cardSelectedTop() {
        return isDark() ? 0xDC6B211C : 0xDC9C2C24;
    }

    public static int cardSelectedBot() {
        return isDark() ? 0xDC471512 : 0xDC741C16;
    }

    public static void drawBackdropDim(GuiGraphics g, int width, int height, float progress) {
        float eased = easeOut(progress);
        int topAlpha = (int) ((isDark() ? 132 : 110) * eased);
        int bottomAlpha = (int) ((isDark() ? 176 : 148) * eased);
        g.fillGradient(0, 0, width, height, (topAlpha << 24) | 0x0A0908, (bottomAlpha << 24) | 0x070605);
    }

    /**
     * Full-width ink-wash atmospheric lower veil for the dialogue screen (no clunky framed box).
     */
    public static void drawDialogueVeil(GuiGraphics g, int width, int height, int bandTop, float progress) {
        float eased = easeOut(progress);
        int h = height - bandTop;
        if (h <= 4) {
            return;
        }
        int y1 = bandTop + Math.round(h * 0.24F);
        int y2 = bandTop + Math.round(h * 0.68F);
        if (isDark()) {
            g.fillGradient(0, bandTop, width, y1, 0x000C0B0B, withAlpha(0x9E0C0B0B, eased));
            g.fillGradient(0, y1, width, y2, withAlpha(0x9E0C0B0B, eased), withAlpha(0xE60A0909, eased));
            g.fillGradient(0, y2, width, height, withAlpha(0xE60A0909, eased), withAlpha(0xF5080707, eased));
        } else {
            g.fillGradient(0, bandTop, width, y1, 0x00EEE4CE, withAlpha(0xC7EEE4CE, eased));
            g.fillGradient(0, y1, width, y2, withAlpha(0xC7EEE4CE, eased), withAlpha(0xF2E8DCC2, eased));
            g.fillGradient(0, y2, width, height, withAlpha(0xF2E8DCC2, eased), withAlpha(0xFAE0D2B6, eased));
        }
        TDGShaders.drawUiAura(g, 0, bandTop, width, height, TDGShaders.UiAuraMode.VEIL_MIST, isDark(), 0.85F * eased);
    }

    /**
     * Delicate gilded hairline rule with diamond start finial beneath the dialogue speaker name.
     */
    public static void drawDialogueRule(GuiGraphics g, int left, int right, int y, float progress) {
        float eased = easeOut(progress);
        int span = Math.round((right - left) * eased);
        if (span <= 8) {
            return;
        }
        int mid = left + Math.round(span * 0.55F);
        int end = left + span;
        int cStart = withAlpha(gold(), eased);
        int cMid = withAlpha(goldDim(), eased);
        int cEnd = gold() & 0x00FFFFFF;
        fillHorizontalGradient(g, left + 4, y, mid, y + 1, cStart, cMid);
        fillHorizontalGradient(g, mid, y, end, y + 1, cMid, cEnd);
        drawTintedAtlas(g, left - 2, y - 3, 7, 7, 128.0F, 64.0F, 64, 64, withAlpha(goldBright(), eased));
    }

    /**
     * Clean ancient Chinese ledger/scroll panel: obsidian-ink or xuan-paper body, tinted Song mountain watermark,
     * thin inner hairline frame, slender gilded edge bars, and 4 anti-aliased Huiwen corner frets.
     */
    public static void drawScrollPanel(GuiGraphics g, int left, int top, int right, int bottom, float progress) {
        float eased = easeOut(progress);
        int w = right - left;
        int h = bottom - top;
        if (w <= 0 || h <= 0) {
            return;
        }

        // Soft layered elevation shadow
        g.fill(left - 4, top + 4, right + 4, bottom + 6, withAlpha(0x55000000, eased));
        g.fill(left - 2, top + 2, right + 2, bottom + 4, withAlpha(0x70000000, eased));

        // Obsidian-ink or Xuan-paper vertical gradient body
        g.fillGradient(left, top, right, bottom, withAlpha(panelBgTop(), eased), withAlpha(panelBgBot(), eased));

        // Subtle Song-dynasty misty mountain wash watermark anchored along lower 62% of panel
        int washH = Math.max(24, Math.round(h * 0.62F));
        int washTop = bottom - washH;
        int mTint = isDark() ? 0x16D5AF63 : 0x222F7563;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        setShaderColorArgb(withAlpha(mTint, eased));
        g.blit(INK_LANDSCAPE, left + 1, washTop, w - 2, washH - 1, 0.0F, 0.0F, 512, 320, 512, 320);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        // Subtle drifting ink-mist shader aura
        TDGShaders.drawUiAura(g, left + 2, top + 2, right - 2, bottom - 2,
                TDGShaders.UiAuraMode.PANEL_MIST, isDark(), 0.46F * eased);

        // Outer border + delicate inner inset frame
        drawBorder(g, left, top, right, bottom, withAlpha(goldDim(), eased));
        drawBorder(g, left + 4, top + 4, right - 4, bottom - 4, withAlpha(goldHairline(), eased));
        g.fill(left + 1, top + 1, right - 1, top + 2, withAlpha(isDark() ? 0x16FFF0C8 : 0x30FFFFFF, eased));

        // Slender gilded vertical edge bars (refined scroll finials without clunky wooden rollers)
        drawEdgeBar(g, left, top + 10, bottom - 10, eased);
        drawEdgeBar(g, right - 2, top + 10, bottom - 10, eased);

        // Huiwen corner cloud-frets (回纹角饰)
        drawCorners(g, left + 3, top + 3, right - 3, bottom - 3, 14, eased);
    }

    private static void drawEdgeBar(GuiGraphics g, int x, int top, int bottom, float alpha) {
        int h = bottom - top;
        if (h < 16) {
            return;
        }
        int y1 = top + Math.round(h * 0.20F);
        int y2 = top + Math.round(h * 0.50F);
        int y3 = top + Math.round(h * 0.80F);
        int trans = gold() & 0x00FFFFFF;
        int full = withAlpha(gold(), alpha * 0.72F);
        int mid = withAlpha(goldDim(), alpha * 0.78F);
        g.fillGradient(x, top, x + 2, y1, trans, full);
        g.fillGradient(x, y1, x + 2, y2, full, mid);
        g.fillGradient(x, y2, x + 2, y3, mid, full);
        g.fillGradient(x, y3, x + 2, bottom, full, trans);
    }

    /**
     * Clean left-aligned panel title (no red square seal, no subtitle).
     */
    public static void drawTitle(GuiGraphics g, Font font, int x, int y, Component title, float progress) {
        float eased = easeOut(progress);
        g.drawString(font, title, x, y, withAlpha(inkPrimary(), eased), isDark());
    }

    public static void drawDivider(GuiGraphics g, int left, int right, int y, float progress) {
        float eased = easeOut(progress);
        int center = (left + right) / 2;
        int halfSpan = (int) ((right - left) * 0.5F * eased);
        if (halfSpan <= 8) {
            return;
        }
        int trans = gold() & 0x00FFFFFF;
        int dim = withAlpha(goldDim(), eased);
        int solid = withAlpha(gold(), eased);
        int lStart = center - halfSpan;
        int lMid = center - Math.round(halfSpan * 0.55F);
        int lEnd = center - 7;
        if (lEnd > lStart) {
            fillHorizontalGradient(g, lStart, y, lMid, y + 1, trans, dim);
            fillHorizontalGradient(g, lMid, y, lEnd, y + 1, dim, solid);
        }
        int rStart = center + 7;
        int rMid = center + Math.round(halfSpan * 0.55F);
        int rEnd = center + halfSpan;
        if (rEnd > rStart) {
            fillHorizontalGradient(g, rStart, y, rMid, y + 1, solid, dim);
            fillHorizontalGradient(g, rMid, y, rEnd, y + 1, dim, trans);
        }
        // Center Ruyi diamond knot: gold outline + cinnabar core
        drawTintedAtlas(g, center - 5, y - 5, 11, 11, 192.0F, 64.0F, 64, 64, withAlpha(gold(), eased));
        g.fill(center - 1, y - 1, center + 2, y + 2, withAlpha(cinnabar(), eased));
    }

    public static void drawCorners(GuiGraphics g, int left, int top, int right, int bottom, int size, float alpha) {
        int tint = withAlpha(gold(), alpha * 0.85F);
        drawTintedAtlas(g, left, top, size, size, 0.0F, 0.0F, 64, 64, tint);
        drawTintedAtlas(g, right - size, top, size, size, 64.0F, 0.0F, 64, 64, tint);
        drawTintedAtlas(g, left, bottom - size, size, size, 0.0F, 64.0F, 64, 64, tint);
        drawTintedAtlas(g, right - size, bottom - size, size, size, 64.0F, 64.0F, 64, 64, tint);
    }

    public static void drawTintedAtlas(GuiGraphics g, int x, int y, int w, int h,
                                       float u, float v, int uw, int vh, int argb) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        setShaderColorArgb(argb);
        g.blit(UI_ORNAMENTS, x, y, w, h, u, v, uw, vh, 256, 256);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    public static void setShaderColorArgb(int argb) {
        float a = ((argb >>> 24) & 0xFF) / 255.0F;
        float r = ((argb >>> 16) & 0xFF) / 255.0F;
        float gr = ((argb >>> 8) & 0xFF) / 255.0F;
        float b = (argb & 0xFF) / 255.0F;
        RenderSystem.setShaderColor(r, gr, b, a);
    }

    public static void fillHorizontalGradient(GuiGraphics g, int x1, int y1, int x2, int y2,
                                              int leftColor, int rightColor) {
        if (x2 <= x1 || y2 <= y1) {
            return;
        }
        Matrix4f pose = g.pose().last().pose();
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
        vc.addVertex(pose, x1, y1, 0.0F).setColor(leftColor);
        vc.addVertex(pose, x1, y2, 0.0F).setColor(leftColor);
        vc.addVertex(pose, x2, y2, 0.0F).setColor(rightColor);
        vc.addVertex(pose, x2, y1, 0.0F).setColor(rightColor);
        g.flush();
    }

    public static void drawBorder(GuiGraphics graphics, int left, int top, int right, int bottom, int color) {
        graphics.fill(left, top, right, top + 1, color);
        graphics.fill(left, bottom - 1, right, bottom, color);
        graphics.fill(left, top, left + 1, bottom, color);
        graphics.fill(right - 1, top, right, bottom, color);
    }

    public static int withAlpha(int color, float factor) {
        int alpha = (int) (((color >>> 24) & 0xFF) * Mth.clamp(factor, 0.0F, 1.0F));
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    public static float easeOut(float value) {
        float inverse = 1.0F - Mth.clamp(value, 0.0F, 1.0F);
        return 1.0F - inverse * inverse * inverse;
    }
}
