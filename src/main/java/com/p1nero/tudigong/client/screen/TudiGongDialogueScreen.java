package com.p1nero.tudigong.client.screen;

import com.p1nero.tudigong.ClientPreferences;
import com.p1nero.tudigong.client.widget.TudiGongButton;
import com.p1nero.tudigong.client.widget.TudiGongUiTheme;
import com.p1nero.tudigong.network.TDGPacketHandler;
import com.p1nero.tudigong.network.packet.client.OpenTudiGongDialoguePacket;
import com.p1nero.tudigong.network.packet.server.HandleNpcInteractionPacket;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

public final class TudiGongDialogueScreen extends Screen {
    private static final String PREFIX = "entity.tudigong.tudigong.tudigong.";
    private final int entityId;
    private final boolean fromHurt;
    private final Component reply;
    private final boolean found;
    private final boolean canTeleport;
    private final List<ChoiceSpec> choiceSpecs = new ArrayList<>();
    private final List<TudiGongButton> choiceButtons = new ArrayList<>();

    private int visible;
    private int left;
    private int bandTop;
    private int speakerY;
    private int ruleY;
    private int textTop;
    private int bottom;
    private int panelWidth;
    private String line = "";
    private float openProgress;
    private float choiceReveal;
    private boolean handedOff;
    private TudiGongButton settingsButton;

    private record ChoiceSpec(Component label, Runnable action) {
    }

    public static void open(OpenTudiGongDialoguePacket packet) {
        Minecraft client = Minecraft.getInstance();
        if (packet.result() != null
                && !(client.screen instanceof StructureSearchScreen structures && structures.isAwaitingReply(packet.entityId()))
                && !(client.screen instanceof BiomeSearchScreen biomes && biomes.isAwaitingReply(packet.entityId()))) {
            return;
        }
        client.setScreen(new TudiGongDialogueScreen(packet));
    }

    private TudiGongDialogueScreen(OpenTudiGongDialoguePacket packet) {
        super(Component.translatable("entity.tudigong.tudigong"));
        this.entityId = packet.entityId();
        this.fromHurt = packet.fromHurt();
        this.reply = packet.result();
        this.found = packet.found();
        this.canTeleport = packet.canTeleport();
        this.openProgress = this.reply != null ? 1.0F : 0.0F;
    }

    @Override
    protected void init() {
        this.choiceSpecs.clear();
        this.choiceButtons.clear();
        this.line = (this.reply == null ? Component.translatable(PREFIX + (fromHurt ? "answer0" : "answer1")) : this.reply).getString();

        this.panelWidth = Math.min(410, this.width - 40);
        this.left = (this.width - this.panelWidth) / 2;
        int wrappedHeight = Math.max(26, this.font.split(Component.literal(this.line), this.panelWidth - 20).size()
                * (this.font.lineHeight + 3));
        this.bottom = this.height - 14;
        this.textTop = this.bottom - 14 - wrappedHeight;
        this.ruleY = this.textTop - 9;
        this.speakerY = this.ruleY - 17;
        this.bandTop = Math.max(this.height / 2, this.speakerY - 26);

        // Gear settings icon button at top-right of dialogue header
        this.settingsButton = PreferencesScreen.icon(this, this.left + this.panelWidth - 18, this.speakerY - 3);
        this.addRenderableWidget(this.settingsButton);

        if (this.reply != null) {
            this.choiceSpecs.add(new ChoiceSpec(Component.translatable("gui.tudigong.continue"),
                    () -> finish(this.found ? 3 : 0)));
            if (this.canTeleport) {
                this.choiceSpecs.add(new ChoiceSpec(Component.translatable("gui.tudigong.history.teleport"),
                        () -> finish(HandleNpcInteractionPacket.TELEPORT)));
            }
        } else if (this.fromHurt) {
            this.choiceSpecs.add(new ChoiceSpec(Component.translatable(PREFIX + "option0"), () -> finish(0)));
        } else {
            this.choiceSpecs.add(new ChoiceSpec(Component.translatable(PREFIX + "option1"), () -> search(true)));
            this.choiceSpecs.add(new ChoiceSpec(Component.translatable(PREFIX + "option2"), () -> search(false)));
            this.choiceSpecs.add(new ChoiceSpec(Component.translatable(PREFIX + "option3"), () -> finish(3)));
        }

        // Stack choice cards neatly at the UPPER-RIGHT above the dialogue panel
        int maxTextW = 0;
        for (ChoiceSpec spec : this.choiceSpecs) {
            maxTextW = Math.max(maxTextW, this.font.width(spec.label()));
        }
        int cardW = Mth.clamp(maxTextW + 58, 146, Math.min(248, this.panelWidth - 12));
        int cardH = 21;
        int gap = 5;
        int stackRight = this.left + this.panelWidth;
        int count = this.choiceSpecs.size();
        int stackTop = Math.max(12, this.speakerY - 14 - count * cardH - (count - 1) * gap);

        for (int i = 0; i < count; i++) {
            ChoiceSpec spec = this.choiceSpecs.get(i);
            int y = stackTop + i * (cardH + gap);
            TudiGongButton button = TudiGongButton.choice(stackRight - cardW, y, cardW, cardH,
                    spec.label(), buttonWidget -> spec.action().run());
            this.choiceButtons.add(this.addRenderableWidget(button));
        }

        refreshChoices();
    }

    private void refreshChoices() {
        if (!ClientPreferences.TYPEWRITER.get()) {
            this.visible = this.line.length();
        }
        boolean ready = this.visible >= this.line.length();
        for (int i = 0; i < this.choiceButtons.size(); i++) {
            TudiGongButton button = this.choiceButtons.get(i);
            if (ready) {
                float staggered = Mth.clamp(this.choiceReveal * 1.4F - i * 0.18F, 0.0F, 1.0F);
                float alpha = TudiGongUiTheme.easeOut(staggered);
                button.visible = alpha >= 0.02F;
                button.setAlpha(alpha);
            } else {
                button.visible = false;
                button.setAlpha(0.0F);
            }
        }
    }

    @Override
    public void tick() {
        this.openProgress = Math.min(1.0F, this.openProgress + 0.14F);
        if (this.visible < this.line.length()) {
            this.visible = this.line.offsetByCodePoints(this.visible, 1);
            if (this.visible < this.line.length()) {
                // Smooth crisp pacing (2 codepoints per tick feels natural for both Chinese & English)
                this.visible = this.line.offsetByCodePoints(this.visible, 1);
            }
        } else {
            this.choiceReveal = Math.min(1.0F, this.choiceReveal + 0.18F);
        }
        refreshChoices();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        float progress = Mth.clamp(this.openProgress + partialTick * 0.12F, 0.0F, 1.0F);
        float eased = TudiGongUiTheme.easeOut(progress);
        int slideY = Math.round((1.0F - eased) * 8.0F);
        boolean dark = TudiGongUiTheme.isDark();

        // Full-width ink-wash atmospheric lower veil (no framed box or wooden rollers)
        TudiGongUiTheme.drawDialogueVeil(g, this.width, this.height, this.bandTop + slideY, progress);

        if (this.settingsButton != null) {
            this.settingsButton.setY(this.speakerY - 3 + slideY);
            this.settingsButton.setAlpha(eased);
        }

        // Floating speaker name (no red seal, no subtitle)
        int nameColor = TudiGongUiTheme.withAlpha(dark ? TudiGongUiTheme.goldBright() : TudiGongUiTheme.inkPrimary(), eased);
        g.pose().pushPose();
        g.pose().translate(this.left, this.speakerY + slideY, 0.0F);
        g.pose().scale(1.22F, 1.22F, 1.0F);
        g.drawString(this.font, this.title, 0, 0, nameColor, dark);
        g.pose().popPose();

        // Delicate gilded hairline rule with diamond finial
        TudiGongUiTheme.drawDialogueRule(g, this.left, this.left + this.panelWidth, this.ruleY + slideY, progress);

        // Dialogue text with warm parchment ink
        int row = this.textTop + slideY;
        String shown = this.line.substring(0, Math.min(this.visible, this.line.length()));
        int textCol = TudiGongUiTheme.withAlpha(TudiGongUiTheme.inkPrimary(), eased);
        for (FormattedCharSequence seq : this.font.split(Component.literal(shown), this.panelWidth - 20)) {
            g.drawString(this.font, seq, this.left, row, textCol, dark);
            row += this.font.lineHeight + 3;
        }

        // Subtle bottom-right animated prompt indicator
        float bob = Mth.sin((Util.getMillis() % 1400L) * Mth.TWO_PI / 1400.0F) * 1.5F;
        String hint = this.visible < this.line.length() ? "▸" : "▾";
        g.drawString(this.font, hint, this.left + this.panelWidth - 10, this.bottom - 10 + slideY + Math.round(bob),
                TudiGongUiTheme.withAlpha(TudiGongUiTheme.goldBright(), eased * 0.88F), false);

        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) {
            return true;
        }
        if (button == 0 && this.visible < this.line.length()) {
            this.visible = this.line.length();
            this.choiceReveal = 0.55F;
            refreshChoices();
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_SPACE || keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            if (this.visible < this.line.length()) {
                this.visible = this.line.length();
                this.choiceReveal = 0.65F;
                refreshChoices();
                return true;
            }
            if (this.choiceSpecs.size() == 1) {
                this.choiceSpecs.get(0).action().run();
                return true;
            }
        }
        if (this.visible >= this.line.length()) {
            int idx = -1;
            if (keyCode == GLFW.GLFW_KEY_1 || keyCode == GLFW.GLFW_KEY_KP_1) idx = 0;
            else if (keyCode == GLFW.GLFW_KEY_2 || keyCode == GLFW.GLFW_KEY_KP_2) idx = 1;
            else if (keyCode == GLFW.GLFW_KEY_3 || keyCode == GLFW.GLFW_KEY_KP_3) idx = 2;
            if (idx >= 0 && idx < this.choiceSpecs.size()) {
                this.choiceSpecs.get(idx).action().run();
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void search(boolean structure) {
        this.handedOff = true;
        TDGPacketHandler.sendToServer(new HandleNpcInteractionPacket(this.entityId, 2));
        this.minecraft.setScreen(structure ? new StructureSearchScreen(this.entityId) : new BiomeSearchScreen(this.entityId));
    }

    private void finish(int code) {
        this.handedOff = true;
        TDGPacketHandler.sendToServer(new HandleNpcInteractionPacket(this.entityId, code));
        super.onClose();
    }

    @Override
    public void onClose() {
        if (!this.handedOff) {
            TDGPacketHandler.sendToServer(new HandleNpcInteractionPacket(this.entityId, 0));
        }
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int x, int y, float tick) {
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
    }
}
