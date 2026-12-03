package com.p1nero.tudigong.client.screen;

import com.p1nero.tudigong.ClientPreferences;
import com.p1nero.tudigong.client.preview.PreviewBlockView;
import com.p1nero.tudigong.client.preview.PreviewViewport;
import com.p1nero.tudigong.client.widget.TudiGongButton;
import com.p1nero.tudigong.client.widget.TudiGongUiTheme;
import com.p1nero.tudigong.network.TDGPacketHandler;
import com.p1nero.tudigong.network.packet.client.PreviewData;
import com.p1nero.tudigong.network.packet.server.RequestPreview;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.LinkedHashMap;
import java.util.Map;

public final class PreviewScreen extends Screen {
    private record CacheKey(ResourceLocation id, boolean structure) {
    }

    private static final Map<CacheKey, PreviewData> CLIENT_CACHE = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<CacheKey, PreviewData> eldest) {
            return size() > 16;
        }
    };

    private static int nextRequest;

    private final Screen parent;
    private final int npc;
    private final ResourceLocation id;
    private final boolean structure;
    private final int request = ++nextRequest;

    private final PreviewViewport viewport = new PreviewViewport();
    private boolean sent;
    private boolean received;
    private boolean autoRotate = ClientPreferences.ROTATE.get();
    private boolean draggingOrbit;
    private boolean draggingPan;
    private boolean draggingSlice;
    private long lastFrame = Util.getMillis();

    private int panelLeft;
    private int panelTop;
    private int panelRight;
    private int panelBottom;
    private int viewLeft;
    private int viewTop;
    private int viewRight;
    private int viewBottom;
    private int sliceBarLeft;
    private int sliceBarRight;
    private int sliceBarTop;
    private int sliceBarBottom;

    private TudiGongButton rotateBtn;
    private TudiGongButton sliceDownBtn;
    private TudiGongButton sliceUpBtn;

    public PreviewScreen(Screen parent, int npc, ResourceLocation id, boolean structure, String name) {
        super(Component.literal(name == null ? id.toString() : name));
        this.parent = parent;
        this.npc = npc;
        this.id = id;
        this.structure = structure;
    }

    @Override
    protected void init() {
        this.panelLeft = 18;
        this.panelTop = 14;
        this.panelRight = this.width - 18;
        this.panelBottom = this.height - 14;

        this.viewLeft = this.panelLeft + 14;
        this.viewTop = this.panelTop + 34;
        this.viewRight = this.panelRight - 14;
        this.viewBottom = this.panelBottom - 36;

        int barY = this.panelBottom - 27;
        int leftX = this.viewLeft;

        // Back button
        this.addRenderableWidget(TudiGongButton.primary(leftX, barY, 64, 18,
                CommonComponents.GUI_BACK, b -> onClose()));

        // Reset camera button
        this.addRenderableWidget(TudiGongButton.secondary(leftX + 69, barY, 54, 18,
                Component.translatable("gui.tudigong.preview.reset"), b -> {
                    this.viewport.resetCamera();
                    if (this.viewport.view() != null) {
                        this.viewport.view().setSliceY(this.viewport.view().size().getY());
                    }
                }));

        // Auto-rotate toggle
        int rotateW = Math.max(62, Math.max(
                this.font.width(Component.translatable("gui.tudigong.preview.rotate_on")),
                this.font.width(Component.translatable("gui.tudigong.preview.rotate_off"))) + 14);
        this.rotateBtn = TudiGongButton.secondary(leftX + 128, barY, rotateW, 18, rotateLabel(), b -> {
            this.autoRotate = !this.autoRotate;
            b.setMessage(rotateLabel());
        });
        this.addRenderableWidget(this.rotateBtn);

        // Y-Layer Slice controls on right half of footer
        int sliceRight = this.viewRight;
        this.sliceUpBtn = TudiGongButton.icon(sliceRight - 18, barY, 18, Component.literal("+"), b -> adjustSlice(1));
        this.sliceDownBtn = TudiGongButton.icon(Math.max(leftX + 128 + rotateW + 8, sliceRight - 134), barY, 18, Component.literal("-"), b -> adjustSlice(-1));
        this.addRenderableWidget(this.sliceDownBtn);
        this.addRenderableWidget(this.sliceUpBtn);

        this.sliceBarLeft = this.sliceDownBtn.getX() + 22;
        this.sliceBarRight = this.sliceUpBtn.getX() - 4;
        this.sliceBarTop = barY + 1;
        this.sliceBarBottom = barY + 17;

        if (!this.sent) {
            this.sent = true;
            PreviewData cached = CLIENT_CACHE.get(new CacheKey(this.id, this.structure));
            if (cached != null && !cached.isEmpty()) {
                loadSnapshot(cached);
            } else {
                TDGPacketHandler.sendToServer(new RequestPreview(this.npc, this.request, this.id, this.structure, false));
            }
        }
        updateSliceButtons();
    }

    private Component rotateLabel() {
        return Component.translatable(this.autoRotate ? "gui.tudigong.preview.rotate_on" : "gui.tudigong.preview.rotate_off");
    }

    private void adjustSlice(int delta) {
        PreviewBlockView view = this.viewport.view();
        if (view != null) {
            view.setSliceY(view.sliceY() + delta);
        }
    }

    private void updateSliceButtons() {
        boolean ready = this.viewport.view() != null && this.viewport.view().size().getY() > 1;
        if (this.sliceDownBtn != null) {
            this.sliceDownBtn.active = ready;
        }
        if (this.sliceUpBtn != null) {
            this.sliceUpBtn.active = ready;
        }
    }

    public void receive(PreviewData data) {
        if (this.received || data.request() != this.request) {
            return;
        }
        if (!data.isEmpty()) {
            CLIENT_CACHE.put(new CacheKey(this.id, this.structure), data);
        }
        loadSnapshot(data);
    }

    private void loadSnapshot(PreviewData data) {
        this.received = true;
        if (data.isEmpty()) {
            updateSliceButtons();
            return;
        }
        PreviewBlockView view = new PreviewBlockView(data, this.minecraft != null ? this.minecraft.level : null);
        this.viewport.setView(view);
        updateSliceButtons();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        float progress = 1.0F;
        TudiGongUiTheme.drawBackdropDim(g, this.width, this.height, progress);
        TudiGongUiTheme.drawScrollPanel(g, this.panelLeft, this.panelTop, this.panelRight, this.panelBottom, progress);
        TudiGongUiTheme.drawTitle(g, this.font, this.panelLeft + 16, this.panelTop + 11, this.title, progress);
        TudiGongUiTheme.drawDivider(g, this.panelLeft + 16, this.panelRight - 16, this.panelTop + 27, progress);

        // Deep obsidian-indigo sky frame for the 3D viewport
        g.fillGradient(this.viewLeft, this.viewTop, this.viewRight, this.viewBottom, 0xEA0B1017, 0xF212100E);
        TudiGongUiTheme.drawBorder(g, this.viewLeft, this.viewTop, this.viewRight, this.viewBottom, TudiGongUiTheme.goldDim());
        TudiGongUiTheme.drawBorder(g, this.viewLeft + 1, this.viewTop + 1, this.viewRight - 1, this.viewBottom - 1, TudiGongUiTheme.goldHairline());

        int vw = this.viewRight - this.viewLeft;
        int vh = this.viewBottom - this.viewTop;

        long now = Util.getMillis();
        long dt = Math.min(100L, Math.max(0L, now - this.lastFrame));
        this.lastFrame = now;

        PreviewBlockView view = this.viewport.view();
        if (view == null) {
            Component msg = Component.translatable(this.received ? "gui.tudigong.preview.empty" : "gui.tudigong.preview.loading");
            g.drawCenteredString(this.font, msg, (this.viewLeft + this.viewRight) / 2, (this.viewTop + this.viewBottom) / 2 - 4, 0xFFF3EAD8);
            if (!this.received) {
                drawLoadingBar(g, (this.viewLeft + this.viewRight) / 2, (this.viewTop + this.viewBottom) / 2 + 12,
                        120, -1.0F);
            }
        } else {
            if (!this.draggingOrbit && !this.draggingPan && this.autoRotate) {
                this.viewport.orbit(dt * 0.014F, 0.0F);
            }
            this.viewport.render(g, this.viewLeft + 2, this.viewTop + 2, vw - 4, vh - 4, partial);

            // Top-left metadata pill (dimensions & block count)
            String meta = view.size().getX() + "×" + view.size().getY() + "×" + view.size().getZ()
                    + "  ·  " + Component.translatable("gui.tudigong.preview.blocks", view.blockCount()).getString();
            int metaW = this.font.width(meta) + 12;
            g.fill(this.viewLeft + 6, this.viewTop + 6, this.viewLeft + 6 + metaW, this.viewTop + 20, 0xB814100D);
            TudiGongUiTheme.drawBorder(g, this.viewLeft + 6, this.viewTop + 6, this.viewLeft + 6 + metaW, this.viewTop + 20, 0x66D5AF63);
            g.drawString(this.font, meta, this.viewLeft + 12, this.viewTop + 9, 0xFFF7DFA1, false);

            // Meshing progress indicator while incremental GPU upload is finishing
            if (this.viewport.meshing()) {
                drawLoadingBar(g, this.viewRight - 66, this.viewTop + 13, 108, this.viewport.meshProgress());
            }
        }

        // Y-Layer Slice Bar
        drawSliceBar(g, view);

        super.render(g, mx, my, partial);
    }

    private void drawLoadingBar(GuiGraphics g, int centerX, int y, int width, float ratio) {
        int x1 = centerX - width / 2;
        int x2 = x1 + width;
        g.fill(x1, y, x2, y + 5, 0xCC120E0C);
        TudiGongUiTheme.drawBorder(g, x1, y, x2, y + 5, 0x66D5AF63);
        if (ratio < 0.0F) {
            float phase = (Util.getMillis() % 1400L) / 1400.0F;
            int barW = width / 3;
            int sx = x1 + 1 + (int) ((width - 2 - barW) * (0.5F - 0.5F * Mth.cos(phase * Mth.TWO_PI)));
            g.fill(sx, y + 1, sx + barW, y + 4, 0xFFF7DFA1);
        } else {
            int fillW = Math.max(1, (int) ((width - 2) * Mth.clamp(ratio, 0.0F, 1.0F)));
            g.fill(x1 + 1, y + 1, x1 + 1 + fillW, y + 4, 0xFFF7DFA1);
        }
    }

    private void drawSliceBar(GuiGraphics g, PreviewBlockView view) {
        if (this.sliceBarRight <= this.sliceBarLeft + 16) {
            return;
        }
        g.fill(this.sliceBarLeft, this.sliceBarTop, this.sliceBarRight, this.sliceBarBottom,
                TudiGongUiTheme.isDark() ? 0xCC120E0C : 0xCC3B2E22);
        TudiGongUiTheme.drawBorder(g, this.sliceBarLeft, this.sliceBarTop, this.sliceBarRight, this.sliceBarBottom, TudiGongUiTheme.goldDim());

        int maxY = view == null ? 1 : Math.max(1, view.size().getY());
        int curY = view == null ? 1 : view.sliceY();
        float frac = maxY <= 1 ? 1.0F : (curY - 1) / (float) (maxY - 1);
        int fillW = Math.round((this.sliceBarRight - this.sliceBarLeft - 2) * frac);
        if (fillW > 0) {
            g.fillGradient(this.sliceBarLeft + 1, this.sliceBarTop + 1,
                    this.sliceBarLeft + 1 + fillW, this.sliceBarBottom - 1,
                    TudiGongUiTheme.withAlpha(TudiGongUiTheme.cinnabar(), 0.85F),
                    TudiGongUiTheme.withAlpha(TudiGongUiTheme.cinnabarDark(), 0.85F));
        }

        Component label = Component.translatable("gui.tudigong.preview.slice", curY, maxY);
        g.drawCenteredString(this.font, label, (this.sliceBarLeft + this.sliceBarRight) / 2, this.sliceBarTop + 4, 0xFFF3EAD8);
    }

    private void applySliceFromMouse(double mouseX) {
        PreviewBlockView view = this.viewport.view();
        if (view == null || this.sliceBarRight <= this.sliceBarLeft + 2) {
            return;
        }
        float t = Mth.clamp((float) ((mouseX - this.sliceBarLeft) / (this.sliceBarRight - this.sliceBarLeft)), 0.0F, 1.0F);
        int targetY = 1 + Math.round(t * Math.max(0, view.size().getY() - 1));
        view.setSliceY(targetY);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) {
            return true;
        }
        if (button == 0 && x >= this.sliceBarLeft && x <= this.sliceBarRight && y >= this.sliceBarTop && y <= this.sliceBarBottom) {
            this.draggingSlice = true;
            applySliceFromMouse(x);
            return true;
        }
        if (this.viewport.view() != null && this.viewport.contains(x, y)) {
            if (button == 0 && !hasShiftDown()) {
                this.draggingOrbit = true;
                return true;
            }
            if (button == 1 || (button == 0 && hasShiftDown())) {
                this.draggingPan = true;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (this.draggingSlice) {
            applySliceFromMouse(x);
            return true;
        }
        if (this.draggingOrbit) {
            this.viewport.orbit((float) dx * 0.65F, (float) dy * 0.55F);
            return true;
        }
        if (this.draggingPan) {
            this.viewport.pan((float) dx, (float) dy);
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        this.draggingOrbit = false;
        this.draggingPan = false;
        this.draggingSlice = false;
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.viewport.view() != null && this.viewport.contains(mouseX, mouseY)) {
            this.viewport.zoom(scrollY);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void removed() {
        if (!this.received && this.minecraft != null && this.minecraft.getConnection() != null) {
            TDGPacketHandler.sendToServer(new RequestPreview(this.npc, this.request, this.id, this.structure, true));
        }
        this.viewport.close();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(this.parent);
    }

    @Override
    public void renderBackground(GuiGraphics g, int x, int y, float partial) {
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
    }
}
