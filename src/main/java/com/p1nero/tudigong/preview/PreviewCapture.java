package com.p1nero.tudigong.preview;

import com.p1nero.tudigong.network.packet.client.PreviewData;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.EndFeatures;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.biome.TheEndBiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.flat.FlatLayerInfo;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

public final class PreviewCapture {
    private static final int MAX_SPAN = PreviewData.MAX_SPAN;
    private static final int MAX_BLOCKS = PreviewData.MAX_BLOCKS;
    private static final int BIOME_DIORAMA_SIZE = 20;
    private static final int BIOME_MAX_HEIGHT = 48;

    private PreviewCapture() {
    }

    public static PreviewData capture(ServerLevel level, ResourceLocation id, boolean structure, Runnable check) {
        long seed = id.toString().hashCode() * 341873128712L + 132897987541L;
        var biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        if (!structure) {
            return biomes.getHolder(ResourceKey.create(Registries.BIOME, id))
                    .map(b -> captureBiome(level, id, b, seed, check))
                    .orElse(null);
        }
        Structure target = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(id);
        if (target == null) {
            return null;
        }
        return captureStructure(level, target, biomes, seed, check);
    }

    private static PreviewData captureStructure(ServerLevel level, Structure target,
                                                net.minecraft.core.Registry<Biome> biomes, long seed, Runnable check) {
        Holder<Biome> biome = target.biomes().stream().findFirst()
                .orElseGet(() -> biomes.getHolderOrThrow(Biomes.PLAINS));
        ResourceLocation biomeId = biome.unwrapKey().map(ResourceKey::location).orElse(PreviewData.DEFAULT_BIOME);

        FlatLevelGeneratorSettings settings = new FlatLevelGeneratorSettings(Optional.empty(), biome, List.of());
        int seaLevel = onServer(level, check, level::getSeaLevel);
        int surface = Math.clamp(seaLevel + 1, level.getMinBuildHeight(), level.getMaxBuildHeight() - 1);
        settings.getLayersInfo().add(new FlatLayerInfo(surface - level.getMinBuildHeight(), Blocks.STONE));
        settings.updateLayers();
        FlatLevelSource generator = new FlatLevelSource(settings) {
            @Override
            public int getSeaLevel() {
                return seaLevel;
            }
        };

        for (int attempt = 0; attempt < 4; attempt++) {
            check.run();
            ChunkPos pos = new ChunkPos(attempt * 3, attempt * 5);
            long attemptSeed = seed + attempt;
            // Templates are shared with the live server and may be replaced during a resource reload.
            StructureStart start = onServer(level, check, () -> target.generate(level.registryAccess(), generator,
                    generator.getBiomeSource(), level.getChunkSource().randomState(), level.getStructureManager(),
                    attemptSeed, pos, 0, level, b -> true));
            if (!start.isValid()) {
                continue;
            }
            BoundingBox bounds = start.getBoundingBox();
            if (bounds.getXSpan() > 768 || bounds.getZSpan() > 768 || start.getPieces().size() > 2048) {
                return null;
            }
            PreviewRegion region = onServer(level, check, () -> new PreviewRegion(level, pos, biome, bounds, surface, true, check));
            var manager = onServer(level, check, () -> level.structureManager().forWorldGenRegion(region));

            int placedChunks = 0;
            for (int cz = bounds.minZ() >> 4; cz <= bounds.maxZ() >> 4; cz++) {
                for (int cx = bounds.minX() >> 4; cx <= bounds.maxX() >> 4; cx++) {
                    check.run();
                    ChunkPos cp = new ChunkPos(cx, cz);
                    BoundingBox clip = new BoundingBox(cp.getMinBlockX(), level.getMinBuildHeight(), cp.getMinBlockZ(),
                            cp.getMaxBlockX(), level.getMaxBuildHeight() - 1, cp.getMaxBlockZ());
                    if (start.getPieces().stream().noneMatch(piece -> piece.getBoundingBox().intersects(clip))) {
                        continue;
                    }
                    if (++placedChunks > 512) {
                        return null;
                    }
                    // Piece callbacks can reach the backing level (e.g. to instantiate structure mobs).
                    onServer(level, check, () -> {
                        start.placeInChunk(region, manager, generator, RandomSource.create(attemptSeed ^ cp.toLong()), clip, cp);
                        return null;
                    });
                }
            }

            PreviewData data = buildStructureSnapshot(level, region, biomeId, check);
            if (data != null && !data.isEmpty()) {
                return data;
            }
        }
        return null;
    }

    private static PreviewData buildStructureSnapshot(ServerLevel level, PreviewRegion region,
                                                      ResourceLocation biomeId, Runnable check) {
        Long2ObjectOpenHashMap<BlockState> written = region.writtenBlocks();
        if (written.isEmpty()) {
            return null;
        }

        // Compute tight bounding box of visible placed blocks
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        int validCount = 0;
        int scanned = 0;
        for (Long2ObjectMap.Entry<BlockState> entry : written.long2ObjectEntrySet()) {
            if ((++scanned & 4095) == 0) {
                check.run();
            }
            BlockState state = entry.getValue();
            if (!isVisibleBlock(state, true)) {
                continue;
            }
            long k = entry.getLongKey();
            int x = BlockPos.getX(k);
            int y = BlockPos.getY(k);
            int z = BlockPos.getZ(k);
            if (x < minX) minX = x;
            if (y < minY) minY = y;
            if (z < minZ) minZ = z;
            if (x > maxX) maxX = x;
            if (y > maxY) maxY = y;
            if (z > maxZ) maxZ = z;
            validCount++;
        }
        if (validCount == 0) {
            return null;
        }

        // Clamp gigantic structures cleanly around their center so packing & GPU budget stay fast
        int cx = (minX + maxX) / 2;
        int cy = (minY + maxY) / 2;
        int cz = (minZ + maxZ) / 2;
        if (maxX - minX + 1 > MAX_SPAN) {
            minX = cx - MAX_SPAN / 2;
            maxX = minX + MAX_SPAN - 1;
        }
        if (maxY - minY + 1 > MAX_SPAN) {
            minY = cy - MAX_SPAN / 2;
            maxY = minY + MAX_SPAN - 1;
        }
        if (maxZ - minZ + 1 > MAX_SPAN) {
            minZ = cz - MAX_SPAN / 2;
            maxZ = minZ + MAX_SPAN - 1;
        }

        // Retain solid interiors for slicing. Crop oversized captures instead of punching holes in the model.
        BoundingBox crop = new BoundingBox(minX, minY, minZ, maxX, maxY, maxZ);
        while (countInside(written, crop, check) > MAX_BLOCKS) {
            boolean cropX = crop.getXSpan() >= crop.getZSpan();
            int xInset = cropX ? Math.max(1, crop.getXSpan() / 12) : 0;
            int zInset = cropX ? 0 : Math.max(1, crop.getZSpan() / 12);
            crop = new BoundingBox(crop.minX() + xInset, crop.minY(), crop.minZ() + zInset,
                    crop.maxX() - xInset, crop.maxY(), crop.maxZ() - zInset);
        }
        int width = crop.getXSpan();
        int height = crop.getYSpan();
        int depth = crop.getZSpan();

        Int2IntOpenHashMap stateToPalette = new Int2IntOpenHashMap();
        stateToPalette.defaultReturnValue(-1);
        IntArrayList paletteIds = new IntArrayList();
        List<CompoundTag> blockEntities = new ArrayList<>();

        long[] entries = new long[Math.min(validCount, MAX_BLOCKS)];
        int count = 0;
        int entityCandidates = 0;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        int step = 0;
        for (Long2ObjectMap.Entry<BlockState> entry : written.long2ObjectEntrySet()) {
            if ((++step & 4095) == 0) {
                check.run();
            }
            BlockState state = entry.getValue();
            if (!isVisibleBlock(state, true)) {
                continue;
            }
            long k = entry.getLongKey();
            int wx = BlockPos.getX(k);
            int wy = BlockPos.getY(k);
            int wz = BlockPos.getZ(k);
            if (!crop.isInside(cursor.set(wx, wy, wz))) {
                continue;
            }

            int stateId = Block.getId(state);
            int palIdx = stateToPalette.get(stateId);
            if (palIdx < 0) {
                if (paletteIds.size() >= PreviewData.MAX_PALETTE) {
                    continue;
                }
                palIdx = paletteIds.size();
                stateToPalette.put(stateId, palIdx);
                paletteIds.add(stateId);
            }

            int lx = wx - crop.minX();
            int ly = wy - crop.minY();
            int lz = wz - crop.minZ();
            int packed = PreviewData.pack(lx, ly, lz);
            entries[count++] = (((long) packed) << 16) | (palIdx & 0xFFFFL);

            if (state.hasBlockEntity() && entityCandidates++ < PreviewData.MAX_BLOCK_ENTITIES) {
                BlockEntity be = region.getCapturedBlockEntity(cursor);
                if (be != null) {
                    CompoundTag tag = onServer(level, check, () -> sanitizeBlockEntity(be, level, lx, ly, lz));
                    addBlockEntity(blockEntities, tag);
                }
            }
            if (count >= entries.length) {
                break;
            }
        }

        if (count == 0) {
            return null;
        }
        return finishSnapshot(biomeId, width, height, depth, paletteIds, entries, count, blockEntities);
    }

    private static PreviewData captureBiome(ServerLevel level, ResourceLocation biomeId, Holder<Biome> biome,
                                            long seed, Runnable check) {
        var settings = onServer(level, check, () -> {
            var generator = level.getChunkSource().getGenerator();
            if (generator instanceof NoiseBasedChunkGenerator noise && generator.getBiomeSource().possibleBiomes().contains(biome)) {
                return noise.generatorSettings();
            }
            var fallback = biome.is(BiomeTags.IS_NETHER) ? NoiseGeneratorSettings.NETHER
                    : biome.is(BiomeTags.IS_END) ? NoiseGeneratorSettings.END : NoiseGeneratorSettings.OVERWORLD;
            return level.registryAccess().registryOrThrow(Registries.NOISE_SETTINGS).getHolderOrThrow(fallback);
        });

        NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(new FixedBiomeSource(biome), settings);
        var biomeRegistry = level.registryAccess().registryOrThrow(Registries.BIOME);
        var randomState = RandomState.create(settings.value(), level.registryAccess().lookupOrThrow(Registries.NOISE), seed);
        ChunkPos base = settings.is(NoiseGeneratorSettings.END)
                ? findEndSample(biomeId, TheEndBiomeSource.create(biomeRegistry.asLookup()), randomState, check)
                : findSurfaceSample(level, biome, generator, randomState, check);
        int baseChunkX = base.x;
        int baseChunkZ = base.z;
        int minWx = baseChunkX << 4;
        int minWz = baseChunkZ << 4;
        BoundingBox regionBounds = new BoundingBox(minWx, level.getMinBuildHeight(), minWz,
                minWx + 31, level.getMaxBuildHeight() - 1, minWz + 31);
        PreviewRegion region = onServer(level, check, () -> new PreviewRegion(level, base, biome,
                regionBounds, level.getMinBuildHeight(), false, check));
        var manager = onServer(level, check, () -> level.structureManager().forWorldGenRegion(region));
        WorldGenerationContext genCtx = new WorldGenerationContext(generator, region);

        // Generate 2x2 chunk terrain so trees & vegetation near center are full and unclipped
        for (int dz = 0; dz < 2; dz++) {
            for (int dx = 0; dx < 2; dx++) {
                check.run();
                ChunkAccess chunk = region.getChunk(baseChunkX + dx, baseChunkZ + dz);
                chunk.fillBiomesFromNoise(generator.getBiomeSource(), randomState.sampler());
                await(generator.fillFromNoise(Blender.empty(), randomState, manager, chunk), check);
                onServer(level, check, () -> {
                    generator.buildSurface(chunk, genCtx, randomState, manager, region.getBiomeManager(), biomeRegistry, Blender.empty());
                    ((ProtoChunk) chunk).setPersistedStatus(ChunkStatus.CARVERS);
                    Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.WORLD_SURFACE, Heightmap.Types.OCEAN_FLOOR,
                            Heightmap.Types.MOTION_BLOCKING, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES));
                    return null;
                });
            }
        }

        // Decorate vegetation & top layers across the 2x2 chunks
        var features = biome.value().getGenerationSettings().features();
        int startStep = settings.is(NoiseGeneratorSettings.END)
                ? GenerationStep.Decoration.RAW_GENERATION.ordinal() : GenerationStep.Decoration.LOCAL_MODIFICATIONS.ordinal();
        for (int dz = 0; dz < 2; dz++) {
            for (int dx = 0; dx < 2; dx++) {
                int cx = (baseChunkX + dx) << 4;
                int cz = (baseChunkZ + dz) << 4;
                BlockPos origin = new BlockPos(cx, level.getMinBuildHeight(), cz);
                onServer(level, check, () -> {
                    WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(seed));
                    long decorationSeed = random.setDecorationSeed(seed, cx, cz);
                    for (int step = startStep; step < features.size(); step++) {
                        if (step == GenerationStep.Decoration.UNDERGROUND_ORES.ordinal()) continue;
                        int index = 0;
                        for (var feature : features.get(step)) {
                            check.run();
                            random.setFeatureSeed(decorationSeed, index++, step);
                            try {
                                feature.value().placeWithBiomeCheck(region, generator, random, origin);
                            } catch (CancellationException cancelled) {
                                throw cancelled;
                            } catch (RuntimeException ignored) {
                                // Some features require neighboring chunks beyond the preview bounds.
                            }
                        }
                    }
                    return null;
                });
            }
        }

        // Crop a crisp 20x20 diorama centered over the 2x2 chunk seam
        int startX = minWx + 6;
        int startZ = minWz + 6;
        int endX = startX + BIOME_DIORAMA_SIZE - 1;
        int endZ = startZ + BIOME_DIORAMA_SIZE - 1;

        if (biomeId.equals(Biomes.SMALL_END_ISLANDS.location()) && !hasTerrain(region, startX, startZ)) {
            onServer(level, check, () -> {
                var islands = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getHolderOrThrow(EndFeatures.END_ISLAND);
                islands.value().place(region, generator, RandomSource.create(seed),
                        new BlockPos(startX + BIOME_DIORAMA_SIZE / 2, 59, startZ + BIOME_DIORAMA_SIZE / 2));
                return null;
            });
        }

        int top = level.getMinBuildHeight();
        int floor = level.getMaxBuildHeight();
        for (int wz = startZ; wz <= endZ; wz++) {
            for (int wx = startX; wx <= endX; wx++) {
                ChunkAccess chunk = region.getChunk(wx >> 4, wz >> 4);
                int lx = wx & 15;
                int lz = wz & 15;
                top = Math.max(top, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz));
                int columnFloor = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, lx, lz);
                if (columnFloor >= level.getMinBuildHeight()) floor = Math.min(floor, columnFloor);
            }
        }

        if (settings.is(NoiseGeneratorSettings.NETHER) || level.dimensionType().hasCeiling()) {
            // Cut through the most open horizontal plane above the lava sea, below the roof.
            BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
            int bestOpen = -1;
            int seaLevel = settings.value().seaLevel();
            int ceiling = Math.min(top - 8, seaLevel + 52);
            for (int y = Math.max(level.getMinBuildHeight() + 12, seaLevel + 6); y <= ceiling; y++) {
                int open = 0;
                for (int z = startZ; z <= endZ; z += 3) {
                    for (int x = startX; x <= endX; x += 3) {
                        if (region.getBlockState(probe.set(x, y, z)).isAir()) open++;
                    }
                }
                if (open >= bestOpen) {
                    bestOpen = open;
                    top = y;
                }
            }
            floor = Math.max(level.getMinBuildHeight(), Math.min(seaLevel - 4, top - 22));
        }

        int minY = Math.max(level.getMinBuildHeight(), Math.min(top - 6, Math.max(floor - 5, top - BIOME_MAX_HEIGHT + 1)));
        int maxY = Math.min(level.getMaxBuildHeight() - 1, Math.min(top + 1, minY + BIOME_MAX_HEIGHT - 1));
        int width = BIOME_DIORAMA_SIZE;
        int height = maxY - minY + 1;
        int depth = BIOME_DIORAMA_SIZE;

        Int2IntOpenHashMap stateToPalette = new Int2IntOpenHashMap();
        stateToPalette.defaultReturnValue(-1);
        IntArrayList paletteIds = new IntArrayList();
        List<CompoundTag> blockEntities = new ArrayList<>();
        long[] entries = new long[width * height * depth];
        int count = 0;
        int entityCandidates = 0;

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int wz = startZ; wz <= endZ; wz++) {
            check.run();
            for (int wy = minY; wy <= maxY; wy++) {
                for (int wx = startX; wx <= endX; wx++) {
                    pos.set(wx, wy, wz);
                    BlockState state = region.getBlockState(pos);
                    if (!isVisibleBlock(state, false)) {
                        continue;
                    }
                    int stateId = Block.getId(state);
                    int palIdx = stateToPalette.get(stateId);
                    if (palIdx < 0) {
                        if (paletteIds.size() >= PreviewData.MAX_PALETTE) {
                            continue;
                        }
                        palIdx = paletteIds.size();
                        stateToPalette.put(stateId, palIdx);
                        paletteIds.add(stateId);
                    }
                    int lx = wx - startX;
                    int ly = wy - minY;
                    int lz = wz - startZ;
                    int packed = PreviewData.pack(lx, ly, lz);
                    entries[count++] = (((long) packed) << 16) | (palIdx & 0xFFFFL);
                    if (state.hasBlockEntity() && entityCandidates++ < PreviewData.MAX_BLOCK_ENTITIES) {
                        BlockEntity be = region.getCapturedBlockEntity(pos);
                        if (be != null) {
                            CompoundTag tag = onServer(level, check, () -> sanitizeBlockEntity(be, level, lx, ly, lz));
                            addBlockEntity(blockEntities, tag);
                        }
                    }
                }
            }
        }

        if (count == 0) {
            return null;
        }
        return finishSnapshot(biomeId, width, height, depth, paletteIds, entries, count, blockEntities);
    }

    private static PreviewData finishSnapshot(ResourceLocation biomeId, int width, int height, int depth,
                                              IntArrayList paletteIds, long[] entries, int count,
                                              List<CompoundTag> blockEntities) {
        // Sort by packed position so delta-VarInt + GZIP achieves tiny packet sizes
        Arrays.sort(entries, 0, count);
        int[] packedPositions = new int[count];
        int[] paletteIndices = new int[count];
        for (int i = 0; i < count; i++) {
            long e = entries[i];
            packedPositions[i] = (int) (e >>> 16);
            paletteIndices[i] = (int) (e & 0xFFFFL);
        }
        try {
            byte[] compressed = PreviewData.compressBlocks(packedPositions, paletteIndices, count);
            if (compressed.length > PreviewData.MAX_COMPRESSED_BYTES) {
                return null;
            }
            return new PreviewData(0, biomeId, width, height, depth, count,
                    paletteIds.toIntArray(), compressed, blockEntities);
        } catch (IOException e) {
            return null;
        }
    }

    private static boolean isVisibleBlock(BlockState state, boolean structure) {
        if (state == null || state.isAir()) {
            return false;
        }
        if (structure && (state.is(Blocks.STRUCTURE_VOID) || state.is(Blocks.JIGSAW) || state.is(Blocks.BARRIER))) {
            return false;
        }
        return true;
    }

    private static int countInside(Long2ObjectOpenHashMap<BlockState> blocks, BoundingBox bounds, Runnable check) {
        int count = 0;
        int scanned = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (var entry : blocks.long2ObjectEntrySet()) {
            if ((++scanned & 4095) == 0) check.run();
            long key = entry.getLongKey();
            if (isVisibleBlock(entry.getValue(), true) && bounds.isInside(pos.set(BlockPos.getX(key), BlockPos.getY(key), BlockPos.getZ(key)))
                    && ++count > MAX_BLOCKS) {
                break;
            }
        }
        return count;
    }

    private static ChunkPos findSurfaceSample(LevelHeightAccessor height, Holder<Biome> biome,
                                              NoiseBasedChunkGenerator generator, RandomState randomState, Runnable check) {
        if (!biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_RIVER) && !biome.is(BiomeTags.IS_BEACH)) {
            return new ChunkPos(3, 3);
        }
        int targetDepth = biome.is(BiomeTags.IS_DEEP_OCEAN) ? 24 : biome.is(BiomeTags.IS_OCEAN) ? 12
                : biome.is(BiomeTags.IS_RIVER) ? 5 : 0;
        int targetY = generator.getSeaLevel() - targetDepth;
        int bestError = Integer.MAX_VALUE;
        ChunkPos best = new ChunkPos(3, 3);
        for (int z = 3; z <= 39; z += 12) {
            for (int x = 3; x <= 39; x += 12) {
                check.run();
                int floor = generator.getBaseHeight((x + 1) * 16, (z + 1) * 16,
                        Heightmap.Types.OCEAN_FLOOR_WG, height, randomState);
                int error = Math.abs(floor - targetY);
                if (error < bestError) {
                    bestError = error;
                    best = new ChunkPos(x, z);
                    if (error <= 2) return best;
                }
            }
        }
        return best;
    }

    private static ChunkPos findEndSample(ResourceLocation biomeId, TheEndBiomeSource source, RandomState randomState, Runnable check) {
        if (biomeId.equals(Biomes.THE_END.location())) {
            return new ChunkPos(3, 3);
        }
        for (int x = 72; x <= 192; x += 3) {
            check.run();
            for (int z = 8; z <= 128; z += 3) {
                if (source.getNoiseBiome((x + 1) * 4, 16, (z + 1) * 4, randomState.sampler())
                        .unwrapKey().map(ResourceKey::location).filter(biomeId::equals).isPresent()) {
                    return new ChunkPos(x, z);
                }
            }
        }
        return new ChunkPos(72, 8);
    }

    private static boolean hasTerrain(PreviewRegion region, int startX, int startZ) {
        for (int z = startZ; z < startZ + BIOME_DIORAMA_SIZE; z++) {
            for (int x = startX; x < startX + BIOME_DIORAMA_SIZE; x++) {
                if (region.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) > region.getMinBuildHeight()) return true;
            }
        }
        return false;
    }

    private static <T> T onServer(ServerLevel level, Runnable check, Supplier<T> action) {
        check.run();
        return await(level.getServer().submit(() -> {
            check.run();
            return action.get();
        }), check);
    }

    private static <T> T await(CompletableFuture<T> future, Runnable check) {
        try {
            while (true) {
                check.run();
                try {
                    return future.get(100, TimeUnit.MILLISECONDS);
                } catch (TimeoutException waiting) {
                    // A queued server task may never execute after shutdown.
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new CancellationException();
        } catch (ExecutionException failure) {
            throw new CompletionException(failure.getCause());
        } finally {
            future.cancel(false);
        }
    }

    private static void addBlockEntity(List<CompoundTag> tags, CompoundTag tag) {
        if (tag != null && tag.sizeInBytes() <= PreviewData.MAX_ENTITY_NBT / 2
                && tags.stream().mapToInt(CompoundTag::sizeInBytes).sum() + tag.sizeInBytes() <= PreviewData.MAX_TOTAL_NBT / 2) {
            tags.add(tag);
        }
    }

    private static CompoundTag sanitizeBlockEntity(BlockEntity be, ServerLevel level, int lx, int ly, int lz) {
        try {
            CompoundTag tag = be.saveWithId(level.registryAccess());
            tag.putInt("x", lx);
            tag.putInt("y", ly);
            tag.putInt("z", lz);
            // Strip bulky container inventories/loot tables that aren't needed visually
            tag.remove("Items");
            tag.remove("LootTable");
            tag.remove("LootTableSeed");
            return tag;
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
