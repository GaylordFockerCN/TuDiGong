package com.p1nero.tudigong.client.preview;

import com.mojang.blaze3d.vertex.VertexConsumer;

/**
 * Translates chunk-local liquid coordinates emitted by {@code BlockRenderDispatcher.renderLiquid}
 * into full preview-local block coordinates, matching Just Enough Structures' {@code OffsetConsumer}.
 */
public final class OffsetVertexConsumer implements VertexConsumer {
    private final VertexConsumer delegate;
    private float ox;
    private float oy;
    private float oz;

    public OffsetVertexConsumer(VertexConsumer delegate) {
        this.delegate = delegate;
    }

    public OffsetVertexConsumer at(int x, int y, int z) {
        this.ox = x - (x & 15);
        this.oy = y - (y & 15);
        this.oz = z - (z & 15);
        return this;
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        this.delegate.addVertex(x + this.ox, y + this.oy, z + this.oz);
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        this.delegate.setColor(red, green, blue, alpha);
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        this.delegate.setUv(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        this.delegate.setUv1(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        this.delegate.setUv2(u, v);
        return this;
    }

    @Override
    public VertexConsumer setNormal(float normalX, float normalY, float normalZ) {
        this.delegate.setNormal(normalX, normalY, normalZ);
        return this;
    }
}
