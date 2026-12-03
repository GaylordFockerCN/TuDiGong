package com.p1nero.tudigong.client.preview;

import com.p1nero.tudigong.network.packet.client.PreviewData;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Detached {@link BlockAndTintGetter} over a {@link PreviewData} snapshot, supporting real biome
 * foliage/grass/water tinting, vanilla cardinal shading, Y-layer slicing, and block-entity rendering.
 */
public final class PreviewBlockView implements BlockAndTintGetter {
    private final Vec3i size;
    private final int blockCount;
    private final BlockState[] palette;
    private final PreviewBlockGrid grid;
    private final LevelLightEngine lightEngine;
    private final Map<BlockPos, BlockEntity> blockEntities = new HashMap<>();
    private final float[] fitPoints;
    private Holder<Biome> biome;
    private int sliceY;

    public PreviewBlockView(PreviewData data, @Nullable ClientLevel clientLevel) {
        this.size = new Vec3i(data.width(), data.height(), data.depth());
        this.sliceY = this.size.getY();
        this.palette = data.resolvePalette();
        PreviewData.DecodedBlocks decoded = data.decodeBlocks();
        this.blockCount = decoded.positions().length;
        this.grid = new PreviewBlockGrid(this.size, decoded.positions(), decoded.states());
        this.lightEngine = new LevelLightEngine(new LightChunkGetter() {
            @Override
            public net.minecraft.world.level.chunk.LightChunk getChunkForLighting(int x, int z) {
                return null;
            }

            @Override
            public PreviewBlockView getLevel() {
                return PreviewBlockView.this;
            }
        }, false, false);
        this.fitPoints = findFitPoints(decoded.positions(), this.size);

        if (clientLevel != null) {
            var biomeReg = clientLevel.registryAccess().registryOrThrow(Registries.BIOME);
            this.biome = biomeReg.getHolder(ResourceKey.create(Registries.BIOME, data.biomeId()))
                    .or(() -> biomeReg.getHolder(Biomes.PLAINS))
                    .orElse(null);

            for (CompoundTag tag : data.blockEntities()) {
                if (!tag.contains("x", Tag.TAG_INT) || !tag.contains("y", Tag.TAG_INT) || !tag.contains("z", Tag.TAG_INT)) {
                    continue;
                }
                BlockPos pos = new BlockPos(tag.getInt("x"), tag.getInt("y"), tag.getInt("z"));
                if (!contains(pos.getX(), pos.getY(), pos.getZ())) {
                    continue;
                }
                BlockState state = rawState(pos.getX(), pos.getY(), pos.getZ());
                ResourceLocation id = ResourceLocation.tryParse(tag.getString("id"));
                if (!state.hasBlockEntity() || id == null
                        || BuiltInRegistries.BLOCK_ENTITY_TYPE.getOptional(id).filter(type -> type.isValid(state)).isEmpty()) {
                    continue;
                }
                try {
                    BlockEntity be = BlockEntity.loadStatic(pos, state, tag, clientLevel.registryAccess());
                    if (be != null) {
                        be.setLevel(clientLevel);
                        this.blockEntities.put(pos, be);
                    }
                } catch (RuntimeException ignored) {
                }
            }
        }
    }

    public Vec3i size() {
        return this.size;
    }

    public int blockCount() {
        return this.blockCount;
    }

    public int sliceY() {
        return this.sliceY;
    }

    public void setSliceY(int sliceY) {
        this.sliceY = Math.max(1, Math.min(this.size.getY(), sliceY));
    }

    public Map<BlockPos, BlockEntity> blockEntities() {
        return this.blockEntities;
    }

    public float[] fitPoints() {
        return this.fitPoints;
    }

    public boolean contains(int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < this.size.getX() && y < this.size.getY() && z < this.size.getZ();
    }

    int nextX(int x, int y, int z) {
        return this.grid.nextX(x, y, z);
    }

    public BlockState rawState(int x, int y, int z) {
        if (!contains(x, y, z)) {
            return Blocks.AIR.defaultBlockState();
        }
        int idx = this.grid.get(x, y, z);
        return (idx >= 0 && idx < this.palette.length) ? this.palette[idx] : Blocks.AIR.defaultBlockState();
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        if (pos.getY() >= this.sliceY) {
            return Blocks.AIR.defaultBlockState();
        }
        return rawState(pos.getX(), pos.getY(), pos.getZ());
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    @Nullable
    public BlockEntity getBlockEntity(BlockPos pos) {
        return pos.getY() >= this.sliceY ? null : this.blockEntities.get(pos);
    }

    @Override
    public float getShade(Direction direction, boolean shade) {
        if (!shade) {
            return 1.0F;
        }
        return switch (direction) {
            case DOWN -> 0.5F;
            case UP -> 1.0F;
            case NORTH, SOUTH -> 0.8F;
            case WEST, EAST -> 0.6F;
        };
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return this.lightEngine;
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        return 15;
    }

    @Override
    public int getRawBrightness(BlockPos pos, int darkening) {
        return 15;
    }

    @Override
    public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        return this.biome == null ? 0xFFFFFF : resolver.getColor(this.biome.value(), pos.getX(), pos.getZ());
    }

    @Override
    public int getHeight() {
        return this.size.getY();
    }

    @Override
    public int getMinBuildHeight() {
        return 0;
    }

    private static float[] findFitPoints(int[] packedPositions, Vec3i size) {
        int tilesZ = (size.getZ() + 7) / 8;
        int tiles = ((size.getX() + 7) / 8) * tilesZ;
        int[] minX = new int[tiles], minY = new int[tiles], minZ = new int[tiles];
        int[] maxX = new int[tiles], maxY = new int[tiles], maxZ = new int[tiles];
        Arrays.fill(minY, Integer.MAX_VALUE);
        for (int packed : packedPositions) {
            int x = PreviewData.unpackX(packed), y = PreviewData.unpackY(packed), z = PreviewData.unpackZ(packed);
            int tile = (x / 8) * tilesZ + z / 8;
            if (minY[tile] == Integer.MAX_VALUE) {
                minX[tile] = x;
                minZ[tile] = z;
            }
            minX[tile] = Math.min(minX[tile], x);
            minY[tile] = Math.min(minY[tile], y);
            minZ[tile] = Math.min(minZ[tile], z);
            maxX[tile] = Math.max(maxX[tile], x + 1);
            maxY[tile] = Math.max(maxY[tile], y + 1);
            maxZ[tile] = Math.max(maxZ[tile], z + 1);
        }
        float[] points = new float[tiles * 8 * 3];
        int index = 0;
        for (int tile = 0; tile < tiles; tile++) {
            if (minY[tile] == Integer.MAX_VALUE) continue;
            for (int corner = 0; corner < 8; corner++) {
                points[index++] = (corner & 1) == 0 ? minX[tile] : maxX[tile];
                points[index++] = (corner & 2) == 0 ? minY[tile] : maxY[tile];
                points[index++] = (corner & 4) == 0 ? minZ[tile] : maxZ[tile];
            }
        }
        return Arrays.copyOf(points, index);
    }
}
