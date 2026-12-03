package com.p1nero.tudigong.client.widget;

import com.mojang.math.Axis;
import com.p1nero.tudigong.client.render.TDGShaders;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

public class TudiGongButton extends Button {

    public enum Style {
        PRIMARY,
        SECONDARY,
        PREVIEW,
        CHOICE,
        ICON,
        GEAR,
        TOGGLE,
        TAB
    }

    private final Style style;
    @Nullable
    private final BooleanSupplier toggleState;
    @Nullable
    private final Supplier<Component> rightLabelSupplier;
    private boolean tabSelected;
    private float hoverAnim;
    private float toggleAnim;
    private long lastRenderMs;

    public TudiGongButton(int x, int y, int width, int height, Component message, OnPress onPress) {
        this(x, y, width, height, message, onPress, Style.PRIMARY);
    }

    public TudiGongButton(int x, int y, int width, int height, Component message, OnPress onPress, Style style) {
        this(x, y, width, height, message, onPress, style, null, null);
    }

    private TudiGongButton(int x, int y, int width, int height, Component message, OnPress onPress,
                           Style style,
                           @Nullable BooleanSupplier toggleState,
                           @Nullable Supplier<Component> rightLabelSupplier) {
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        this.style = style;
        this.toggleState = toggleState;
        this.rightLabelSupplier = rightLabelSupplier;
        if (toggleState != null) {
            this.toggleAnim = toggleState.getAsBoolean() ? 1.0F : 0.0F;
        }
    }

    public static TudiGongButton primary(int x, int y, int width, int height, Component message, OnPress onPress) {
        return new TudiGongButton(x, y, width, height, message, onPress, Style.PRIMARY);
    }

    public static TudiGongButton secondary(int x, int y, int width, int height, Component message, OnPress onPress) {
        return new TudiGongButton(x, y, width, height, message, onPress, Style.SECONDARY);
    }

    public static TudiGongButton preview(int x, int y, int width, int height, Component message, OnPress onPress) {
        return new TudiGongButton(x, y, width, height, message, onPress, Style.PREVIEW);
    }

    public static TudiGongButton choice(int x, int y, int width, int height, Component message, OnPress onPress) {
        return new TudiGongButton(x, y, width, height, message, onPress, Style.CHOICE);
    }

    public static TudiGongButton icon(int x, int y, int size, Component symbol, OnPress onPress) {
        return new TudiGongButton(x, y, size, size, symbol, onPress, Style.ICON);
    }

    public static TudiGongButton gear(int x, int y, int size, Component narration, OnPress onPress) {
        return new TudiGongButton(x, y, size, size, narration, onPress, Style.GEAR);
    }

    public static TudiGongButton toggle(int x, int y, int width, int height, Component label,
                                        BooleanSupplier state, @Nullable Supplier<Component> rightLabel, OnPress onPress) {
        return new TudiGongButton(x, y, width, height, label, onPress, Style.TOGGLE, state, rightLabel);
    }

    public static TudiGongButton tab(int x, int y, int width, int height, Component label, boolean selected, OnPress onPress) {
        TudiGongButton button = new TudiGongButton(x, y, width, height, label, onPress, Style.TAB);
        button.tabSelected = selected;
        return button;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        long now = Util.getMillis();
        float dt = lastRenderMs == 0L ? 0.016F : Math.min(0.1F, (now - lastRenderMs) / 1000.0F);
        lastRenderMs = now;

        boolean highlighted = this.active && this.isHoveredOrFocused();
        float target = highlighted ? 1.0F : 0.0F;
        hoverAnim += (target - hoverAnim) * Math.min(1.0F, dt * 14.0F);
        if (toggleState != null) {
            float tTarget = toggleState.getAsBoolean() ? 1.0F : 0.0F;
            toggleAnim += (tTarget - toggleAnim) * Math.min(1.0F, dt * 16.0F);
        }

        switch (style) {
            case CHOICE -> renderChoiceRibbon(g, highlighted);
            case GEAR -> renderGearButton(g, highlighted);
            case TOGGLE -> renderToggleRow(g, highlighted);
            case TAB -> renderTabButton(g, highlighted);
            case ICON -> renderIconButton(g, highlighted);
            default -> renderStandardButton(g, highlighted);
        }
    }

    private void renderChoiceRibbon(GuiGraphics g, boolean highlighted) {
        Font font = Minecraft.getInstance().font;
        boolean dark = TudiGongUiTheme.isDark();
        int slide = Math.round(hoverAnim * 8.0F);
        int x1 = this.getX() - slide;
        int y1 = this.getY();
        int x2 = this.getX() + this.getWidth() - slide;
        int y2 = this.getY() + this.getHeight();
        int midX = x1 + Math.round((x2 - x1) * 0.18F);
        float a = this.alpha;

        // Left-fading ink-ribbon fill matching v2 prototype (--choice-bg / --choice-bg-hover)
        int bgMid;
        int bgRight;
        if (highlighted) {
            bgMid = dark ? 0xD65C1C16 : 0xE69C2820;
            bgRight = dark ? 0xF280261C : 0xF7B03026;
        } else {
            bgMid = dark ? 0xD6120F0D : 0xE0EFE6D2;
            bgRight = dark ? 0xF51A1512 : 0xF5F6EFDF;
        }
        TudiGongUiTheme.fillHorizontalGradient(g, x1, y1, midX, y2, bgMid & 0x00FFFFFF, TudiGongUiTheme.withAlpha(bgMid, a));
        TudiGongUiTheme.fillHorizontalGradient(g, midX, y1, x2, y2, TudiGongUiTheme.withAlpha(bgMid, a), TudiGongUiTheme.withAlpha(bgRight, a));

        // Traveling golden sheen sweep on hover
        if (hoverAnim > 0.03F) {
            TDGShaders.drawUiAura(g, midX - 4, y1 + 1, x2 - 2, y2 - 1,
                    TDGShaders.UiAuraMode.SHEEN, dark, hoverAnim * 0.78F * a);
        }

        // Top & bottom left-fading gilded hairlines
        int lineMid = x1 + Math.round((x2 - x1) * 0.42F);
        int lineMidCol = highlighted ? 0x8CF7DFA1 : TudiGongUiTheme.goldDim();
        int lineEndCol = highlighted ? 0xFFFFF0C2 : TudiGongUiTheme.gold();
        int lineZero = lineEndCol & 0x00FFFFFF;
        TudiGongUiTheme.fillHorizontalGradient(g, x1, y1, lineMid, y1 + 1, lineZero, TudiGongUiTheme.withAlpha(lineMidCol, a));
        TudiGongUiTheme.fillHorizontalGradient(g, lineMid, y1, x2, y1 + 1, TudiGongUiTheme.withAlpha(lineMidCol, a), TudiGongUiTheme.withAlpha(lineEndCol, a));
        TudiGongUiTheme.fillHorizontalGradient(g, x1, y2 - 1, lineMid, y2, lineZero, TudiGongUiTheme.withAlpha(lineMidCol, a));
        TudiGongUiTheme.fillHorizontalGradient(g, lineMid, y2 - 1, x2, y2, TudiGongUiTheme.withAlpha(lineMidCol, a), TudiGongUiTheme.withAlpha(lineEndCol, a));

        // Right gilded vertical spine (3px idle, 4px hovered)
        int spineW = highlighted ? 4 : 3;
        int spineX = x2 - spineW;
        int spineMidY = (y1 + y2) / 2;
        int spineEnd = TudiGongUiTheme.withAlpha(highlighted ? 0xFFF7DFA1 : TudiGongUiTheme.gold(), a * 0.45F);
        int spineCenter = TudiGongUiTheme.withAlpha(highlighted ? 0xFFFFF4CC : TudiGongUiTheme.goldBright(), a);
        g.fillGradient(spineX, y1 + 1, x2, spineMidY, spineEnd, spineCenter);
        g.fillGradient(spineX, spineMidY, x2, y2 - 1, spineCenter, spineEnd);

        int rightCursor = spineX - 10;

        int maxLabelW = Math.max(20, rightCursor - (x1 + 26));
        String label = font.plainSubstrByWidth(this.getMessage().getString(), maxLabelW);
        int labelW = font.width(label);
        int labelX = rightCursor - labelW;
        int textCol = highlighted
                ? 0xFFFFF9EB
                : (dark ? 0xFFF2E7D3 : 0xFF2A2018);
        g.drawString(font, label, labelX, y1 + (this.height - font.lineHeight) / 2 + 1,
                TudiGongUiTheme.withAlpha(textCol, a), highlighted || dark);

        // Choice diamond ornament directly to the left of the label
        int ornSize = highlighted ? 10 : 9;
        int ornX = labelX - ornSize - 6;
        int ornY = y1 + (this.height - ornSize) / 2;
        if (highlighted) {
            TudiGongUiTheme.drawTintedAtlas(g, ornX, ornY, ornSize, ornSize,
                    128.0F, 64.0F, 64, 64, TudiGongUiTheme.withAlpha(0xFFFFF4CE, a));
        } else {
            TudiGongUiTheme.drawTintedAtlas(g, ornX, ornY, ornSize, ornSize,
                    192.0F, 0.0F, 64, 64, TudiGongUiTheme.withAlpha(TudiGongUiTheme.gold(), a));
        }
    }

    private void renderGearButton(GuiGraphics g, boolean highlighted) {
        int x1 = this.getX();
        int y1 = this.getY();
        int x2 = x1 + this.getWidth();
        int y2 = y1 + this.getHeight();
        float a = this.alpha;
        boolean dark = TudiGongUiTheme.isDark();

        int bg = highlighted
                ? TudiGongUiTheme.withAlpha(TudiGongUiTheme.cinnabar(), 0.88F * a)
                : TudiGongUiTheme.withAlpha(dark ? 0x18D5AF63 : 0x188A662E, a);
        g.fill(x1, y1, x2, y2, bg);

        int border = highlighted ? TudiGongUiTheme.goldBright() : TudiGongUiTheme.goldDim();
        TudiGongUiTheme.drawBorder(g, x1, y1, x2, y2, TudiGongUiTheme.withAlpha(border, a));

        int iconColor = highlighted ? 0xFFFFF6E0 : TudiGongUiTheme.gold();
        int iconSize = Math.max(10, Math.min(this.width, this.height) - 6);
        float cx = x1 + this.width * 0.5F;
        float cy = y1 + this.height * 0.5F;
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0.0F);
        g.pose().mulPose(Axis.ZP.rotationDegrees(hoverAnim * 45.0F));
        TudiGongUiTheme.drawTintedAtlas(g, -iconSize / 2, -iconSize / 2, iconSize, iconSize,
                128.0F, 0.0F, 64, 64, TudiGongUiTheme.withAlpha(iconColor, a));
        g.pose().popPose();
    }

    private void renderToggleRow(GuiGraphics g, boolean highlighted) {
        Font font = Minecraft.getInstance().font;
        int x1 = this.getX();
        int y1 = this.getY();
        int x2 = x1 + this.getWidth();
        int y2 = y1 + this.getHeight();
        float a = this.alpha;
        boolean dark = TudiGongUiTheme.isDark();
        boolean on = toggleState != null && toggleState.getAsBoolean();

        int bgTop = highlighted ? TudiGongUiTheme.cardHoverTop() : TudiGongUiTheme.cardBgEven();
        int bgBot = highlighted ? TudiGongUiTheme.cardHoverBot() : TudiGongUiTheme.cardBgOdd();
        g.fillGradient(x1, y1, x2, y2, TudiGongUiTheme.withAlpha(bgTop, a), TudiGongUiTheme.withAlpha(bgBot, a));
        TudiGongUiTheme.drawBorder(g, x1, y1, x2, y2,
                TudiGongUiTheme.withAlpha(highlighted ? TudiGongUiTheme.goldDim() : TudiGongUiTheme.goldHairline(), a));

        int textY = y1 + (this.height - font.lineHeight) / 2 + 1;
        g.drawString(font, this.getMessage(), x1 + 10, textY,
                TudiGongUiTheme.withAlpha(TudiGongUiTheme.inkPrimary(), a), dark);

        if (rightLabelSupplier != null) {
            Component val = rightLabelSupplier.get();
            int vw = font.width(val);
            int bw = vw + 12;
            int bx = x2 - 8 - bw;
            int by = y1 + (this.height - 13) / 2;
            int pillBg = dark ? 0x40D5AF63 : 0x268A662E;
            g.fill(bx, by, bx + bw, by + 13, TudiGongUiTheme.withAlpha(pillBg, a));
            TudiGongUiTheme.drawBorder(g, bx, by, bx + bw, by + 13,
                    TudiGongUiTheme.withAlpha(TudiGongUiTheme.goldDim(), a));
            g.drawString(font, val, bx + 6, by + 3,
                    TudiGongUiTheme.withAlpha(TudiGongUiTheme.goldBright(), a), false);
            return;
        }

        // Jade capsule toggle switch on right
        int pillW = 24;
        int pillH = 12;
        int px = x2 - 10 - pillW;
        int py = y1 + (this.height - pillH) / 2;
        int fillCol = on
                ? TudiGongUiTheme.withAlpha(TudiGongUiTheme.jade(), 0.34F * a)
                : TudiGongUiTheme.withAlpha(dark ? 0x48FFFFFF : 0x26261E18, a);
        int outlineCol = on
                ? TudiGongUiTheme.withAlpha(TudiGongUiTheme.jade(), a)
                : TudiGongUiTheme.withAlpha(TudiGongUiTheme.goldDim(), a);
        TudiGongUiTheme.drawTintedAtlas(g, px, py, pillW, pillH, 0.0F, 128.0F, 64, 32, fillCol);
        TudiGongUiTheme.drawTintedAtlas(g, px, py, pillW, pillH, 0.0F, 160.0F, 64, 32, outlineCol);

        int knobSize = 8;
        int knobX = px + 2 + Math.round(toggleAnim * (pillW - knobSize - 4));
        int knobY = py + (pillH - knobSize) / 2;
        int knobCol = on ? 0xFFFFF6E0 : TudiGongUiTheme.gold();
        TudiGongUiTheme.drawTintedAtlas(g, knobX, knobY, knobSize, knobSize,
                64.0F, 128.0F, 32, 32, TudiGongUiTheme.withAlpha(knobCol, a));
    }

    private void renderTabButton(GuiGraphics g, boolean highlighted) {
        int x1 = this.getX();
        int y1 = this.getY();
        int x2 = x1 + this.getWidth();
        int y2 = y1 + this.getHeight();
        float a = this.alpha;
        boolean dark = TudiGongUiTheme.isDark();

        if (tabSelected) {
            g.fillGradient(x1, y1, x2, y2,
                    TudiGongUiTheme.withAlpha(TudiGongUiTheme.cinnabarBright(), a),
                    TudiGongUiTheme.withAlpha(TudiGongUiTheme.cinnabarDark(), a));
        } else if (highlighted) {
            g.fill(x1, y1, x2, y2, TudiGongUiTheme.withAlpha(dark ? 0x26D5AF63 : 0x268A662E, a));
        }
        TudiGongUiTheme.drawBorder(g, x1, y1, x2, y2, TudiGongUiTheme.withAlpha(TudiGongUiTheme.goldDim(), a));
        int textCol = tabSelected
                ? 0xFFFFF6E4
                : (highlighted ? TudiGongUiTheme.inkPrimary() : TudiGongUiTheme.inkSecondary());
        Font font = Minecraft.getInstance().font;
        int tx = x1 + (this.width - font.width(this.getMessage())) / 2;
        int ty = y1 + (this.height - font.lineHeight) / 2 + 1;
        g.drawString(font, this.getMessage(), tx, ty, TudiGongUiTheme.withAlpha(textCol, a), tabSelected || dark);
    }

    private void renderIconButton(GuiGraphics g, boolean highlighted) {
        int x1 = this.getX();
        int y1 = this.getY();
        int x2 = x1 + this.getWidth();
        int y2 = y1 + this.getHeight();
        float a = this.alpha;
        boolean dark = TudiGongUiTheme.isDark();

        int bg = !this.active
                ? (dark ? 0x661A1614 : 0x66D6C7AA)
                : (highlighted ? TudiGongUiTheme.withAlpha(TudiGongUiTheme.cinnabar(), 0.86F)
                : (dark ? 0x16D5AF63 : 0x1E8A662E));
        g.fill(x1, y1, x2, y2, TudiGongUiTheme.withAlpha(bg, a));

        int border = !this.active ? TudiGongUiTheme.goldHairline()
                : (highlighted ? TudiGongUiTheme.goldBright() : TudiGongUiTheme.goldDim());
        TudiGongUiTheme.drawBorder(g, x1, y1, x2, y2, TudiGongUiTheme.withAlpha(border, a));

        int textCol = TudiGongUiTheme.withAlpha(
                !this.active ? TudiGongUiTheme.inkMuted() : (highlighted ? 0xFFFFF6E0 : TudiGongUiTheme.gold()), a);
        Font font = Minecraft.getInstance().font;
        int tx = x1 + (this.width - font.width(this.getMessage())) / 2;
        int ty = y1 + (this.height - font.lineHeight) / 2 + 1;
        g.drawString(font, this.getMessage(), tx, ty, textCol, false);
    }

    private void renderStandardButton(GuiGraphics g, boolean highlighted) {
        int x1 = this.getX();
        int y1 = this.getY();
        int x2 = x1 + this.getWidth();
        int y2 = y1 + this.getHeight();
        float a = this.alpha;
        boolean dark = TudiGongUiTheme.isDark();

        if (style == Style.PRIMARY) {
            g.fill(x1 + 1, y1 + 2, x2 + 1, y2 + 2, TudiGongUiTheme.withAlpha(0x52000000, a));
        }

        int topCol;
        int botCol;
        boolean paperPreview = style == Style.PREVIEW && !dark;
        if (!this.active) {
            topCol = dark ? 0xA0241E1B : 0xA0CFC0A4;
            botCol = dark ? 0xA01B1614 : 0xA0C2B192;
        } else if (style == Style.PRIMARY) {
            topCol = highlighted ? TudiGongUiTheme.cinnabarBright() : TudiGongUiTheme.cinnabar();
            botCol = highlighted ? TudiGongUiTheme.cinnabar() : TudiGongUiTheme.cinnabarDark();
        } else if (paperPreview) {
            topCol = highlighted ? 0xFFFFF4D5 : 0xFFF4E8CF;
            botCol = highlighted ? 0xFFEBD4A4 : 0xFFE1CFAB;
        } else {
            topCol = highlighted ? (dark ? 0x38D5AF63 : 0x308A662E) : (dark ? 0x16D5AF63 : 0x188A662E);
            botCol = highlighted ? (dark ? 0x24D5AF63 : 0x248A662E) : (dark ? 0x10D5AF63 : 0x128A662E);
        }
        g.fillGradient(x1, y1, x2, y2, TudiGongUiTheme.withAlpha(topCol, a), TudiGongUiTheme.withAlpha(botCol, a));

        if (hoverAnim > 0.03F) {
            TDGShaders.drawUiAura(g, x1 + 1, y1 + 1, x2 - 1, y2 - 1,
                    TDGShaders.UiAuraMode.SHEEN, dark, hoverAnim * 0.60F * a);
        }

        int borderCol = !this.active ? TudiGongUiTheme.goldHairline()
                : (highlighted ? TudiGongUiTheme.goldBright()
                : (paperPreview ? 0xFF856139 : style == Style.PRIMARY ? TudiGongUiTheme.gold() : TudiGongUiTheme.goldDim()));
        TudiGongUiTheme.drawBorder(g, x1, y1, x2, y2, TudiGongUiTheme.withAlpha(borderCol, a));
        if (style == Style.PRIMARY && this.active) {
            g.fill(x1 + 1, y1 + 1, x2 - 1, y1 + 2, TudiGongUiTheme.withAlpha(0x45FFF2C6, a));
        }

        int textCol = TudiGongUiTheme.withAlpha(
                !this.active ? TudiGongUiTheme.inkMuted()
                        : (style == Style.PRIMARY ? 0xFFFFF5DF
                        : paperPreview ? 0xFF392719
                        : (highlighted ? TudiGongUiTheme.goldBright() : TudiGongUiTheme.inkSecondary())), a);
        Font font = Minecraft.getInstance().font;
        int tx = x1 + (this.width - font.width(this.getMessage())) / 2;
        int ty = y1 + (this.height - font.lineHeight) / 2 + 1;
        g.drawString(font, this.getMessage(), tx, ty, textCol, style == Style.PRIMARY || dark);
    }
}
