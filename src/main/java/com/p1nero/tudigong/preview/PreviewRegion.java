package com.p1nero.tudigong.preview;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CancellationException;

final class PreviewRegion extends WorldGenRegion {
    private static final int MAX_WRITES = 750_000;
    private static final int MAX_CHUNKS = 512;

    private final Runnable check;
    private int writes;
    private final Map<Long, ProtoChunk> chunks = new HashMap<>();
    private final Holder<Biome> biome;
    private final BoundingBox bounds;
    private final int ground;
    private final ProtoChunk outside;
    private final boolean trackWrites;
    private final Long2ObjectOpenHashMap<BlockState> written = new Long2ObjectOpenHashMap<>();

    PreviewRegion(ServerLevel level, ChunkPos center, Holder<Biome> biome, BoundingBox bounds, int ground, boolean trackWrites, Runnable check) {
        super(level, StaticCache2D.create(center.x, center.z, 0, (x, z) -> null),
                ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES), empty(level, center));
        this.biome = biome;
        this.bounds = bounds;
        this.ground = ground;
        this.trackWrites = trackWrites;
        this.check = check;
        this.outside = empty(level, center);
    }

    private static ProtoChunk empty(ServerLevel level, ChunkPos pos) {
        return new ProtoChunk(pos, UpgradeData.EMPTY, level, level.registryAccess().registryOrThrow(Registries.BIOME), null);
    }

    Long2ObjectOpenHashMap<BlockState> writtenBlocks() {
        return written;
    }

    @Override
    public boolean hasChunk(int x, int z) {
        return bounds.intersects(x << 4, z << 4, (x << 4) + 15, (z << 4) + 15);
    }

    @Override
    public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean create) {
        if (!hasChunk(x, z)) {
            return outside;
        }
        return chunks.computeIfAbsent(ChunkPos.asLong(x, z), ignored -> {
            if (chunks.size() >= MAX_CHUNKS) {
                throw new CancellationException("Preview chunk limit exceeded");
            }
            return empty(getLevel(), new ChunkPos(x, z));
        });
    }

    @Override
    public Holder<Biome> getNoiseBiome(int x, int y, int z) {
        return biome;
    }

    @Override
    public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) {
        return biome;
    }

    @Override
    public boolean ensureCanWrite(BlockPos pos) {
        return bounds.isInside(pos) && !isOutsideBuildHeight(pos);
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int flags, int recursion) {
        if (++writes > MAX_WRITES) {
            throw new CancellationException("Preview write limit exceeded");
        }
        if ((writes & 1023) == 0) {
            check.run();
        }
        if (!ensureCanWrite(pos)) {
            return false;
        }
        ChunkAccess chunk = getChunk(pos);
        chunk.setBlockState(pos, state, false);
        chunk.removeBlockEntity(pos);
        if (state.getBlock() instanceof EntityBlock entityBlock) {
            try {
                BlockEntity be = entityBlock.newBlockEntity(pos, state);
                if (be != null) {
                    chunk.setBlockEntity(be);
                }
            } catch (RuntimeException ignored) {
            }
        }
        if (trackWrites) {
            long key = pos.asLong();
            if (state.isAir()) {
                written.remove(key);
            } else {
                written.put(key, state);
            }
        }
        return true;
    }

    @Nullable
    public BlockEntity getCapturedBlockEntity(BlockPos pos) {
        if (!ensureCanWrite(pos)) {
            return null;
        }
        return getChunk(pos).getBlockEntity(pos);
    }

    @Override
    public int getHeight(Heightmap.Types type, int x, int z) {
        return Math.max(ground, super.getHeight(type, x, z));
    }

    @Override
    public boolean destroyBlock(BlockPos pos, boolean drops, Entity entity, int depth) {
        return setBlock(pos, Blocks.AIR.defaultBlockState(), 0, depth);
    }

    @Override
    public boolean addFreshEntity(Entity entity) {
        return false;
    }

    @Override
    public boolean isOldChunkAround(ChunkPos pos, int range) {
        return false;
    }
}
