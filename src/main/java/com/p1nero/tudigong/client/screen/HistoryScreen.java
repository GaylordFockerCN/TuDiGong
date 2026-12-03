package com.p1nero.tudigong.client.screen;

import com.p1nero.tudigong.client.util.SearchHistoryManager;
import com.p1nero.tudigong.client.widget.HistoryList;
import com.p1nero.tudigong.client.widget.TudiGongButton;
import com.p1nero.tudigong.client.widget.TudiGongEditBox;
import com.p1nero.tudigong.client.widget.TudiGongUiTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class HistoryScreen extends Screen {
    private HistoryList historyList;
    private final Screen parentScreen;
    private EditBox searchBox;
    private int panelLeft;
    private int panelTop;
    private int panelRight;
    private int panelBottom;

    public HistoryScreen(Screen parentScreen) {
        super(Component.translatable("gui.tudigong.history.title"));
        this.parentScreen = parentScreen;
    }

    @Override
    protected void init() {
        super.init();
        String previousQuery = this.searchBox == null ? "" : this.searchBox.getValue();
        int panelWidth = Math.min(480, this.width - 36);
        this.panelLeft = (this.width - panelWidth) / 2;
        this.panelRight = this.panelLeft + panelWidth;
        this.panelTop = 14;
        this.panelBottom = this.height - 14;

        int contentLeft = this.panelLeft + 16;
        int contentWidth = panelWidth - 32;
        int fieldTop = this.panelTop + 34;
        int listTop = fieldTop + 27;
        int listBottom = this.panelBottom - 34;

        this.searchBox = new TudiGongEditBox(this.font, contentLeft, fieldTop, contentWidth, 22,
                Component.translatable("gui.tudigong.history.search_placeholder"));
        this.searchBox.setValue(previousQuery);
        this.addRenderableWidget(this.searchBox);

        this.historyList = new HistoryList(this.minecraft, contentWidth, this.height, listTop, listBottom);
        this.historyList.setX(contentLeft);
        this.addRenderableWidget(this.historyList);
        this.searchBox.setResponder(this.historyList::filter);
        this.historyList.filter(previousQuery);

        int buttonWidth = 88;
        this.addRenderableWidget(TudiGongButton.secondary(contentLeft, this.panelBottom - 27, buttonWidth, 18,
                Component.translatable("gui.tudigong.history.clear"), button -> {
                    SearchHistoryManager.clearHistory();
                    this.searchBox.setValue("");
                    this.historyList.filter("");
                }));
        this.addRenderableWidget(TudiGongButton.primary(this.panelRight - 16 - buttonWidth, this.panelBottom - 27,
                buttonWidth, 18, Component.translatable("gui.done"), button -> this.onClose()));
        this.setInitialFocus(this.searchBox);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int x, int y, float tick) {
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        float progress = 1.0F;
        TudiGongUiTheme.drawBackdropDim(graphics, this.width, this.height, progress);
        TudiGongUiTheme.drawScrollPanel(graphics, this.panelLeft, this.panelTop, this.panelRight, this.panelBottom, progress);
        TudiGongUiTheme.drawTitle(graphics, this.font, this.panelLeft + 16, this.panelTop + 11, this.title, progress);
        Component countText = Component.translatable("gui.tudigong.search.result_count", this.historyList.getResultCount());
        graphics.drawString(this.font, countText, this.panelRight - 16 - this.font.width(countText),
                this.panelTop + 12, TudiGongUiTheme.inkMuted(), false);
        TudiGongUiTheme.drawDivider(graphics, this.panelLeft + 16, this.panelRight - 16, this.panelTop + 27, progress);

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(this.parentScreen);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
    }
}
