package com.p1nero.tudigong.client.preview;

import com.p1nero.tudigong.network.packet.client.PreviewData;
import net.minecraft.core.Vec3i;

import java.util.Arrays;
import java.util.BitSet;

/**
 * Sparse/dense 16x16x16 section grid modeled on Just Enough Structures' {@code BlockGrid}.
 * Keeps memory proportional to actual blocks rather than bounding-box volume.
 */
public final class PreviewBlockGrid {
    private static final int SPARSE_LIMIT = 256;
    private static final int SECTION = 16 * 16 * 16;

    private final Vec3i size;
    private final BitSet occupied;
    private final int[] rowEnds;
    private final int sectionsX;
    private final int sectionsY;
    private final int sectionsZ;
    private final short[][] full;
    private final short[][] sparseCells;
    private final short[][] sparseStates;

    public PreviewBlockGrid(Vec3i size, int[] packedPositions, int[] paletteIndices) {
        this.size = size;
        this.occupied = new BitSet();
        this.rowEnds = new int[Math.max(0, size.getY()) * Math.max(0, size.getZ())];
        this.sectionsX = Math.max(1, (size.getX() + 15) >> 4);
        this.sectionsY = Math.max(1, (size.getY() + 15) >> 4);
        this.sectionsZ = Math.max(1, (size.getZ() + 15) >> 4);
        int sections = this.sectionsX * this.sectionsY * this.sectionsZ;

        int[] counts = new int[sections];
        for (int packed : packedPositions) {
            int s = section(PreviewData.unpackX(packed), PreviewData.unpackY(packed), PreviewData.unpackZ(packed));
            if (s >= 0 && s < sections) {
                counts[s]++;
            }
        }

        this.full = new short[sections][];
        this.sparseCells = new short[sections][];
        this.sparseStates = new short[sections][];
        int[] filled = new int[sections];

        for (int i = 0; i < packedPositions.length; i++) {
            int packed = packedPositions[i];
            int x = PreviewData.unpackX(packed);
            int y = PreviewData.unpackY(packed);
            int z = PreviewData.unpackZ(packed);
            int s = section(x, y, z);
            if (s < 0 || s >= sections) {
                continue;
            }
            int row = row(y, z);
            this.occupied.set(row * this.size.getX() + x);
            this.rowEnds[row] = Math.max(this.rowEnds[row], x + 1);
            short state = (short) (paletteIndices[i] + 1);
            if (counts[s] > SPARSE_LIMIT) {
                if (this.full[s] == null) {
                    this.full[s] = new short[SECTION];
                }
                this.full[s][cell(x, y, z)] = state;
            } else {
                if (this.sparseCells[s] == null) {
                    this.sparseCells[s] = new short[counts[s]];
                    this.sparseStates[s] = new short[counts[s]];
                }
                int idx = filled[s]++;
                this.sparseCells[s][idx] = (short) cell(x, y, z);
                this.sparseStates[s][idx] = state;
            }
        }

        for (int s = 0; s < sections; s++) {
            if (this.sparseCells[s] != null) {
                sortPairs(this.sparseCells[s], this.sparseStates[s]);
            }
        }
    }

    public int get(int x, int y, int z) {
        int s = section(x, y, z);
        if (s < 0 || s >= this.full.length) {
            return 0;
        }
        int cell = cell(x, y, z);
        short[] f = this.full[s];
        if (f != null) {
            return f[cell] & 0xFFFF;
        }
        short[] cells = this.sparseCells[s];
        if (cells == null) {
            return 0;
        }
        int at = Arrays.binarySearch(cells, (short) cell);
        return at >= 0 ? (this.sparseStates[s][at] & 0xFFFF) : 0;
    }

    int nextX(int x, int y, int z) {
        int row = row(y, z);
        if (x >= this.rowEnds[row]) {
            return -1;
        }
        int start = row * this.size.getX();
        return this.occupied.nextSetBit(start + x) - start;
    }

    private int row(int y, int z) {
        return y * this.size.getZ() + z;
    }

    private int section(int x, int y, int z) {
        if (x < 0 || y < 0 || z < 0 || x >= this.size.getX() || y >= this.size.getY() || z >= this.size.getZ()) {
            return -1;
        }
        return ((y >> 4) * this.sectionsZ + (z >> 4)) * this.sectionsX + (x >> 4);
    }

    private static int cell(int x, int y, int z) {
        return ((y & 15) << 8) | ((z & 15) << 4) | (x & 15);
    }

    private static void sortPairs(short[] cells, short[] states) {
        for (int i = 1; i < cells.length; i++) {
            short c = cells[i];
            short st = states[i];
            int j = i - 1;
            while (j >= 0 && cells[j] > c) {
                cells[j + 1] = cells[j];
                states[j + 1] = states[j];
                j--;
            }
            cells[j + 1] = c;
            states[j + 1] = st;
        }
    }
}
