package com.p1nero.tudigong.client.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.p1nero.tudigong.ClientPreferences;
import com.p1nero.tudigong.TuDiGongMod;
import com.p1nero.tudigong.item.custom.GeomancyTalismanItem;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

@EventBusSubscriber(modid = TuDiGongMod.MOD_ID, value = Dist.CLIENT)
public final class SpiritMist {
    private static final int MODE_TRAIL_SMOKE = 0;
    private static final int MODE_GOLD_TUBE = 64;
    private static final int MODE_VORTEX_SHELL = 128;
    private static final int MODE_CLOUD_PUFF = 192;
    private static final int MODE_STAR_SPARK = 255;

    private static final RenderType MIST_TRANSLUCENT = RenderType.create(
            "tudigong_spirit_mist_translucent",
            DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL,
            VertexFormat.Mode.QUADS,
            8192,
            RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(TDGShaders::spiritMist))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));

    private static final RenderType MIST_ADDITIVE = RenderType.create(
            "tudigong_spirit_mist_additive",
            DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL,
            VertexFormat.Mode.QUADS,
            8192,
            RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(TDGShaders::spiritMist))
                    .setTransparencyState(RenderStateShard.ADDITIVE_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));

    private static final RenderType SUMMON_SEAL = RenderType.create(
            "tudigong_summon_seal",
            DefaultVertexFormat.POSITION_TEX_COLOR,
            VertexFormat.Mode.QUADS,
            1024,
            RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(TDGShaders::summonSeal))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));

    private record TalismanHold(Vec3 target, boolean mainHand) {
    }

    private SpiritMist() {
    }

    private static TalismanHold heldTalisman(Player player) {
        Vec3 main = GeomancyTalismanItem.target(player.getMainHandItem(), player.level());
        if (main != null) {
            return new TalismanHold(main, true);
        }
        Vec3 off = GeomancyTalismanItem.target(player.getOffhandItem(), player.level());
        if (off != null) {
            return new TalismanHold(off, false);
        }
        return null;
    }

    @SubscribeEvent
    public static void chime(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.isPaused() || player.tickCount % 80 != 0 || !ClientPreferences.CHIME.get()) {
            return;
        }
        TalismanHold hold = heldTalisman(player);
        if (hold == null) {
            return;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 sound = eye.add(hold.target().subtract(eye).normalize().scale(2.0));
        player.level().playLocalSound(sound.x, sound.y, sound.z,
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.22F, 1.25F, false);
    }

    /**
     * Renders the white-gold billowing smoke airflow & luminous golden qi filaments
     * drifting from the player's held Geomancy Talisman toward its destination.
     * Note: each custom RenderType is acquired and completed sequentially because
     * non-fixed RenderTypes share BufferSource's single fallback ByteBufferBuilder.
     */
    @SubscribeEvent
    public static void trail(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES
                || TDGShaders.spiritMist() == null
                || !ClientPreferences.MIST.get()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        TalismanHold hold = heldTalisman(player);
        if (hold == null) {
            return;
        }

        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        Vec3 eye = player.getEyePosition(partial);
        Vec3 delta = hold.target().subtract(eye);
        double dist = delta.length();
        if (dist < 1.2) {
            return;
        }

        Vec3 targetDir = delta.scale(1.0 / dist);
        Vec3 look = player.getViewVector(partial).normalize();
        Vec3 worldUp = new Vec3(0.0, 1.0, 0.0);
        Vec3 viewRight = look.cross(worldUp);
        if (viewRight.lengthSqr() < 1e-4) {
            viewRight = new Vec3(1.0, 0.0, 0.0);
        } else {
            viewRight = viewRight.normalize();
        }
        Vec3 viewUp = viewRight.cross(look).normalize();

        boolean rightSide = (player.getMainArm() == HumanoidArm.RIGHT) == hold.mainHand();
        double sideSign = rightSide ? 1.0 : -1.0;
        Vec3 handWorld = eye
                .add(look.scale(0.58))
                .add(viewRight.scale(0.30 * sideSign))
                .add(viewUp.scale(-0.24));

        Vec3 p0 = handWorld.subtract(camPos);
        double length = Math.min(7.5, dist);
        float t = ((mc.level.getGameTime() % 24000L) + partial) * 0.05F;
        Vec3 p3 = eye.subtract(camPos).add(targetDir.scale(length)).add(0.0, 0.22, 0.0);
        Vec3 p1 = p0.add(look.scale(0.82)).add(targetDir.scale(1.18))
                .add(0.0, 0.22 + Math.sin(t * 1.4) * 0.08, 0.0);
        Vec3 p2 = p0.lerp(p3, 0.64).add(targetDir.scale(0.45))
                .add(0.0, 0.32 + Math.cos(t * 1.2) * 0.10, 0.0);

        Vec3 perpA = targetDir.cross(Math.abs(targetDir.y) > 0.92 ? new Vec3(1, 0, 0) : worldUp).normalize();
        Vec3 perpB = perpA.cross(targetDir).normalize();

        Vector3f camLeft = camera.getLeftVector();
        Vector3f camUp = camera.getUpVector();
        Vec3 billRight = new Vec3(-camLeft.x(), -camLeft.y(), -camLeft.z());
        Vec3 billUp = new Vec3(camUp.x(), camUp.y(), camUp.z());

        MultiBufferSource.BufferSource source = mc.renderBuffers().bufferSource();
        PoseStack.Pose pose = event.getPoseStack().last();
        int segs = 44;

        // Pass 1 (MIST_TRANSLUCENT): 2 intertwined volumetric 3D silk smoke tubes + 16 soft cloud puffs
        VertexConsumer mistBuf = source.getBuffer(MIST_TRANSLUCENT);
        Vec3[] pts = new Vec3[segs + 1];
        float[] rads = new float[segs + 1];
        for (int layer = 0; layer < 2; layer++) {
            double phase = layer * 2.8;
            for (int i = 0; i <= segs; i++) {
                float u = i / (float) segs;
                Vec3 base = cubicBezier(p0, p1, p2, p3, u);
                double amp = Math.sin(u * Math.PI) * (0.10 + layer * 0.06);
                double ang = u * 7.4 - t * 1.9 + phase;
                pts[i] = base
                        .add(perpA.scale(Math.cos(ang + 1.2) * amp))
                        .add(perpB.scale(Math.sin(ang) * amp));
                float taper = (float) Math.sin(Math.pow(u, 0.72) * Math.PI);
                rads[i] = (0.055F + taper * 0.25F) * (layer == 0 ? 1.12F : 0.80F);
            }
            pushTube(pose, mistBuf, pts, rads, 10, 0.17F + layer * 0.41F, MODE_TRAIL_SMOKE, 0,
                    layer == 0 ? 224 : 174);
        }
        for (int i = 0; i < 16; i++) {
            float u = Mth.frac(i / 16.0F + t * 0.14F);
            Vec3 base = cubicBezier(p0, p1, p2, p3, u);
            double drift = Math.sin(i * 4.3 + t * 1.3) * 0.20 * u;
            Vec3 pos = base
                    .add(perpA.scale(drift))
                    .add(0.0, 0.05 + u * 0.22 + Math.cos(i * 2.1 + t) * 0.07, 0.0);
            float envA = (float) Math.sin(u * Math.PI) * 0.34F;
            billboardQuad(pose, mistBuf, pos, billRight, billUp, 0.22F + u * 0.23F,
                    i / 16.0F, MODE_CLOUD_PUFF, 148, (int) (envA * 255.0F));
        }
        source.endBatch(MIST_TRANSLUCENT);

        // Pass 2 (MIST_ADDITIVE): 3 braided liquid-gold 3D filament tubes + 32 4-point gold flecks + origin glow
        VertexConsumer addBuf = source.getBuffer(MIST_ADDITIVE);
        for (int f = 0; f < 3; f++) {
            double phase = (f / 3.0) * Mth.TWO_PI + 0.5;
            for (int i = 0; i <= segs; i++) {
                float u = i / (float) segs;
                Vec3 base = cubicBezier(p0, p1, p2, p3, u);
                double amp = Math.sin(u * Math.PI) * (f == 2 ? 0.06 : 0.14);
                double ang = u * (9.5 + f * 1.8) - t * (2.6 + f * 0.3) + phase;
                pts[i] = base
                        .add(perpA.scale(Math.cos(ang) * amp))
                        .add(perpB.scale(Math.sin(ang) * amp));
                float envR = (float) Math.sin(u * Math.PI);
                rads[i] = (f == 2 ? 0.015F : 0.023F) + envR * (f == 2 ? 0.019F : 0.030F);
            }
            pushTube(pose, addBuf, pts, rads, 8, 0.52F + f * 0.23F, MODE_GOLD_TUBE, 0,
                    f == 2 ? 198 : 244);
        }
        for (int i = 0; i < 32; i++) {
            float speed = 0.19F + (i % 5) * 0.03F;
            float u = Mth.frac(i / 32.0F + t * speed);
            Vec3 base = cubicBezier(p0, p1, p2, p3, u);
            double ang = i * 2.399 + t * 1.8;
            double rad = (0.09 + (i % 7) * 0.042) * Math.sin(u * Math.PI);
            Vec3 pos = base
                    .add(perpA.scale(Math.cos(ang) * rad))
                    .add(perpB.scale(Math.sin(ang) * rad))
                    .add(0.0, u * 0.15, 0.0);
            float a = (float) (Math.sin(u * Math.PI) * (0.55 + 0.45 * Math.sin(i * 7.1 + t * 4.0)));
            float halfSize = 0.042F + (i % 4) * 0.015F;
            billboardQuad(pose, addBuf, pos, billRight, billUp, halfSize,
                    i / 32.0F, MODE_STAR_SPARK, 255, (int) (a * 255.0F));
        }
        float pulse = 0.82F + 0.18F * Mth.sin(t * 4.5F);
        billboardQuad(pose, addBuf, p0, billRight, billUp, 0.12F * pulse, 0.05F, MODE_STAR_SPARK, 255, 165);
        source.endBatch(MIST_ADDITIVE);
    }

    /**
     * Renders Tudi Gong summoning & submerging VFX strictly one RenderType at a time:
     * 1) SUMMON_SEAL (24-mountain Bagua ground seal with radial unfurl & shockwave),
     * 2) MIST_TRANSLUCENT (ground cloud cushions + 2 nested 3D flared revolution vortex smoke shells),
     * 3) MIST_ADDITIVE (2 coiling liquid-gold 3D dragon-qi tubes + 40 rising/sinking star sparks).
     */
    public static void vortex(PoseStack poseStack, MultiBufferSource source, float visible, boolean sinking, float gameTime,
                              float alpha) {
        if (TDGShaders.spiritMist() == null || !ClientPreferences.MIST.get()) {
            return;
        }
        float sealReveal = Mth.clamp(visible / 0.34F, 0.0F, 1.0F);
        float shockPhase = Mth.clamp((visible - 0.08F) / 0.65F, 0.0F, 1.0F);
        float vortexPower = Mth.sin(visible * Mth.PI);

        PoseStack.Pose pose = poseStack.last();
        Matrix4f matrix = pose.pose();
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vector3f camLeft = camera.getLeftVector();
        Vector3f camUp = camera.getUpVector();
        Vec3 billRight = new Vec3(-camLeft.x(), -camLeft.y(), -camLeft.z());
        Vec3 billUp = new Vec3(camUp.x(), camUp.y(), camUp.z());

        float spinDir = sinking ? -1.0F : 1.0F;
        int dirByte = sinking ? 255 : 0;
        float t = gameTime * 0.05F;

        // Pass 1: Ground Bagua & 24-Mountain Compass Seal
        if (TDGShaders.summonSeal() != null) {
            VertexConsumer sealBuf = source.getBuffer(SUMMON_SEAL);
            emitSealQuad(matrix, sealBuf, 2.05F, 0.03F, sealReveal, dirByte, shockPhase, alpha);
        }

        // Pass 2: Ground cloud cushions + 2 nested 3D flared revolution vortex smoke shells
        VertexConsumer mistBuf = source.getBuffer(MIST_TRANSLUCENT);
        int cloudCount = 10;
        for (int i = 0; i < cloudCount; i++) {
            double ang = (i / (double) cloudCount) * Mth.TWO_PI + t * 0.72 * spinDir;
            double expand = 0.42 + vortexPower * 1.10 + (i % 3) * 0.14;
            double cy = 0.18 + vortexPower * 0.22 + (i % 2) * 0.08;
            float halfSize = 0.46F + vortexPower * 0.30F;
            float cAlpha = (0.24F + vortexPower * 0.54F) * alpha;
            billboardQuad(pose, mistBuf, new Vec3(Math.cos(ang) * expand, cy, Math.sin(ang) * expand),
                    billRight, billUp, halfSize, i / (float) cloudCount, MODE_CLOUD_PUFF, 192, (int) (cAlpha * 255.0F));
        }
        float hOuter = 1.35F + vortexPower * 1.65F;
        float opOuter = (0.22F + vortexPower * 0.68F) * alpha;
        pushVortexShell(pose, mistBuf, 0.54F + vortexPower * 0.22F, 1.05F + vortexPower * 0.52F,
                hOuter, 28, 14, 0.19F, dirByte, (int) (opOuter * 255.0F), t);
        pushVortexShell(pose, mistBuf, 0.38F + vortexPower * 0.12F, 0.74F + vortexPower * 0.36F,
                hOuter * 0.90F, 24, 12, 0.63F, dirByte, (int) (opOuter * 0.82F * 255.0F), t);

        // Pass 3: 2 coiling liquid-gold 3D dragon-qi tubes + 40 ascending/sinking 4-point star sparks
        VertexConsumer addBuf = source.getBuffer(MIST_ADDITIVE);
        int segs = 60;
        Vec3[] pts = new Vec3[segs + 1];
        float[] rads = new float[segs + 1];
        for (int h = 0; h < 2; h++) {
            double baseA = h * Math.PI + 0.5;
            for (int i = 0; i <= segs; i++) {
                float u = i / (float) segs;
                double ang = baseA + (u * 10.6 + t * 2.6) * spinDir;
                double rad = 0.44 + u * 0.94 + Math.sin(u * Mth.TWO_PI) * 0.06;
                double y = 0.06 + u * 2.95;
                pts[i] = new Vec3(Math.cos(ang) * rad, y, Math.sin(ang) * rad);
                rads[i] = 0.016F + Mth.sin(u * Mth.PI) * 0.036F;
            }
            int op = (int) (Mth.clamp(0.28F + vortexPower * 0.86F, 0.0F, 1.0F) * alpha * 255.0F);
            pushTube(pose, addBuf, pts, rads, 8, 0.62F + h * 0.29F, MODE_GOLD_TUBE, 0, op);
        }
        int sparkCount = 40;
        for (int i = 0; i < sparkCount; i++) {
            float raw = Mth.frac(i / (float) sparkCount + t * (0.22F + (i % 4) * 0.05F));
            float u = sinking ? (1.0F - raw) : raw;
            double ang = i * 2.399 + t * (1.2 + (i % 3) * 0.4) * spinDir;
            double rad = 0.38 + (i % 7) * 0.18 * (0.65 + u * 0.6);
            double y = 0.08 + u * 3.05;
            float a = Mth.sin(u * Mth.PI) * (0.35F + vortexPower * 0.65F) * alpha;
            float halfSize = 0.040F + (i % 4) * 0.015F;
            billboardQuad(pose, addBuf, new Vec3(Math.cos(ang) * rad, y, Math.sin(ang) * rad),
                    billRight, billUp, halfSize, i / (float) sparkCount, MODE_STAR_SPARK, 255, (int) (a * 255.0F));
        }
    }

    /**
     * Renders a serene auspicious white-gold cloud cushion, faint seal, and delicate 3D golden qi helix
     * beneath Tudi Gong while hovering in idle/conversation state.
     */
    public static void idleCloud(PoseStack poseStack, MultiBufferSource source, float gameTime, float alpha) {
        if (TDGShaders.spiritMist() == null || !ClientPreferences.MIST.get()) {
            return;
        }
        PoseStack.Pose pose = poseStack.last();
        Matrix4f matrix = pose.pose();
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vector3f camLeft = camera.getLeftVector();
        Vector3f camUp = camera.getUpVector();
        Vec3 billRight = new Vec3(-camLeft.x(), -camLeft.y(), -camLeft.z());
        Vec3 billUp = new Vec3(camUp.x(), camUp.y(), camUp.z());

        float t = gameTime * 0.05F;

        // Pass 1: Faint ambient ground seal
        if (TDGShaders.summonSeal() != null) {
            VertexConsumer sealBuf = source.getBuffer(SUMMON_SEAL);
            emitSealQuad(matrix, sealBuf, 1.55F, 0.03F, 0.56F, 0, 1.0F, 0.30F * alpha);
        }

        // Pass 2: Soft orbiting cloud cushions + gentle outer mist veil
        VertexConsumer mistBuf = source.getBuffer(MIST_TRANSLUCENT);
        int cloudCount = 6;
        for (int i = 0; i < cloudCount; i++) {
            double ang = (i / (double) cloudCount) * Mth.TWO_PI + t * 0.35;
            double rad = 0.52 + 0.09 * Math.sin(t * 1.6 + i);
            double cy = 0.20 + 0.05 * Math.sin(t * 2.0 + i);
            billboardQuad(pose, mistBuf, new Vec3(Math.cos(ang) * rad, cy, Math.sin(ang) * rad),
                    billRight, billUp, 0.40F, i / (float) cloudCount, MODE_CLOUD_PUFF, 192, (int) (98 * alpha));
        }
        pushVortexShell(pose, mistBuf, 0.58F, 0.88F, 1.55F, 24, 12, 0.19F, 0, (int) (82 * alpha), t);

        // Pass 3: Delicate 3D coiling golden qi helix + gentle floating gold sparks
        VertexConsumer addBuf = source.getBuffer(MIST_ADDITIVE);
        int segs = 48;
        Vec3[] pts = new Vec3[segs + 1];
        float[] rads = new float[segs + 1];
        for (int i = 0; i <= segs; i++) {
            float u = i / (float) segs;
            double ang = 0.5 + u * 10.6 + t * 2.2;
            double rad = 0.56 + Math.sin(u * Math.PI) * 0.22;
            double y = 0.08 + u * 1.50;
            pts[i] = new Vec3(Math.cos(ang) * rad, y, Math.sin(ang) * rad);
            rads[i] = 0.015F + Mth.sin(u * Mth.PI) * 0.030F;
        }
        pushTube(pose, addBuf, pts, rads, 8, 0.62F, MODE_GOLD_TUBE, 0, (int) (132 * alpha));

        int sparks = 18;
        for (int i = 0; i < sparks; i++) {
            float u = Mth.frac(i / (float) sparks + t * (0.20F + (i % 4) * 0.04F));
            double ang = i * 2.399 + t * (1.1 + (i % 3) * 0.35);
            double rad = 0.36 + (i % 6) * 0.14 * (0.65 + u * 0.55);
            double y = 0.10 + u * 2.0;
            float a = Mth.sin(u * Mth.PI) * 0.60F * alpha;
            float halfSize = 0.036F + (i % 3) * 0.014F;
            billboardQuad(pose, addBuf, new Vec3(Math.cos(ang) * rad, y, Math.sin(ang) * rad),
                    billRight, billUp, halfSize, i / (float) sparks, MODE_STAR_SPARK, 255, (int) (a * 255.0F));
        }
    }

    /**
     * Renders a luminous white-gold swirling spirit orb (used by XianQiEntity if spawned).
     */
    public static void orb(PoseStack poseStack, MultiBufferSource source, float gameTime) {
        if (TDGShaders.spiritMist() == null || !ClientPreferences.MIST.get()) {
            return;
        }
        PoseStack.Pose pose = poseStack.last();
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vector3f camLeft = camera.getLeftVector();
        Vector3f camUp = camera.getUpVector();
        Vec3 billRight = new Vec3(-camLeft.x(), -camLeft.y(), -camLeft.z());
        Vec3 billUp = new Vec3(camUp.x(), camUp.y(), camUp.z());

        float t = gameTime * 0.05F;
        Vec3 center = new Vec3(0.0, 0.5, 0.0);

        // Pass 1: Translucent outer mist
        VertexConsumer mistBuf = source.getBuffer(MIST_TRANSLUCENT);
        billboardQuad(pose, mistBuf, center, billRight, billUp, 0.42F, 0.15F, MODE_CLOUD_PUFF, 180, 165);

        // Pass 2: Additive star core + 2 smooth 3D golden filament loops
        VertexConsumer addBuf = source.getBuffer(MIST_ADDITIVE);
        billboardQuad(pose, addBuf, center, billRight, billUp, 0.26F, 0.62F, MODE_STAR_SPARK, 255, 220);
        int segs = 28;
        Vec3[] pts = new Vec3[segs + 1];
        float[] rads = new float[segs + 1];
        for (int s = 0; s < 2; s++) {
            for (int i = 0; i <= segs; i++) {
                float u = i / (float) segs;
                double ang = u * Mth.TWO_PI * 1.4 + t * 2.2 + s * Math.PI;
                double rad = 0.22 + 0.18 * Math.sin(u * Math.PI);
                pts[i] = new Vec3(Math.cos(ang) * rad, 0.5 + (u - 0.5) * 0.45, Math.sin(ang) * rad);
                rads[i] = 0.015F + Mth.sin(u * Mth.PI) * 0.022F;
            }
            pushTube(pose, addBuf, pts, rads, 8, s * 0.41F + 0.12F, MODE_GOLD_TUBE, 0, 195);
        }
    }

    private static void emitSealQuad(Matrix4f matrix, VertexConsumer sink, float radius, float y,
                                     float reveal, int dirByte, float shockPhase, float opacity) {
        int r = Mth.clamp((int) (reveal * 255.0F), 0, 255);
        int b = Mth.clamp((int) (shockPhase * 255.0F), 0, 255);
        int a = Mth.clamp((int) (opacity * 255.0F), 0, 255);
        sink.addVertex(matrix, -radius, y, -radius).setUv(0.0F, 0.0F).setColor(r, dirByte, b, a);
        sink.addVertex(matrix, -radius, y, radius).setUv(0.0F, 1.0F).setColor(r, dirByte, b, a);
        sink.addVertex(matrix, radius, y, radius).setUv(1.0F, 1.0F).setColor(r, dirByte, b, a);
        sink.addVertex(matrix, radius, y, -radius).setUv(1.0F, 0.0F).setColor(r, dirByte, b, a);
    }

    /**
     * Singularity-free 3D volumetric tube using Rotation-Minimizing (Bishop) Parallel Transport Frame.
     * Camera-independent geometry prevents head-on bowtie spikes and turning-point kinks from every angle.
     */
    private static void pushTube(PoseStack.Pose pose, VertexConsumer sink, Vec3[] points, float[] radii,
                                 int radialSegs, float seed, int modeByte, int extraByte, int alphaByte) {
        int n = points.length;
        if (n < 2 || alphaByte <= 1) {
            return;
        }
        int rByte = Mth.clamp((int) (seed * 255.0F), 0, 255);
        int aByte = Mth.clamp(alphaByte, 0, 255);

        double[] tx = new double[n];
        double[] ty = new double[n];
        double[] tz = new double[n];
        for (int i = 0; i < n; i++) {
            Vec3 prev = points[Math.max(0, i - 1)];
            Vec3 next = points[Math.min(n - 1, i + 1)];
            double dx = next.x - prev.x;
            double dy = next.y - prev.y;
            double dz = next.z - prev.z;
            double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len < 1e-6) {
                tx[i] = 0.0;
                ty[i] = 1.0;
                tz[i] = 0.0;
            } else {
                tx[i] = dx / len;
                ty[i] = dy / len;
                tz[i] = dz / len;
            }
        }

        double refX = Math.abs(ty[0]) > 0.9 ? 1.0 : 0.0;
        double refY = Math.abs(ty[0]) > 0.9 ? 0.0 : 1.0;
        double refZ = 0.0;
        double nx = ty[0] * refZ - tz[0] * refY;
        double ny = tz[0] * refX - tx[0] * refZ;
        double nz = tx[0] * refY - ty[0] * refX;
        double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nl < 1e-6) {
            nx = 1.0;
            ny = 0.0;
            nz = 0.0;
        } else {
            nx /= nl;
            ny /= nl;
            nz /= nl;
        }

        int ringStride = radialSegs + 1;
        float[] px = new float[n * ringStride];
        float[] py = new float[n * ringStride];
        float[] pz = new float[n * ringStride];
        float[] rnx = new float[n * ringStride];
        float[] rny = new float[n * ringStride];
        float[] rnz = new float[n * ringStride];

        for (int i = 0; i < n; i++) {
            if (i > 0) {
                double dot = nx * tx[i] + ny * ty[i] + nz * tz[i];
                nx -= tx[i] * dot;
                ny -= ty[i] * dot;
                nz -= tz[i] * dot;
                nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (nl > 1e-6) {
                    nx /= nl;
                    ny /= nl;
                    nz /= nl;
                }
            }
            double bx = ty[i] * nz - tz[i] * ny;
            double by = tz[i] * nx - tx[i] * nz;
            double bz = tx[i] * ny - ty[i] * nx;

            Vec3 c = points[i];
            float rad = radii[i];
            int base = i * ringStride;
            for (int j = 0; j <= radialSegs; j++) {
                double ang = (j / (double) radialSegs) * Mth.TWO_PI;
                double ca = Math.cos(ang);
                double sa = Math.sin(ang);
                double vnx = nx * ca + bx * sa;
                double vny = ny * ca + by * sa;
                double vnz = nz * ca + bz * sa;
                int idx = base + j;
                px[idx] = (float) (c.x + vnx * rad);
                py[idx] = (float) (c.y + vny * rad);
                pz[idx] = (float) (c.z + vnz * rad);
                rnx[idx] = (float) vnx;
                rny[idx] = (float) vny;
                rnz[idx] = (float) vnz;
            }
        }

        for (int i = 0; i < n - 1; i++) {
            float u0 = i / (float) (n - 1);
            float u1 = (i + 1) / (float) (n - 1);
            int row0 = i * ringStride;
            int row1 = (i + 1) * ringStride;
            for (int j = 0; j < radialSegs; j++) {
                float v0 = j / (float) radialSegs;
                float v1 = (j + 1) / (float) radialSegs;
                int i00 = row0 + j;
                int i10 = row1 + j;
                int i11 = row1 + j + 1;
                int i01 = row0 + j + 1;
                vertex(pose, sink, px[i00], py[i00], pz[i00], rnx[i00], rny[i00], rnz[i00], u0, v0, rByte, modeByte, extraByte, aByte);
                vertex(pose, sink, px[i10], py[i10], pz[i10], rnx[i10], rny[i10], rnz[i10], u1, v0, rByte, modeByte, extraByte, aByte);
                vertex(pose, sink, px[i11], py[i11], pz[i11], rnx[i11], rny[i11], rnz[i11], u1, v1, rByte, modeByte, extraByte, aByte);
                vertex(pose, sink, px[i01], py[i01], pz[i01], rnx[i01], rny[i01], rnz[i01], u0, v1, rByte, modeByte, extraByte, aByte);
            }
        }
    }

    /**
     * 3D flared revolution vortex smoke shell with analytic outward normals for smooth 360-degree Fresnel fade.
     */
    private static void pushVortexShell(PoseStack.Pose pose, VertexConsumer sink, float baseR, float topR,
                                        float height, int radialSegs, int heightSegs, float seed,
                                        int dirByte, int alphaByte, float t) {
        if (alphaByte <= 1 || height <= 0.05F) {
            return;
        }
        int rByte = Mth.clamp((int) (seed * 255.0F), 0, 255);
        int aByte = Mth.clamp(alphaByte, 0, 255);
        float dr = (topR - baseR) / Math.max(0.01F, height);
        int ringStride = radialSegs + 1;
        int rows = heightSegs + 1;

        float[] px = new float[rows * ringStride];
        float[] py = new float[rows * ringStride];
        float[] pz = new float[rows * ringStride];
        float[] rnx = new float[rows * ringStride];
        float[] rny = new float[rows * ringStride];
        float[] rnz = new float[rows * ringStride];

        for (int i = 0; i <= heightSegs; i++) {
            float u = i / (float) heightSegs;
            float y = 0.04F + u * height;
            float flare = baseR + (topR - baseR) * (float) Math.pow(u, 1.15)
                    + Mth.sin(u * Mth.TWO_PI - t * 1.4F) * 0.07F * u;
            int base = i * ringStride;
            for (int j = 0; j <= radialSegs; j++) {
                double ang = (j / (double) radialSegs) * Mth.TWO_PI;
                float ca = (float) Math.cos(ang);
                float sa = (float) Math.sin(ang);
                float nl = Mth.sqrt(ca * ca + dr * dr + sa * sa);
                int idx = base + j;
                px[idx] = ca * flare;
                py[idx] = y;
                pz[idx] = sa * flare;
                rnx[idx] = ca / nl;
                rny[idx] = -dr / nl;
                rnz[idx] = sa / nl;
            }
        }

        for (int i = 0; i < heightSegs; i++) {
            float u0 = i / (float) heightSegs;
            float u1 = (i + 1) / (float) heightSegs;
            int row0 = i * ringStride;
            int row1 = (i + 1) * ringStride;
            for (int j = 0; j < radialSegs; j++) {
                float v0 = j / (float) radialSegs;
                float v1 = (j + 1) / (float) radialSegs;
                int i00 = row0 + j;
                int i10 = row1 + j;
                int i11 = row1 + j + 1;
                int i01 = row0 + j + 1;
                vertex(pose, sink, px[i00], py[i00], pz[i00], rnx[i00], rny[i00], rnz[i00], u0, v0, rByte, MODE_VORTEX_SHELL, dirByte, aByte);
                vertex(pose, sink, px[i10], py[i10], pz[i10], rnx[i10], rny[i10], rnz[i10], u1, v0, rByte, MODE_VORTEX_SHELL, dirByte, aByte);
                vertex(pose, sink, px[i11], py[i11], pz[i11], rnx[i11], rny[i11], rnz[i11], u1, v1, rByte, MODE_VORTEX_SHELL, dirByte, aByte);
                vertex(pose, sink, px[i01], py[i01], pz[i01], rnx[i01], rny[i01], rnz[i01], u0, v1, rByte, MODE_VORTEX_SHELL, dirByte, aByte);
            }
        }
    }

    private static Vec3 cubicBezier(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, float t) {
        float inv = 1.0F - t;
        double b0 = inv * inv * inv;
        double b1 = 3.0 * inv * inv * t;
        double b2 = 3.0 * inv * t * t;
        double b3 = t * t * t;
        return new Vec3(
                p0.x * b0 + p1.x * b1 + p2.x * b2 + p3.x * b3,
                p0.y * b0 + p1.y * b1 + p2.y * b2 + p3.y * b3,
                p0.z * b0 + p1.z * b1 + p2.z * b2 + p3.z * b3
        );
    }

    private static void billboardQuad(PoseStack.Pose pose, VertexConsumer sink, Vec3 center, Vec3 right, Vec3 up,
                                      float radius, float seed, int modeByte, int extraByte, int alpha) {
        int r = Mth.clamp((int) (seed * 255.0F), 0, 255);
        int al = Mth.clamp(alpha, 0, 255);
        if (al <= 1) {
            return;
        }
        Vec3 rx = right.scale(radius);
        Vec3 uy = up.scale(radius);
        Vec3 p0 = center.subtract(rx).subtract(uy);
        Vec3 p1 = center.subtract(rx).add(uy);
        Vec3 p2 = center.add(rx).add(uy);
        Vec3 p3 = center.add(rx).subtract(uy);
        vertex(pose, sink, (float) p0.x, (float) p0.y, (float) p0.z, 0.0F, 1.0F, 0.0F, 0.0F, 0.0F, r, modeByte, extraByte, al);
        vertex(pose, sink, (float) p1.x, (float) p1.y, (float) p1.z, 0.0F, 1.0F, 0.0F, 0.0F, 1.0F, r, modeByte, extraByte, al);
        vertex(pose, sink, (float) p2.x, (float) p2.y, (float) p2.z, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, r, modeByte, extraByte, al);
        vertex(pose, sink, (float) p3.x, (float) p3.y, (float) p3.z, 0.0F, 1.0F, 0.0F, 1.0F, 0.0F, r, modeByte, extraByte, al);
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer sink, float x, float y, float z,
                               float nx, float ny, float nz, float u, float v, int r, int g, int b, int a) {
        sink.addVertex(pose, x, y, z)
                .setUv(u, v)
                .setColor(r, g, b, a)
                .setNormal(pose, nx, ny, nz);
    }
}
