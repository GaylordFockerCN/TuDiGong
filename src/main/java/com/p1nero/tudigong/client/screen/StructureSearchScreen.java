package com.p1nero.tudigong.client.screen;

import com.p1nero.tudigong.client.widget.ResourceList;
import com.p1nero.tudigong.client.widget.TudiGongButton;
import com.p1nero.tudigong.client.widget.TudiGongEditBox;
import com.p1nero.tudigong.client.widget.TudiGongUiTheme;
import com.p1nero.tudigong.network.TDGPacketHandler;
import com.p1nero.tudigong.network.packet.server.HandleNpcInteractionPacket;
import com.p1nero.tudigong.network.packet.server.HandleSearchPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.lwjgl.glfw.GLFW;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@OnlyIn(Dist.CLIENT)
public class StructureSearchScreen extends Screen {
    public static final Map<ResourceLocation, String> STRUCTURE_NAME_MAP = new LinkedHashMap<>();
    public static final Map<String, Set<ResourceLocation>> STRUCTURE_TAGS = new LinkedHashMap<>();
    public static final Map<String, Set<ResourceLocation>> STRUCTURE_MOD_IDS = new LinkedHashMap<>();
    public static final Map<String, Set<ResourceLocation>> STRUCTURE_SETS = new LinkedHashMap<>();
    public static final Map<String, Set<ResourceLocation>> STRUCTURE_TYPES = new LinkedHashMap<>();
    public static final Map<ResourceLocation, ResourceLocation> STRUCTURE_TO_TYPE_MAP = new LinkedHashMap<>();
    public static final Map<ResourceLocation, List<ResourceLocation>> STRUCTURE_DIMENSIONS = new LinkedHashMap<>();
    private static long dataVersion;

    private final int tudigongId;
    private EditBox searchBox;
    private ResourceList resourceList;
    private boolean awaitingReply;
    private long observedDataVersion = -1;
    private int resultCount;
    private int panelLeft;
    private int panelTop;
    private int panelRight;
    private int panelBottom;
    private int layoutWidth;
    private int layoutHeight;

    public StructureSearchScreen(int tudigongId) {
        super(Component.translatable("gui.tudigong.search.structure_title"));
        this.tudigongId = tudigongId;
    }

    public static void markDataChanged() {
        dataVersion++;
    }

    @Override
    protected void init() {
        super.init();
        this.layoutWidth = this.width;
        this.layoutHeight = this.height;
        String previousQuery = this.searchBox == null ? "" : this.searchBox.getValue();
        int panelWidth = Math.min(436, this.width - 36);
        this.panelLeft = (this.width - panelWidth) / 2;
        this.panelRight = this.panelLeft + panelWidth;
        this.panelTop = 14;
        this.panelBottom = this.height - 14;

        int contentLeft = this.panelLeft + 16;
        int contentWidth = panelWidth - 32;
        int fieldTop = this.panelTop + 34;
        int listTop = fieldTop + 27;
        int listBottom = this.panelBottom - 34;

        Component structTab = Component.translatable("gui.tudigong.tab.structure");
        Component biomeTab = Component.translatable("gui.tudigong.tab.biome");
        int tabW = Math.max(42, Math.max(this.font.width(structTab), this.font.width(biomeTab)) + 12);
        int tabRight = this.panelRight - 16;
        int tabY = this.panelTop + 8;
        this.addRenderableWidget(TudiGongButton.tab(tabRight - tabW * 2, tabY, tabW, 15,
                structTab, true, b -> {}));
        this.addRenderableWidget(TudiGongButton.tab(tabRight - tabW, tabY, tabW, 15,
                biomeTab, false, b -> {
                    this.minecraft.setScreen(new BiomeSearchScreen(this.tudigongId));
                }));

        this.searchBox = new TudiGongEditBox(this.font, contentLeft, fieldTop, contentWidth, 22,
                Component.translatable("gui.tudigong.search.placeholder"));
        this.searchBox.setMaxLength(32500);
        this.searchBox.setValue(previousQuery);
        this.addRenderableWidget(this.searchBox);

        this.addRenderableWidget(TudiGongButton.secondary(contentLeft, this.panelBottom - 27, 74, 18,
                Component.translatable("gui.tudigong.history.button"),
                button -> this.minecraft.setScreen(new HistoryScreen(this))));

        this.addRenderableWidget(PreferencesScreen.icon(this, this.panelRight - 16 - 18, this.panelBottom - 27));

        this.resourceList = new ResourceList(Minecraft.getInstance(), contentWidth, this.height, listTop, listBottom, 44,
                STRUCTURE_NAME_MAP, this.searchBox, STRUCTURE_TAGS, STRUCTURE_MOD_IDS, STRUCTURE_SETS,
                STRUCTURE_DIMENSIONS, STRUCTURE_TYPES, STRUCTURE_TO_TYPE_MAP,
                count -> this.resultCount = count,
                id -> this.minecraft.setScreen(new PreviewScreen(this, this.tudigongId, id, true, STRUCTURE_NAME_MAP.get(id))),
                id -> submitSearch(id.toString()));
        this.resourceList.setX(contentLeft);
        this.addRenderableWidget(this.resourceList);
        this.searchBox.setResponder(this.resourceList::refresh);
        this.resourceList.refresh(previousQuery, false);
        this.observedDataVersion = dataVersion;
        this.setInitialFocus(this.searchBox);
    }

    @Override
    protected void repositionElements() {
        if (this.searchBox == null || this.width != this.layoutWidth || this.height != this.layoutHeight) {
            super.repositionElements();
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (this.observedDataVersion != dataVersion && this.resourceList != null) {
            this.observedDataVersion = dataVersion;
            this.resourceList.refresh(this.searchBox.getValue(), true);
        }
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
        TudiGongUiTheme.drawDivider(graphics, this.panelLeft + 16, this.panelRight - 16, this.panelTop + 27, progress);

        Component countText = this.awaitingReply ? Component.translatable("gui.tudigong.search.working")
                : Component.translatable("gui.tudigong.search.result_count", this.resultCount);
        int countX = (this.width - this.font.width(countText)) / 2;
        graphics.drawString(this.font, countText, countX, this.panelBottom - 22, TudiGongUiTheme.inkMuted(), false);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void submitSearch(String searchString) {
        if (this.awaitingReply || searchString.isEmpty()) {
            return;
        }
        this.awaitingReply = true;
        TDGPacketHandler.sendToServer(new HandleSearchPacket(this.tudigongId, searchString, true));
    }

    boolean isAwaitingReply(int entityId) {
        return this.awaitingReply && this.tudigongId == entityId;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return this.awaitingReply || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return this.awaitingReply || super.charTyped(character, modifiers);
    }

    @Override
    public void onClose() {
        super.onClose();
        TDGPacketHandler.sendToServer(new HandleNpcInteractionPacket(this.tudigongId, 0));
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.awaitingReply) {
            return keyCode != GLFW.GLFW_KEY_ESCAPE || super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (keyCode == GLFW.GLFW_KEY_PAGE_UP || keyCode == GLFW.GLFW_KEY_PAGE_DOWN) {
            this.resourceList.page(keyCode == GLFW.GLFW_KEY_PAGE_UP ? -1 : 1);
            return true;
        }
        if (this.searchBox.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_TAB) {
                this.resourceList.handleTabCompletion();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                ResourceLocation selected = this.resourceList.getSelectedResourceIdForCurrentInput();
                submitSearch(selected == null ? this.searchBox.getValue().trim() : selected.toString());
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    public int getTudigongId() {
        return this.tudigongId;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
    }
}
