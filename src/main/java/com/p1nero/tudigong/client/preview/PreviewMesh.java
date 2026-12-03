package com.p1nero.tudigong.client.preview;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Incremental preview meshes, with a separate boundary layer for the active Y slice. */
public final class PreviewMesh implements AutoCloseable {
    private final PreviewBlockView view;
    private final Map<RenderType, ByteBufferBuilder> builders = new HashMap<>();
    private final List<List<Piece>> layers = new ArrayList<>();
    private final List<Piece> current = new ArrayList<>();
    private final List<Piece> cap = new ArrayList<>();
    private final Set<BlockState> failedStates = new HashSet<>();
    private final Map<VertexBuffer, MeshData.SortState> translucent = new HashMap<>();
    private final ArrayDeque<VertexBuffer> pendingSort = new ArrayDeque<>();
    private final Vector3f sortedFrom = new Vector3f(Float.NaN, 0.0F, 0.0F);
    private ByteBufferBuilder sortBuffer;
    private int nextRow;
    private int capY = -1;
    private int nextCapRow;
    private int lastDrawnSlice = -1;
    private boolean closed;

    private record Piece(int lastRow, Vector3f center, Map<RenderType, VertexBuffer> buffers) {
    }

    public PreviewMesh(PreviewBlockView view) {
        this.view = view;
    }

    public boolean building() {
        return !this.closed && (this.layers.size() < this.view.size().getY()
                || (wantsCap() && (this.capY != this.view.sliceY() - 1 || this.nextCapRow < this.view.size().getZ())));
    }

    public float progress() {
        int totalY = this.view.size().getY();
        if (totalY <= 0) {
            return 1.0F;
        }
        if (this.layers.size() == totalY && wantsCap()) {
            return this.capY == this.view.sliceY() - 1 ? this.nextCapRow / (float) this.view.size().getZ() : 0.0F;
        }
        return (this.layers.size() + (float) this.nextRow / Math.max(1, this.view.size().getZ())) / totalY;
    }

    private boolean wantsCap() {
        int slice = this.view.sliceY();
        return slice > 0 && slice < this.view.size().getY() && slice <= this.layers.size();
    }

    public void buildSome(long budgetNanos, Vector3f eye) {
        if (this.closed) {
            return;
        }
        long deadline = System.nanoTime() + budgetNanos;
        int slice = this.view.sliceY();
        if (this.capY >= 0 && (!wantsCap() || this.capY != slice - 1)) {
            closeCap();
        }
        if (wantsCap() && this.nextCapRow < this.view.size().getZ()) {
            this.capY = slice - 1;
            Piece piece = tesselate(this.capY, this.nextCapRow, deadline, eye);
            if (!piece.buffers().isEmpty()) this.cap.add(piece);
            this.nextCapRow = piece.lastRow();
        }
        this.view.setSliceY(this.view.size().getY());
        try {
            while (this.layers.size() < this.view.size().getY() && System.nanoTime() < deadline) {
                Piece piece = tesselate(this.layers.size(), this.nextRow, deadline, eye);
                if (!piece.buffers().isEmpty()) this.current.add(piece);
                this.nextRow = piece.lastRow();
                if (this.nextRow == this.view.size().getZ()) {
                    this.layers.add(List.copyOf(this.current));
                    this.current.clear();
                    this.nextRow = 0;
                }
            }
        } finally {
            this.view.setSliceY(slice);
        }
    }

    public void draw(Matrix4f viewMatrix, Matrix4f projection, Vector3f eye) {
        draw(viewMatrix, projection, eye, () -> {});
    }

    void draw(Matrix4f viewMatrix, Matrix4f projection, Vector3f eye, Runnable drawEntities) {
        if (this.closed) {
            return;
        }
        List<Piece> visible = new ArrayList<>();
        int slice = this.view.sliceY();
        boolean drawCap = wantsCap() && this.capY == slice - 1 && this.nextCapRow == this.view.size().getZ();
        int drawn = Math.min(slice, this.layers.size());
        for (int y = 0; y < drawn; y++) {
            visible.addAll(drawCap && y == slice - 1 ? this.cap : this.layers.get(y));
        }
        if (drawn < slice) visible.addAll(this.current);
        if (visible.isEmpty()) {
            drawEntities.run();
            return;
        }
        if (this.lastDrawnSlice != slice) {
            this.lastDrawnSlice = slice;
            this.sortedFrom.x = Float.NaN;
            this.pendingSort.clear();
        }

        Set<RenderType> types = new LinkedHashSet<>(RenderType.chunkBufferLayers());
        for (Piece piece : visible) types.addAll(piece.buffers().keySet());
        var ordered = new ArrayList<>(types);
        ordered.sort(Comparator.comparing(RenderType::sortOnUpload));
        var farthestFirst = new ArrayList<>(visible);
        farthestFirst.sort(Comparator.comparingDouble((Piece piece) -> piece.center().distanceSquared(eye)).reversed());

        try {
            resort(eye, farthestFirst);
            boolean entitiesDrawn = false;
            for (RenderType type : ordered) {
                if (!entitiesDrawn && type.sortOnUpload()) {
                    drawEntities.run();
                    entitiesDrawn = true;
                }
                List<Piece> pieces = type.sortOnUpload() ? farthestFirst : visible;
                if (pieces.stream().noneMatch(piece -> piece.buffers().containsKey(type))) continue;
                type.setupRenderState();
                try {
                    ShaderInstance shader = RenderSystem.getShader();
                    if (shader == null) continue;
                    try {
                        shader.setDefaultUniforms(type.mode(), viewMatrix, projection, Minecraft.getInstance().getWindow());
                        if (shader.CHUNK_OFFSET != null) shader.CHUNK_OFFSET.set(0.0F, 0.0F, 0.0F);
                        shader.apply();
                        for (Piece piece : pieces) {
                            VertexBuffer buffer = piece.buffers().get(type);
                            if (buffer != null) {
                                buffer.bind();
                                buffer.draw();
                            }
                        }
                    } finally {
                        shader.clear();
                    }
                } finally {
                    type.clearRenderState();
                }
            }
            if (!entitiesDrawn) drawEntities.run();
        } finally {
            VertexBuffer.unbind();
        }
    }

    private Piece tesselate(int y, int fromRow, long deadline, Vector3f eye) {
        BlockRenderDispatcher dispatcher = Minecraft.getInstance().getBlockRenderer();
        Map<RenderType, BufferBuilder> started = new HashMap<>();
        Map<RenderType, OffsetVertexConsumer> liquids = new HashMap<>();
        PoseStack pose = new PoseStack();
        RandomSource random = RandomSource.create();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int minX = this.view.size().getX(), maxX = 0;
        int z = fromRow;
        do {
            for (int x = this.view.nextX(0, y, z); x >= 0; x = this.view.nextX(x + 1, y, z)) {
                pos.set(x, y, z);
                BlockState state = this.view.getBlockState(pos);
                if (state.isAir() || this.failedStates.contains(state)) continue;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x + 1);
                RenderType activeType = null;
                try {
                    FluidState fluid = state.getFluidState();
                    if (!fluid.isEmpty()) {
                        activeType = ItemBlockRenderTypes.getRenderLayer(fluid);
                        BufferBuilder buffer = begin(started, activeType);
                        OffsetVertexConsumer offset = liquids.computeIfAbsent(activeType, ignored -> new OffsetVertexConsumer(buffer));
                        dispatcher.renderLiquid(pos, this.view, offset.at(x, y, z), state, fluid);
                        activeType = null;
                    }
                    if (state.getRenderShape() == RenderShape.MODEL) {
                        BakedModel model = dispatcher.getBlockModel(state);
                        BlockPos modelPos = pos.immutable();
                        var entity = this.view.getBlockEntity(modelPos);
                        ModelData data = model.getModelData(this.view, modelPos, state,
                                entity == null ? ModelData.EMPTY : entity.getModelData());
                        random.setSeed(state.getSeed(modelPos));
                        for (RenderType type : model.getRenderTypes(state, random, data)) {
                            activeType = type;
                            BufferBuilder builder = begin(started, type);
                            pose.pushPose();
                            pose.translate(x, y, z);
                            dispatcher.renderBatched(state, modelPos, this.view, pose, builder, true, random, data, type);
                            pose.popPose();
                        }
                    }
                } catch (RuntimeException ignored) {
                    this.failedStates.add(state);
                    pose = new PoseStack();
                    if (activeType != null) {
                        started.remove(activeType);
                        liquids.remove(activeType);
                        this.builders.remove(activeType).close();
                    }
                }
            }
            z++;
        } while (z < this.view.size().getZ() && System.nanoTime() < deadline);

        Map<RenderType, VertexBuffer> out = new HashMap<>();
        try {
            for (var entry : started.entrySet()) {
                RenderType type = entry.getKey();
                MeshData mesh;
                try {
                    mesh = entry.getValue().build();
                } catch (RuntimeException ignored) {
                    this.builders.remove(type).close();
                    continue;
                }
                if (mesh == null) continue;
                upload(type, mesh, eye, out);
            }
            return new Piece(z, new Vector3f((minX + maxX) * 0.5F, y + 0.5F, (fromRow + z) * 0.5F), out);
        } catch (RuntimeException | Error failure) {
            out.values().forEach(this::closeBuffer);
            closeBuilders();
            throw failure;
        } finally {
            VertexBuffer.unbind();
        }
    }

    private void upload(RenderType type, MeshData mesh, Vector3f eye, Map<RenderType, VertexBuffer> out) {
        VertexBuffer buffer = null;
        boolean uploadStarted = false;
        try {
            MeshData.SortState sort = type.sortOnUpload() && type.mode() == VertexFormat.Mode.QUADS
                    ? mesh.sortQuads(sortingBuffer(), VertexSorting.byDistance(eye.x(), eye.y(), eye.z())) : null;
            buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            buffer.bind();
            uploadStarted = true;
            buffer.upload(mesh);
            if (sort != null) this.translucent.put(buffer, sort);
            out.put(type, buffer);
        } catch (RuntimeException | Error failure) {
            if (!uploadStarted) mesh.close();
            if (buffer != null) closeBuffer(buffer);
            throw failure;
        }
    }

    private BufferBuilder begin(Map<RenderType, BufferBuilder> started, RenderType type) {
        return started.computeIfAbsent(type, t -> new BufferBuilder(
                this.builders.computeIfAbsent(t, ignored -> new ByteBufferBuilder(64 * 1024)), t.mode(), t.format()));
    }

    private ByteBufferBuilder sortingBuffer() {
        if (this.sortBuffer == null) this.sortBuffer = new ByteBufferBuilder(16 * 1024);
        return this.sortBuffer;
    }

    private void closeCap() {
        this.cap.forEach(this::closePiece);
        this.cap.clear();
        this.capY = -1;
        this.nextCapRow = 0;
    }

    private void resort(Vector3f eye, List<Piece> visible) {
        if (this.translucent.isEmpty()) return;
        if (this.pendingSort.isEmpty() && (!Float.isFinite(this.sortedFrom.x) || this.sortedFrom.distanceSquared(eye) > 0.25F)) {
            this.sortedFrom.set(eye);
            for (Piece piece : visible) {
                for (VertexBuffer buffer : piece.buffers().values()) {
                    if (this.translucent.containsKey(buffer)) this.pendingSort.add(buffer);
                }
            }
        }
        if (this.pendingSort.isEmpty()) return;
        long deadline = System.nanoTime() + 1_000_000L;
        VertexSorting order = VertexSorting.byDistance(this.sortedFrom.x, this.sortedFrom.y, this.sortedFrom.z);
        do {
            VertexBuffer buffer = this.pendingSort.removeFirst();
            MeshData.SortState sort = this.translucent.get(buffer);
            if (sort != null) {
                ByteBufferBuilder.Result indices = sort.buildSortedIndexBuffer(sortingBuffer(), order);
                if (indices != null) {
                    buffer.bind();
                    buffer.uploadIndexBuffer(indices);
                }
            }
        } while (!this.pendingSort.isEmpty() && System.nanoTime() < deadline);
    }

    private void closePiece(Piece piece) {
        piece.buffers().values().forEach(this::closeBuffer);
    }

    private void closeBuffer(VertexBuffer buffer) {
        this.translucent.remove(buffer);
        buffer.close();
    }

    @Override
    public void close() {
        if (this.closed) return;
        this.closed = true;
        for (List<Piece> layer : this.layers) layer.forEach(this::closePiece);
        this.layers.clear();
        this.current.forEach(this::closePiece);
        this.current.clear();
        closeCap();
        this.pendingSort.clear();
        closeBuilders();
    }

    private void closeBuilders() {
        this.builders.values().forEach(ByteBufferBuilder::close);
        this.builders.clear();
        if (this.sortBuffer != null) {
            this.sortBuffer.close();
            this.sortBuffer = null;
        }
    }
}
