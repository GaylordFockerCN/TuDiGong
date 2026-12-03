package com.p1nero.tudigong.client.screen;

import com.p1nero.tudigong.ClientPreferences;
import com.p1nero.tudigong.client.widget.TudiGongButton;
import com.p1nero.tudigong.client.widget.TudiGongUiTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class PreferencesScreen extends Screen {
    private final Screen parent;
    private int nextY;
    private int panelLeft;
    private int panelTop;
    private int panelRight;
    private int panelBottom;

    public PreferencesScreen(Screen parent) {
        super(Component.translatable("gui.tudigong.settings"));
        this.parent = parent;
    }

    public static TudiGongButton icon(Screen parent, int x, int y) {
        TudiGongButton button = TudiGongButton.gear(x, y, 18, Component.translatable("gui.tudigong.settings"),
                b -> Minecraft.getInstance().setScreen(new PreferencesScreen(parent)));
        button.setTooltip(Tooltip.create(Component.translatable("gui.tudigong.settings")));
        return button;
    }

    @Override
    protected void init() {
        int panelWidth = Math.min(276, this.width - 36);
        int rowH = 20;
        int rowGap = 3;
        int rows = 7;
        int panelHeight = Math.min(this.height - 20, 38 + rows * (rowH + rowGap) + 34);
        this.panelLeft = (this.width - panelWidth) / 2;
        this.panelRight = this.panelLeft + panelWidth;
        this.panelTop = (this.height - panelHeight) / 2;
        this.panelBottom = this.panelTop + panelHeight;

        this.nextY = this.panelTop + 34;
        int btnW = panelWidth - 32;
        int btnX = this.panelLeft + 16;
        int step = Math.max(19, Math.min(rowH + rowGap, (this.panelBottom - 34 - this.nextY) / rows));
        int actualRowH = Math.min(rowH, step - 2);

        this.addRenderableWidget(TudiGongButton.toggle(btnX, this.nextY, btnW, actualRowH,
                Component.translatable("gui.tudigong.settings.theme"),
                ClientPreferences.DARK_THEME::get,
                () -> Component.translatable(ClientPreferences.DARK_THEME.get()
                        ? "gui.tudigong.settings.theme.ink"
                        : "gui.tudigong.settings.theme.xuan"),
                b -> {
                    ClientPreferences.DARK_THEME.set(!ClientPreferences.DARK_THEME.get());
                    ClientPreferences.SPEC.save();
                }));
        this.nextY += step;

        toggle(btnX, btnW, actualRowH, step, "journey", ClientPreferences.JOURNEY);
        toggle(btnX, btnW, actualRowH, step, "xaero", ClientPreferences.XAERO);
        toggle(btnX, btnW, actualRowH, step, "typewriter", ClientPreferences.TYPEWRITER);
        toggle(btnX, btnW, actualRowH, step, "rotate", ClientPreferences.ROTATE);
        toggle(btnX, btnW, actualRowH, step, "mist", ClientPreferences.MIST);
        toggle(btnX, btnW, actualRowH, step, "chime", ClientPreferences.CHIME);

        this.addRenderableWidget(TudiGongButton.primary(this.panelRight - 16 - 78, this.panelBottom - 28, 78, 19,
                CommonComponents.GUI_DONE, b -> onClose()));
    }

    private void toggle(int x, int width, int height, int step, String key, ModConfigSpec.BooleanValue value) {
        Component name = Component.translatable("gui.tudigong.settings." + key);
        this.addRenderableWidget(TudiGongButton.toggle(x, this.nextY, width, height,
                name, value::get, null, b -> {
                    value.set(!value.get());
                    ClientPreferences.SPEC.save();
                }));
        this.nextY += step;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        float progress = 1.0F;
        TudiGongUiTheme.drawBackdropDim(g, this.width, this.height, progress);
        TudiGongUiTheme.drawScrollPanel(g, this.panelLeft, this.panelTop, this.panelRight, this.panelBottom, progress);
        TudiGongUiTheme.drawTitle(g, this.font, this.panelLeft + 16, this.panelTop + 12, this.title, progress);
        TudiGongUiTheme.drawDivider(g, this.panelLeft + 16, this.panelRight - 16, this.panelTop + 26, progress);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public void renderBackground(GuiGraphics g, int x, int y, float tick) {
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(this.parent);
    }
}
