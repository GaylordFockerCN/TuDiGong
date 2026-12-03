package com.p1nero.tudigong.entity.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.p1nero.tudigong.TuDiGongMod;
import com.p1nero.tudigong.client.render.SpiritMist;
import com.p1nero.tudigong.entity.TudiGongEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.NotNull;

public class TudiGongRenderer extends MobRenderer<TudiGongEntity, TudiGongModel<TudiGongEntity>> {
    public TudiGongRenderer(EntityRendererProvider.Context context) {
        super(context, new TudiGongModel<>(context.bakeLayer(TudiGongModel.LAYER_LOCATION)), 0.2F);
    }

    @Override
    public @NotNull ResourceLocation getTextureLocation(@NotNull TudiGongEntity entity) {
        return ResourceLocation.fromNamespaceAndPath(TuDiGongMod.MOD_ID, "textures/entity/tudigong.png");
    }

    @Override
    public void render(@NotNull TudiGongEntity tudiGongEntity, float entityYaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        poseStack.pushPose();
        int tickCount = tudiGongEntity.tickCount;
        int timeLeft = tudiGongEntity.getRemoveTimer();
        int max = tudiGongEntity.maxRemoveTime;
        float gameTime = (tudiGongEntity.level().getGameTime() % 24000L) + partialTicks;
        boolean sinking = tudiGongEntity.isMarkRemoved();
        float visible = Mth.clamp((sinking ? timeLeft - partialTicks : tickCount + partialTicks) / max, 0.0F, 1.0F);
        float eased = smoothStep(visible);

        float floatingHeight = 0.7F + calculateFloatingHeight(tudiGongEntity, partialTicks);
        poseStack.translate(0.0, Mth.lerp(eased, -1.55F, floatingHeight), 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees((eased - 1.0F) * 360.0F));
        poseStack.mulPose(Axis.YP.rotationDegrees(90.0F));

        // Render opaque entity first so depth buffer occludes the back half of the swirling vortex & clouds
        super.render(tudiGongEntity, entityYaw, partialTicks, poseStack, bufferSource, packedLight);
        poseStack.popPose();

        float idleBlend = smoothStep(Mth.clamp((visible - 0.68F) / 0.32F, 0.0F, 1.0F));
        float effectBlend = smoothStep(Mth.clamp(visible / 0.18F, 0.0F, 1.0F)) * (1.0F - idleBlend);
        if (idleBlend > 0.005F) {
            SpiritMist.idleCloud(poseStack, bufferSource, gameTime, idleBlend);
        }
        if (effectBlend > 0.005F) {
            SpiritMist.vortex(poseStack, bufferSource, visible, sinking, gameTime, effectBlend);
        }
    }

    private static float smoothStep(float progress) {
        return progress * progress * (3.0F - 2.0F * progress);
    }

    private float calculateFloatingHeight(TudiGongEntity entity, float partialTicks) {
        final float speed = 0.1F;
        final float bobbingScale = 0.05F;
        float time = (entity.level().getGameTime() + partialTicks) * speed;
        float entityPhase = entity.getId() * 0.1F;
        return Mth.cos(time + entityPhase) * bobbingScale;
    }
}
