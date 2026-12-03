package com.p1nero.tudigong.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.p1nero.tudigong.TuDiGongMod;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;

import java.io.IOException;

@EventBusSubscriber(modid = TuDiGongMod.MOD_ID, value = Dist.CLIENT)
public final class TDGShaders {
    private static ShaderInstance spiritMist;
    private static ShaderInstance summonSeal;
    private static ShaderInstance uiAura;

    private TDGShaders() {
    }

    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(TuDiGongMod.MOD_ID, "spirit_mist"),
                        DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
                shader -> spiritMist = shader);
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(TuDiGongMod.MOD_ID, "summon_seal"),
                        DefaultVertexFormat.POSITION_TEX_COLOR),
                shader -> summonSeal = shader);
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(TuDiGongMod.MOD_ID, "ui_aura"),
                        DefaultVertexFormat.POSITION_TEX_COLOR),
                shader -> uiAura = shader);
    }

    public static ShaderInstance spiritMist() {
        return spiritMist;
    }

    public static ShaderInstance summonSeal() {
        return summonSeal;
    }

    public static ShaderInstance uiAura() {
        return uiAura;
    }

    public enum UiAuraMode {
        PANEL_MIST(0),
        VEIL_MIST(128),
        SHEEN(255);

        final int blueChannel;

        UiAuraMode(int blueChannel) {
            this.blueChannel = blueChannel;
        }
    }

    /**
     * Draws an animated ancient Chinese ink-mist or golden shimmer overlay inside GUI coordinates
     * using the custom {@code tudigong:ui_aura} core shader.
     */
    public static void drawUiAura(GuiGraphics graphics, float x1, float y1, float x2, float y2, boolean sweepMode, float alpha) {
        drawUiAura(graphics, x1, y1, x2, y2, sweepMode ? UiAuraMode.SHEEN : UiAuraMode.PANEL_MIST, true, alpha);
    }

    public static void drawUiAura(GuiGraphics graphics, float x1, float y1, float x2, float y2,
                                  UiAuraMode mode, boolean darkTheme, float alpha) {
        if (uiAura == null || alpha <= 0.005F || x2 <= x1 || y2 <= y1) {
            return;
        }
        graphics.flush();
        Matrix4f pose = graphics.pose().last().pose();
        int a = Math.max(0, Math.min(255, (int) (alpha * 255.0F)));
        int r = darkTheme ? 255 : 0;
        int b = mode.blueChannel;

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.setShader(TDGShaders::uiAura);

        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        builder.addVertex(pose, x1, y2, 0).setUv(0.0F, 1.0F).setColor(r, 255, b, a);
        builder.addVertex(pose, x2, y2, 0).setUv(1.0F, 1.0F).setColor(r, 255, b, a);
        builder.addVertex(pose, x2, y1, 0).setUv(1.0F, 0.0F).setColor(r, 255, b, a);
        builder.addVertex(pose, x1, y1, 0).setUv(0.0F, 0.0F).setColor(r, 255, b, a);
        var mesh = builder.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }
}
