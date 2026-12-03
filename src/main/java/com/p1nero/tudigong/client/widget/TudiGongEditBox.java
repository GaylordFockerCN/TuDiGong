package com.p1nero.tudigong.client.widget;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

public class TudiGongEditBox extends EditBox {
    private final int outerX;
    private final int outerY;
    private final int outerWidth;
    private final int outerHeight;

    public TudiGongEditBox(Font font, int x, int y, int width, int height, Component hint) {
        super(font, x + 8, y + (height - font.lineHeight) / 2 + 1, width - 16, height - 6, hint);
        this.outerX = x;
        this.outerY = y;
        this.outerWidth = width;
        this.outerHeight = height;
        this.setBordered(false);
        this.setTextShadow(false);
        this.setHint(hint);
        this.setTextColor(TudiGongUiTheme.inkPrimary());
        this.setTextColorUneditable(TudiGongUiTheme.inkMuted());
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return mouseX >= this.outerX && mouseX < this.outerX + this.outerWidth
                && mouseY >= this.outerY && mouseY < this.outerY + this.outerHeight;
    }

    @Override
    public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int left = this.outerX;
        int top = this.outerY;
        int right = this.outerX + this.outerWidth;
        int bottom = this.outerY + this.outerHeight;
        boolean focused = this.isFocused();
        boolean dark = TudiGongUiTheme.isDark();

        this.setTextColor(TudiGongUiTheme.inkPrimary());
        this.setTextColorUneditable(TudiGongUiTheme.inkMuted());

        g.fillGradient(left, top, right, bottom, TudiGongUiTheme.inputBgTop(), TudiGongUiTheme.inputBgBot());
        g.fill(left + 1, top + 1, right - 1, top + 2, dark ? 0x40000000 : 0x1A6B5228);

        int border = focused ? TudiGongUiTheme.goldBright() : TudiGongUiTheme.goldDim();
        TudiGongUiTheme.drawBorder(g, left, top, right, bottom, border);
        if (focused) {
            TudiGongUiTheme.drawBorder(g, left + 1, top + 1, right - 1, bottom - 1,
                    TudiGongUiTheme.withAlpha(TudiGongUiTheme.gold(), 0.28F));
        }

        super.renderWidget(g, mouseX, mouseY, partialTick);
    }
}
