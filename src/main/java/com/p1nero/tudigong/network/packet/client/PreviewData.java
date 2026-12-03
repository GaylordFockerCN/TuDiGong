package com.p1nero.tudigong.network.packet.client;

import com.p1nero.tudigong.TuDiGongMod;
import com.p1nero.tudigong.client.screen.PreviewScreen;
import com.p1nero.tudigong.network.BasePacket;
import net.minecraft.client.Minecraft;
import io.netty.handler.codec.DecoderException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/**
 * Compact, GZIP-compressed snapshot of real Minecraft {@link BlockState}s, biome tint id,
 * and optional block-entity tags for JES-style real-texture 3D previews.
 */
public record PreviewData(
        int request,
        ResourceLocation biomeId,
        int width,
        int height,
        int depth,
        int blockCount,
        int[] paletteStateIds,
        byte[] compressedBlocks,
        List<CompoundTag> blockEntities
) implements BasePacket {
    public static final int MAX_SPAN = 224;
    public static final int MAX_BLOCKS = 110_000;
    public static final int MAX_PALETTE = 4096;
    public static final int MAX_COMPRESSED_BYTES = 1_500_000;
    public static final int MAX_BLOCK_ENTITIES = 256;
    public static final int MAX_ENTITY_NBT = 16 * 1024;
    public static final int MAX_TOTAL_NBT = 384 * 1024;
    public static final ResourceLocation DEFAULT_BIOME = ResourceLocation.withDefaultNamespace("plains");

    public static final Type<PreviewData> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(TuDiGongMod.MOD_ID, "preview_data"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PreviewData> STREAM_CODEC = BasePacket.codec(PreviewData::decode);

    public static PreviewData empty(int request) {
        return new PreviewData(request, DEFAULT_BIOME, 0, 0, 0, 0, new int[0], new byte[0], List.of());
    }

    public PreviewData withRequest(int newRequest) {
        return new PreviewData(newRequest, biomeId, width, height, depth, blockCount, paletteStateIds, compressedBlocks, blockEntities);
    }

    public boolean isEmpty() {
        return !validSize(width, height, depth, blockCount) || blockCount == 0
                || paletteStateIds.length == 0 || paletteStateIds.length > MAX_PALETTE
                || compressedBlocks.length == 0 || compressedBlocks.length > MAX_COMPRESSED_BYTES;
    }

    public static int pack(int x, int y, int z) {
        return (x & 1023) | ((y & 1023) << 10) | ((z & 1023) << 20);
    }

    public static int unpackX(int packed) {
        return packed & 1023;
    }

    public static int unpackY(int packed) {
        return (packed >> 10) & 1023;
    }

    public static int unpackZ(int packed) {
        return (packed >> 20) & 1023;
    }

    /**
     * Compresses parallel arrays of packed positions and palette indices with GZIP + delta VarInts.
     */
    public static byte[] compressBlocks(int[] packedPositions, int[] paletteIndices, int count) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream(Math.max(256, count * 2));
        try (GZIPOutputStream gzip = new GZIPOutputStream(baos);
             DataOutputStream out = new DataOutputStream(gzip)) {
            int prevPos = 0;
            for (int i = 0; i < count; i++) {
                int pos = packedPositions[i];
                writeVarInt(out, pos - prevPos);
                prevPos = pos;
                writeVarInt(out, paletteIndices[i]);
            }
        }
        return baos.toByteArray();
    }

    public record DecodedBlocks(int[] positions, int[] states) {
    }

    public DecodedBlocks decodeBlocks() {
        // The encoder emits a single GZIP member with a fixed header and no optional fields.
        // Treating it as one member also bounds work on streams containing many empty members.
        if (isEmpty() || compressedBlocks.length < 18 || (compressedBlocks[0] & 0xFF) != 0x1F
                || (compressedBlocks[1] & 0xFF) != 0x8B || compressedBlocks[2] != 8 || compressedBlocks[3] != 0) {
            return new DecodedBlocks(new int[0], new int[0]);
        }
        int deflateLength = compressedBlocks.length - 18;
        ByteBuffer trailer = ByteBuffer.wrap(compressedBlocks, compressedBlocks.length - 8, 8).order(ByteOrder.LITTLE_ENDIAN);
        int expectedCrc = trailer.getInt();
        int expectedSize = trailer.getInt();
        if (expectedSize < blockCount * 2 || expectedSize > blockCount * 7) {
            return new DecodedBlocks(new int[0], new int[0]);
        }
        int[] positions = new int[blockCount];
        int[] states = new int[blockCount];
        Inflater inflater = new Inflater(true);
        CRC32 crc = new CRC32();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new CheckedInputStream(
                new InflaterInputStream(new ByteArrayInputStream(compressedBlocks, 10, deflateLength + 1), inflater), crc)))) {
            int pos = 0;
            for (int i = 0; i < blockCount; i++) {
                int delta = readVarInt(in);
                long next = (long) pos + delta;
                int index = readVarInt(in);
                if (delta < 0 || (i > 0 && delta == 0) || next >= (1L << 30)
                        || unpackX((int) next) >= width || unpackY((int) next) >= height || unpackZ((int) next) >= depth
                        || index < 0 || index >= paletteStateIds.length) {
                    throw new IOException("Invalid preview block");
                }
                pos = (int) next;
                positions[i] = pos;
                states[i] = index;
            }
            if (in.read() != -1 || !inflater.finished() || inflater.getBytesRead() != deflateLength
                    || inflater.getBytesWritten() != expectedSize || (int) crc.getValue() != expectedCrc) {
                throw new IOException("Invalid preview GZIP trailer");
            }
            return new DecodedBlocks(positions, states);
        } catch (IOException e) {
            return new DecodedBlocks(new int[0], new int[0]);
        } finally {
            inflater.end();
        }
    }

    public BlockState[] resolvePalette() {
        BlockState[] resolved = new BlockState[paletteStateIds.length + 1];
        resolved[0] = Blocks.AIR.defaultBlockState();
        for (int i = 0; i < paletteStateIds.length; i++) {
            BlockState state = Block.stateById(paletteStateIds[i]);
            resolved[i + 1] = state == null ? Blocks.AIR.defaultBlockState() : state;
        }
        return resolved;
    }

    private static void writeVarInt(DataOutputStream out, int value) throws IOException {
        int v = (value << 1) ^ (value >> 31); // zigzag for signed deltas
        while ((v & ~0x7F) != 0) {
            out.writeByte((v & 0x7F) | 0x80);
            v >>>= 7;
        }
        out.writeByte(v);
    }

    private static int readVarInt(DataInputStream in) throws IOException {
        int result = 0;
        int shift = 0;
        while (shift < 35) {
            int b = in.readUnsignedByte();
            if (shift == 28 && (b & 0xF0) != 0) {
                throw new IOException("Malformed VarInt");
            }
            result |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                return (result >>> 1) ^ -(result & 1);
            }
            shift += 7;
        }
        throw new IOException("Malformed VarInt");
    }

    private static boolean validSize(int width, int height, int depth, int count) {
        if (count == 0) {
            return width == 0 && height == 0 && depth == 0;
        }
        return width > 0 && width <= MAX_SPAN && height > 0 && height <= MAX_SPAN && depth > 0 && depth <= MAX_SPAN
                && count > 0 && count <= MAX_BLOCKS && count <= width * height * depth;
    }

    private static int readCount(RegistryFriendlyByteBuf buf, int limit) {
        int value = buf.readVarInt();
        if (value < 0 || value > limit) {
            throw new DecoderException("Invalid preview length: " + value);
        }
        return value;
    }

    private static PreviewData decode(RegistryFriendlyByteBuf buf) {
        int request = buf.readInt();
        ResourceLocation biomeId = buf.readResourceLocation();
        int width = buf.readVarInt();
        int height = buf.readVarInt();
        int depth = buf.readVarInt();
        int blockCount = buf.readVarInt();
        if (!validSize(width, height, depth, blockCount)) {
            throw new DecoderException("Invalid preview dimensions or block count");
        }
        int palLen = readCount(buf, Math.min(blockCount, MAX_PALETTE));
        int[] paletteIds = new int[palLen];
        for (int i = 0; i < palLen; i++) {
            paletteIds[i] = buf.readVarInt();
        }
        byte[] compressed = buf.readByteArray(blockCount == 0 ? 0 : MAX_COMPRESSED_BYTES);
        int beCount = readCount(buf, Math.min(blockCount, MAX_BLOCK_ENTITIES));
        List<CompoundTag> blockEntities = new ArrayList<>(beCount);
        NbtAccounter budget = NbtAccounter.create(MAX_TOTAL_NBT);
        for (int i = 0; i < beCount; i++) {
            long previousUsage = budget.getUsage();
            if (!(buf.readNbt(budget) instanceof CompoundTag tag) || budget.getUsage() - previousUsage > MAX_ENTITY_NBT) {
                throw new DecoderException("Invalid preview block entity");
            }
            blockEntities.add(tag);
        }
        PreviewData data = new PreviewData(request, biomeId, width, height, depth, blockCount,
                paletteIds, compressed, List.copyOf(blockEntities));
        return blockCount > 0 && (data.isEmpty() || data.decodeBlocks().positions().length == 0) ? empty(request) : data;
    }

    @Override
    public void encode(RegistryFriendlyByteBuf buf) {
        buf.writeInt(request);
        if (isEmpty()) {
            buf.writeResourceLocation(DEFAULT_BIOME);
            for (int i = 0; i < 7; i++) {
                buf.writeVarInt(0);
            }
            return;
        }
        buf.writeResourceLocation(biomeId);
        buf.writeVarInt(width);
        buf.writeVarInt(height);
        buf.writeVarInt(depth);
        buf.writeVarInt(blockCount);
        buf.writeVarInt(paletteStateIds.length);
        for (int id : paletteStateIds) {
            buf.writeVarInt(id);
        }
        buf.writeByteArray(compressedBlocks);
        List<CompoundTag> tags = new ArrayList<>();
        int remaining = MAX_TOTAL_NBT / 2;
        for (CompoundTag tag : blockEntities) {
            if (tags.size() == Math.min(blockCount, MAX_BLOCK_ENTITIES)) {
                break;
            }
            int size = tag.sizeInBytes();
            if (size > 0 && size <= MAX_ENTITY_NBT / 2 && size <= remaining) {
                tags.add(tag);
                remaining -= size;
            }
        }
        buf.writeVarInt(tags.size());
        for (CompoundTag tag : tags) {
            buf.writeNbt(tag);
        }
    }

    @Override
    public void execute(Player player) {
        if (Minecraft.getInstance().screen instanceof PreviewScreen screen) {
            screen.receive(this);
        }
    }

    @Override
    public Type<PreviewData> type() {
        return TYPE;
    }
}
