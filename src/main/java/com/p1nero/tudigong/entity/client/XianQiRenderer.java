package com.p1nero.tudigong.entity.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.p1nero.tudigong.TuDiGongMod;
import com.p1nero.tudigong.client.render.SpiritMist;
import com.p1nero.tudigong.entity.XianQiEntity;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

public class XianQiRenderer extends MobRenderer<XianQiEntity, EntityModel<XianQiEntity>> {

    public XianQiRenderer(EntityRendererProvider.Context context) {
        super(context, new EntityModel<>() {
            @Override
            public void setupAnim(XianQiEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
            }

            @Override
            public void renderToBuffer(PoseStack poseStack, VertexConsumer buffer, int packedLight, int packedOverlay, int color) {
            }
        }, 0.0F);
    }

    @Override
    public void render(@NotNull XianQiEntity entity, float entityYaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        float gameTime = (entity.level().getGameTime() % 24000L) + partialTicks;
        SpiritMist.orb(poseStack, bufferSource, gameTime);
    }

    @Override
    public @NotNull ResourceLocation getTextureLocation(@NotNull XianQiEntity entity) {
        return ResourceLocation.fromNamespaceAndPath(TuDiGongMod.MOD_ID, "textures/entity/tudigong.png");
    }
}
