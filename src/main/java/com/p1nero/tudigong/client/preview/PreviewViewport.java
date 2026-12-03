package com.p1nero.tudigong.client.preview;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import net.neoforged.neoforge.client.GlStateBackup;

import java.util.HashSet;
import java.util.Set;

/**
 * Offscreen {@link TextureTarget} 3D viewport modeled on Just Enough Structures'
 * {@code StructureViewport}. Renders real block textures & block entities with orbit/pan/zoom,
 * occupied-volume auto-fit, and incremental meshing.
 */
public final class PreviewViewport implements AutoCloseable {
    private static final float FOV = 40.0F;
    private static final long BUILD_NANOS = 3_000_000L;

    private final Minecraft minecraft = Minecraft.getInstance();
    private PreviewBlockView view;
    private PreviewMesh mesh;
    private TextureTarget target;
    private ByteBufferBuilder dynamicMem;
    private BakedModel missingModel;
    private final GlStateBackup glState = new GlStateBackup();
    private final FramebufferState framebuffer = new FramebufferState();
    private final Vector3f savedLight0 = new Vector3f();
    private final Vector3f savedLight1 = new Vector3f();
    private final int[] shaderTextures = new int[12];

    private final Set<BlockEntity> failedBlockEntities = new HashSet<>();
    private final Vector3f focus = new Vector3f();
    private final Vector3f eye = new Vector3f();
    private final Matrix4f viewMatrix = new Matrix4f();
    private final Matrix4f projection = new Matrix4f();

    private float yaw = 38.0F;
    private float pitch = 28.0F;
    private float distance = 24.0F;
    private float homeDistance = 24.0F;
    private boolean needsFit = true;

    private int x;
    private int y;
    private int width;
    private int height;

    public void setView(PreviewBlockView newView) {
        if (this.mesh != null) {
            this.mesh.close();
            this.mesh = null;
        }
        this.failedBlockEntities.clear();
        this.missingModel = this.minecraft.getModelManager().getMissingModel();
        this.view = newView;
        if (newView != null) {
            this.mesh = new PreviewMesh(newView);
            resetCamera();
        }
    }

    public PreviewBlockView view() {
        return this.view;
    }

    public boolean meshing() {
        return this.mesh != null && this.mesh.building();
    }

    public float meshProgress() {
        return this.mesh == null ? 0.0F : this.mesh.progress();
    }

    public void resetCamera() {
        this.yaw = 38.0F;
        this.pitch = 28.0F;
        if (this.view != null) {
            this.focus.set(this.view.size().getX() * 0.5F, this.view.size().getY() * 0.48F, this.view.size().getZ() * 0.5F);
        }
        this.needsFit = true;
    }

    public void orbit(float deltaYaw, float deltaPitch) {
        this.yaw = Mth.wrapDegrees(this.yaw + deltaYaw);
        this.pitch = Mth.clamp(this.pitch + deltaPitch, -85.0F, 85.0F);
    }

    public void pan(float dx, float dy) {
        if (this.view == null || this.height <= 0) {
            return;
        }
        float scale = (2.0F * this.distance * (float) Math.tan(Math.toRadians(FOV * 0.5F))) / this.height;
        float radYaw = (float) Math.toRadians(this.yaw);
        float radPitch = (float) Math.toRadians(this.pitch);

        // Camera right and up axes in world space
        Vector3f right = new Vector3f(Mth.cos(radYaw), 0.0F, Mth.sin(radYaw));
        Vector3f up = new Vector3f(-Mth.sin(radYaw) * Mth.sin(radPitch), Mth.cos(radPitch), Mth.cos(radYaw) * Mth.sin(radPitch));

        this.focus.add(right.mul(-dx * scale));
        this.focus.add(up.mul(dy * scale));
    }

    public void zoom(double scrollDelta) {
        float factor = (float) Math.pow(0.88, scrollDelta);
        this.distance = Mth.clamp(this.distance * factor, 2.5F, Math.max(40.0F, this.homeDistance * 4.0F));
    }

    public boolean contains(double mouseX, double mouseY) {
        return mouseX >= this.x && mouseY >= this.y && mouseX < this.x + this.width && mouseY < this.y + this.height;
    }

    public void render(GuiGraphics graphics, int x, int y, int width, int height, float partialTick) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        if (this.view == null || this.mesh == null || width <= 0 || height <= 0) {
            return;
        }

        if (this.needsFit) {
            this.needsFit = false;
            fitToView();
        }
        updateMatrices();

        double scale = this.minecraft.getWindow().getGuiScale();
        int pixelW = Math.max(1, (int) Math.round(width * scale));
        int pixelH = Math.max(1, (int) Math.round(height * scale));
        GlStateManager._backupGlState(this.glState);
        this.framebuffer.save();
        var shader = RenderSystem.getShader();
        float[] shaderColor = RenderSystem.getShaderColor().clone();
        Matrix4f textureMatrix = new Matrix4f(RenderSystem.getTextureMatrix());
        int activeTexture = GlStateManager._getActiveTexture();
        for (int i = 0; i < this.shaderTextures.length; i++) {
            this.shaderTextures[i] = RenderSystem.getShaderTexture(i);
        }
        try {
            graphics.flush();
            BakedModel currentMissingModel = this.minecraft.getModelManager().getMissingModel();
            if (this.missingModel != currentMissingModel) {
                this.mesh.close();
                this.mesh = new PreviewMesh(this.view);
                this.missingModel = currentMissingModel;
                this.failedBlockEntities.clear();
            }
            RenderSystem.disableScissor();
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            if (this.target == null) {
                this.target = new TextureTarget(pixelW, pixelH, true, Minecraft.ON_OSX);
            } else if (this.target.width != pixelW || this.target.height != pixelH) {
                this.target.resize(pixelW, pixelH, Minecraft.ON_OSX);
            }
            this.mesh.buildSome(BUILD_NANOS, this.eye);
            drawScene(this.target, partialTick);
            this.framebuffer.restore();
            GlStateManager._restoreGlState(this.glState);
            blit(graphics);
        } finally {
            this.framebuffer.restore();
            GlStateManager._restoreGlState(this.glState);
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderColor(shaderColor[0], shaderColor[1], shaderColor[2], shaderColor[3]);
            RenderSystem.setTextureMatrix(textureMatrix);
            for (int i = 0; i < this.shaderTextures.length; i++) {
                RenderSystem.setShaderTexture(i, this.shaderTextures[i]);
            }
            GlStateManager._activeTexture(activeTexture);
        }
    }

    private void fitToView() {
        float sx = this.view.size().getX();
        float sy = this.view.size().getY();
        float sz = this.view.size().getZ();
        this.focus.set(sx * 0.5F, sy * 0.48F, sz * 0.5F);

        float aspect = Math.max(0.1F, this.width / (float) Math.max(1, this.height));
        float tanY = (float) Math.tan(Math.toRadians(FOV * 0.5F));
        float tanX = tanY * aspect;

        Matrix4f rot = new Matrix4f()
                .rotateX((float) Math.toRadians(this.pitch))
                .rotateY((float) Math.toRadians(this.yaw));

        float[] pts = this.view.fitPoints();
        float needed = 4.0F;
        if (pts.length >= 3) {
            Vector3f v = new Vector3f();
            for (int i = 0; i < pts.length; i += 3) {
                v.set(pts[i] - this.focus.x, pts[i + 1] - this.focus.y, pts[i + 2] - this.focus.z);
                rot.transformPosition(v);
                float reqX = Math.abs(v.x) / tanX + v.z;
                float reqY = Math.abs(v.y) / tanY + v.z;
                needed = Math.max(needed, Math.max(reqX, reqY));
            }
        } else {
            needed = (float) Math.sqrt(sx * sx + sy * sy + sz * sz) * 0.9F;
        }
        this.homeDistance = Math.max(6.0F, needed * 1.18F);
        this.distance = this.homeDistance;
    }

    private void updateMatrices() {
        this.viewMatrix.identity()
                .translate(0.0F, 0.0F, -this.distance)
                .rotateX((float) Math.toRadians(this.pitch))
                .rotateY((float) Math.toRadians(this.yaw))
                .translate(-this.focus.x, -this.focus.y, -this.focus.z);

        new Matrix4f(this.viewMatrix).invert().transformPosition(this.eye.set(0.0F, 0.0F, 0.0F));

        float aspect = Math.max(0.1F, this.width / (float) Math.max(1, this.height));
        float diag = (float) Math.sqrt(
                (double) this.view.size().getX() * this.view.size().getX()
                        + (double) this.view.size().getY() * this.view.size().getY()
                        + (double) this.view.size().getZ() * this.view.size().getZ());
        float near = Math.max(0.25F, this.distance - diag * 1.35F);
        float far = Math.max(near + 64.0F, this.distance + diag * 1.85F);
        this.projection.setPerspective((float) Math.toRadians(FOV), aspect, near, far);
    }

    private void drawScene(TextureTarget into, float partialTick) {
        into.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
        into.clear(Minecraft.ON_OSX);
        into.bindWrite(true);

        Matrix4f previousProjection = RenderSystem.getProjectionMatrix();
        VertexSorting previousSorting = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(this.projection, VertexSorting.byDistance(this.eye.x(), this.eye.y(), this.eye.z()));
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.identity();
        RenderSystem.applyModelViewMatrix();

        float prevFogStart = RenderSystem.getShaderFogStart();
        float prevFogEnd = RenderSystem.getShaderFogEnd();
        var graphicsMode = this.minecraft.options.graphicsMode();
        var previousMode = graphicsMode.get();
        boolean restoreLights = false;
        try {
            restoreLights = saveLights();
            RenderSystem.setShaderFogStart(Float.MAX_VALUE / 2.0F);
            RenderSystem.setShaderFogEnd(Float.MAX_VALUE);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.resetTextureMatrix();
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
            if (restoreLights) Lighting.setupLevel();
            // Fabulous render types otherwise bind their world targets during the offscreen pass.
            RenderSystem.runAsFancy(() -> this.mesh.draw(this.viewMatrix, this.projection, this.eye,
                    () -> drawBlockEntities(partialTick)));
        } finally {
            if (graphicsMode.get() != previousMode) graphicsMode.set(previousMode);
            if (restoreLights) RenderSystem.setShaderLights(this.savedLight0, this.savedLight1);
            RenderSystem.setShaderFogStart(prevFogStart);
            RenderSystem.setShaderFogEnd(prevFogEnd);
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(previousProjection, previousSorting);
        }
    }

    private boolean saveLights() {
        ShaderInstance shader = GameRenderer.getRendertypeEntityCutoutShader();
        if (shader == null || shader.LIGHT0_DIRECTION == null || shader.LIGHT1_DIRECTION == null) {
            return false;
        }
        RenderSystem.setupShaderLights(shader);
        copyLight(shader.LIGHT0_DIRECTION, this.savedLight0);
        copyLight(shader.LIGHT1_DIRECTION, this.savedLight1);
        return true;
    }

    private static void copyLight(Uniform uniform, Vector3f into) {
        var values = uniform.getFloatBuffer();
        into.set(values.get(0), values.get(1), values.get(2));
    }

    private void drawBlockEntities(float partialTick) {
        if (this.view.blockEntities().isEmpty()) {
            return;
        }
        if (this.dynamicMem == null) {
            this.dynamicMem = new ByteBufferBuilder(64 * 1024);
        }
        MultiBufferSource.BufferSource buffers = MultiBufferSource.immediate(this.dynamicMem);
        VertexSorting previousSorting = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(this.projection, VertexSorting.DISTANCE_TO_ORIGIN);
        PoseStack pose = new PoseStack();
        pose.mulPose(this.viewMatrix);
        int slice = this.view.sliceY();
        var dispatcher = this.minecraft.getBlockEntityRenderDispatcher();

        for (BlockEntity be : this.view.blockEntities().values()) {
            BlockPos pos = be.getBlockPos();
            if (pos.getY() >= slice || this.failedBlockEntities.contains(be)) {
                continue;
            }
            BlockEntityRenderer<BlockEntity> renderer = dispatcher.getRenderer(be);
            if (renderer == null) {
                continue;
            }
            pose.pushPose();
            pose.translate(pos.getX(), pos.getY(), pos.getZ());
            try {
                renderer.render(be, partialTick, pose, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
                pose.popPose();
            } catch (RuntimeException ignored) {
                this.failedBlockEntities.add(be);
                pose = new PoseStack();
                pose.mulPose(this.viewMatrix);
            }
        }
        try {
            buffers.endBatch();
        } catch (RuntimeException ignored) {
            this.dynamicMem.close();
            this.dynamicMem = null;
        } finally {
            RenderSystem.setProjectionMatrix(this.projection, previousSorting);
        }
    }

    private void blit(GuiGraphics graphics) {
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, this.target.getColorTextureId());
        RenderSystem.enableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        // The scene's translucent layers have already blended RGB into a transparent target.
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);

        Matrix4f m = graphics.pose().last().pose();
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        builder.addVertex(m, this.x, this.y + this.height, 0.0F).setUv(0.0F, 0.0F);
        builder.addVertex(m, this.x + this.width, this.y + this.height, 0.0F).setUv(1.0F, 0.0F);
        builder.addVertex(m, this.x + this.width, this.y, 0.0F).setUv(1.0F, 1.0F);
        builder.addVertex(m, this.x, this.y, 0.0F).setUv(0.0F, 1.0F);
        var meshData = builder.build();
        if (meshData != null) {
            BufferUploader.drawWithShader(meshData);
        }
    }

    private static final class FramebufferState {
        private int draw;
        private int read;
        private final int[] viewport = new int[4];

        void save() {
            this.draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            this.read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, this.viewport);
        }

        void restore() {
            if (this.draw == this.read) {
                GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, this.draw);
            } else {
                GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.draw);
                GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, this.read);
            }
            RenderSystem.viewport(this.viewport[0], this.viewport[1], this.viewport[2], this.viewport[3]);
        }
    }

    @Override
    public void close() {
        if (this.mesh != null) {
            this.mesh.close();
            this.mesh = null;
        }
        if (this.target != null) {
            this.target.destroyBuffers();
            this.target = null;
        }
        if (this.dynamicMem != null) {
            this.dynamicMem.close();
            this.dynamicMem = null;
        }
        this.view = null;
        this.missingModel = null;
        this.failedBlockEntities.clear();
    }
}
