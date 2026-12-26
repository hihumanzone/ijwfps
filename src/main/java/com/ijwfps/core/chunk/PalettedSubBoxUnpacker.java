package com.ijwfps.core.chunk;

import com.ijwfps.bridge.chunk.IjwfpsBitStorageRawAccess;
import com.ijwfps.bridge.chunk.IjwfpsPaletteArrayAccess;
import net.minecraft.world.level.chunk.Palette;

/**
 * Word-unrolled contiguous unpacker for 16×16×16 {@link net.minecraft.util.SimpleBitStorage}
 * chunk sections (RFC-018).
 *
 * <p>Uses parallel-shift per-word unrolling for the common Minecraft section widths (4, 5, 6, 7,
 * and 8 bits per entry) on contiguous full-row / full-slab ranges, eliminating per-voxel
 * magic-multiply division, serial shift chains, word-boundary branches, and virtual
 * {@code Palette#valueFor} dispatch while keeping a cold null-safe fallback to
 * {@link Palette#valueFor(int)}.
 */
public final class PalettedSubBoxUnpacker {
    private PalettedSubBoxUnpacker() {}

    public static <T> void unpackSubBox16(
            IjwfpsBitStorageRawAccess storage,
            Palette<T> palette,
            T[] values,
            int minX,
            int minY,
            int minZ,
            int maxX,
            int maxY,
            int maxZ) {
        long[] data = storage.ijwfps$rawData();
        int bits = storage.ijwfps$bits();
        long mask = storage.ijwfps$mask();
        int valuesPerLong = storage.ijwfps$valuesPerLong();
        Object[] entries = (palette instanceof IjwfpsPaletteArrayAccess access) ? access.ijwfps$paletteEntries() : null;
        unpackRows16(
                data, bits, mask, valuesPerLong, storage, entries, palette, values, minX, minY, minZ, maxX, maxY, maxZ);
    }

    public static <T> void unpackRows16(
            long[] data,
            int bits,
            long mask,
            int valuesPerLong,
            IjwfpsBitStorageRawAccess cellLocator,
            Object[] entries,
            Palette<T> palette,
            T[] out,
            int minX,
            int minY,
            int minZ,
            int maxX,
            int maxY,
            int maxZ) {
        if (entries != null && entries.length > (int) mask) {
            if (bits == 4) {
                if (minX == 0 && maxX == 15) {
                    unpack4BitFullRows(data, entries, palette, out, minY, minZ, maxY, maxZ);
                } else {
                    unpack4BitPartialRows(data, entries, palette, out, minX, minY, minZ, maxX, maxY, maxZ);
                }
                return;
            }
            if (bits == 1) {
                unpack1BitRows(data, entries, palette, out, minX, minY, minZ, maxX, maxY, maxZ);
                return;
            }
            if (bits == 2) {
                unpack2BitRows(data, entries, palette, out, minX, minY, minZ, maxX, maxY, maxZ);
                return;
            }
            if (minX == 0 && maxX == 15 && minZ == 0 && maxZ == 15) {
                int startIdx = minY << 8;
                int endExclusive = (maxY + 1) << 8;
                if (bits == 5) {
                    unpack5BitContiguous(data, entries, palette, out, startIdx, endExclusive);
                    return;
                }
                if (bits == 6) {
                    unpack6BitContiguous(data, entries, palette, out, startIdx, endExclusive);
                    return;
                }
                if (bits == 8) {
                    unpack8BitContiguous(data, entries, palette, out, startIdx, endExclusive);
                    return;
                }
            }
            unpackGeneralArrayUnchecked(
                    data,
                    bits,
                    mask,
                    valuesPerLong,
                    cellLocator,
                    entries,
                    palette,
                    out,
                    minX,
                    minY,
                    minZ,
                    maxX,
                    maxY,
                    maxZ);
            return;
        }
        unpackGeneralFallback(
                data,
                bits,
                mask,
                valuesPerLong,
                cellLocator,
                entries,
                palette,
                out,
                minX,
                minY,
                minZ,
                maxX,
                maxY,
                maxZ);
    }

    @SuppressWarnings("unchecked")
    private static <T> T lookup(Object[] entries, int id, Palette<T> palette) {
        Object e = entries[id];
        return e != null ? (T) e : palette.valueFor(id);
    }

    private static <T> void unpack4BitFullRows(
            long[] data, Object[] entries, Palette<T> palette, T[] out, int minY, int minZ, int maxY, int maxZ) {
        for (int y = minY; y <= maxY; y++) {
            int yBase = y << 8;
            for (int z = minZ; z <= maxZ; z++) {
                int row = yBase | (z << 4);
                long w = data[row >>> 4];
                out[row] = lookup(entries, (int) (w & 15L), palette);
                out[row + 1] = lookup(entries, (int) ((w >>> 4) & 15L), palette);
                out[row + 2] = lookup(entries, (int) ((w >>> 8) & 15L), palette);
                out[row + 3] = lookup(entries, (int) ((w >>> 12) & 15L), palette);
                out[row + 4] = lookup(entries, (int) ((w >>> 16) & 15L), palette);
                out[row + 5] = lookup(entries, (int) ((w >>> 20) & 15L), palette);
                out[row + 6] = lookup(entries, (int) ((w >>> 24) & 15L), palette);
                out[row + 7] = lookup(entries, (int) ((w >>> 28) & 15L), palette);
                out[row + 8] = lookup(entries, (int) ((w >>> 32) & 15L), palette);
                out[row + 9] = lookup(entries, (int) ((w >>> 36) & 15L), palette);
                out[row + 10] = lookup(entries, (int) ((w >>> 40) & 15L), palette);
                out[row + 11] = lookup(entries, (int) ((w >>> 44) & 15L), palette);
                out[row + 12] = lookup(entries, (int) ((w >>> 48) & 15L), palette);
                out[row + 13] = lookup(entries, (int) ((w >>> 52) & 15L), palette);
                out[row + 14] = lookup(entries, (int) ((w >>> 56) & 15L), palette);
                out[row + 15] = lookup(entries, (int) (w >>> 60), palette);
            }
        }
    }

    private static <T> void unpack4BitPartialRows(
            long[] data,
            Object[] entries,
            Palette<T> palette,
            T[] out,
            int minX,
            int minY,
            int minZ,
            int maxX,
            int maxY,
            int maxZ) {
        int startShift = minX << 2;
        for (int y = minY; y <= maxY; y++) {
            int yBase = y << 8;
            for (int z = minZ; z <= maxZ; z++) {
                int row = yBase | (z << 4);
                long w = data[row >>> 4] >>> startShift;
                int endIdx = row | maxX;
                for (int idx = row | minX; idx <= endIdx; idx++) {
                    out[idx] = lookup(entries, (int) (w & 15L), palette);
                    w >>>= 4;
                }
            }
        }
    }

    private static <T> void unpack1BitRows(
            long[] data,
            Object[] entries,
            Palette<T> palette,
            T[] out,
            int minX,
            int minY,
            int minZ,
            int maxX,
            int maxY,
            int maxZ) {
        for (int y = minY; y <= maxY; y++) {
            int yBase = y << 8;
            for (int z = minZ; z <= maxZ; z++) {
                int row = yBase | (z << 4);
                int startIdx = row | minX;
                int endIdx = row | maxX;
                long w = data[startIdx >>> 6] >>> (startIdx & 63);
                for (int idx = startIdx; idx <= endIdx; idx++) {
                    out[idx] = lookup(entries, (int) (w & 1L), palette);
                    w >>>= 1;
                }
            }
        }
    }

    private static <T> void unpack2BitRows(
            long[] data,
            Object[] entries,
            Palette<T> palette,
            T[] out,
            int minX,
            int minY,
            int minZ,
            int maxX,
            int maxY,
            int maxZ) {
        for (int y = minY; y <= maxY; y++) {
            int yBase = y << 8;
            for (int z = minZ; z <= maxZ; z++) {
                int row = yBase | (z << 4);
                int startIdx = row | minX;
                int endIdx = row | maxX;
                long w = data[startIdx >>> 5] >>> ((startIdx & 31) << 1);
                for (int idx = startIdx; idx <= endIdx; idx++) {
                    out[idx] = lookup(entries, (int) (w & 3L), palette);
                    w >>>= 2;
                }
            }
        }
    }

    private static <T> void unpack5BitContiguous(
            long[] data, Object[] entries, Palette<T> palette, T[] out, int startIdx, int endExclusive) {
        int wordIdx = startIdx / 12;
        int inWord = startIdx - wordIdx * 12;
        int idx = startIdx;
        if (inWord != 0) {
            long w = data[wordIdx++] >>> (inWord * 5);
            for (int k = inWord; k < 12 && idx < endExclusive; k++) {
                out[idx++] = lookup(entries, (int) (w & 31L), palette);
                w >>>= 5;
            }
        }
        int fullEnd = endExclusive - 12;
        while (idx <= fullEnd) {
            long w = data[wordIdx++];
            out[idx] = lookup(entries, (int) (w & 31L), palette);
            out[idx + 1] = lookup(entries, (int) ((w >>> 5) & 31L), palette);
            out[idx + 2] = lookup(entries, (int) ((w >>> 10) & 31L), palette);
            out[idx + 3] = lookup(entries, (int) ((w >>> 15) & 31L), palette);
            out[idx + 4] = lookup(entries, (int) ((w >>> 20) & 31L), palette);
            out[idx + 5] = lookup(entries, (int) ((w >>> 25) & 31L), palette);
            out[idx + 6] = lookup(entries, (int) ((w >>> 30) & 31L), palette);
            out[idx + 7] = lookup(entries, (int) ((w >>> 35) & 31L), palette);
            out[idx + 8] = lookup(entries, (int) ((w >>> 40) & 31L), palette);
            out[idx + 9] = lookup(entries, (int) ((w >>> 45) & 31L), palette);
            out[idx + 10] = lookup(entries, (int) ((w >>> 50) & 31L), palette);
            out[idx + 11] = lookup(entries, (int) ((w >>> 55) & 31L), palette);
            idx += 12;
        }
        if (idx < endExclusive) {
            long w = data[wordIdx];
            while (idx < endExclusive) {
                out[idx++] = lookup(entries, (int) (w & 31L), palette);
                w >>>= 5;
            }
        }
    }

    private static <T> void unpack6BitContiguous(
            long[] data, Object[] entries, Palette<T> palette, T[] out, int startIdx, int endExclusive) {
        int wordIdx = startIdx / 10;
        int inWord = startIdx - wordIdx * 10;
        int idx = startIdx;
        if (inWord != 0) {
            long w = data[wordIdx++] >>> (inWord * 6);
            for (int k = inWord; k < 10 && idx < endExclusive; k++) {
                out[idx++] = lookup(entries, (int) (w & 63L), palette);
                w >>>= 6;
            }
        }
        int fullEnd = endExclusive - 10;
        while (idx <= fullEnd) {
            long w = data[wordIdx++];
            out[idx] = lookup(entries, (int) (w & 63L), palette);
            out[idx + 1] = lookup(entries, (int) ((w >>> 6) & 63L), palette);
            out[idx + 2] = lookup(entries, (int) ((w >>> 12) & 63L), palette);
            out[idx + 3] = lookup(entries, (int) ((w >>> 18) & 63L), palette);
            out[idx + 4] = lookup(entries, (int) ((w >>> 24) & 63L), palette);
            out[idx + 5] = lookup(entries, (int) ((w >>> 30) & 63L), palette);
            out[idx + 6] = lookup(entries, (int) ((w >>> 36) & 63L), palette);
            out[idx + 7] = lookup(entries, (int) ((w >>> 42) & 63L), palette);
            out[idx + 8] = lookup(entries, (int) ((w >>> 48) & 63L), palette);
            out[idx + 9] = lookup(entries, (int) ((w >>> 54) & 63L), palette);
            idx += 10;
        }
        if (idx < endExclusive) {
            long w = data[wordIdx];
            while (idx < endExclusive) {
                out[idx++] = lookup(entries, (int) (w & 63L), palette);
                w >>>= 6;
            }
        }
    }

    private static <T> void unpack8BitContiguous(
            long[] data, Object[] entries, Palette<T> palette, T[] out, int startIdx, int endExclusive) {
        int wordIdx = startIdx >>> 3;
        for (int idx = startIdx; idx < endExclusive; idx += 8) {
            long w = data[wordIdx++];
            out[idx] = lookup(entries, (int) (w & 255L), palette);
            out[idx + 1] = lookup(entries, (int) ((w >>> 8) & 255L), palette);
            out[idx + 2] = lookup(entries, (int) ((w >>> 16) & 255L), palette);
            out[idx + 3] = lookup(entries, (int) ((w >>> 24) & 255L), palette);
            out[idx + 4] = lookup(entries, (int) ((w >>> 32) & 255L), palette);
            out[idx + 5] = lookup(entries, (int) ((w >>> 40) & 255L), palette);
            out[idx + 6] = lookup(entries, (int) ((w >>> 48) & 255L), palette);
            out[idx + 7] = lookup(entries, (int) (w >>> 56), palette);
        }
    }

    private static <T> void unpackGeneralArrayUnchecked(
            long[] data,
            int bits,
            long mask,
            int valuesPerLong,
            IjwfpsBitStorageRawAccess cellLocator,
            Object[] entries,
            Palette<T> palette,
            T[] out,
            int minX,
            int minY,
            int minZ,
            int maxX,
            int maxY,
            int maxZ) {
        int maxBitPos = (valuesPerLong - 1) * bits;
        for (int y = minY; y <= maxY; y++) {
            int yBase = y << 8;
            for (int z = minZ; z <= maxZ; z++) {
                int row = yBase | (z << 4);
                int startIdx = row | minX;
                int endIdx = row | maxX;
                int wordIdx = cellLocator != null ? cellLocator.ijwfps$cellIndex(startIdx) : (startIdx / valuesPerLong);
                int bitPos = (startIdx - wordIdx * valuesPerLong) * bits;
                long word = data[wordIdx];
                for (int idx = startIdx; idx <= endIdx; idx++) {
                    out[idx] = lookup(entries, (int) ((word >>> bitPos) & mask), palette);
                    bitPos += bits;
                    if (bitPos > maxBitPos && idx < endIdx) {
                        word = data[++wordIdx];
                        bitPos = 0;
                    }
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> void unpackGeneralFallback(
            long[] data,
            int bits,
            long mask,
            int valuesPerLong,
            IjwfpsBitStorageRawAccess cellLocator,
            Object[] entries,
            Palette<T> palette,
            T[] out,
            int minX,
            int minY,
            int minZ,
            int maxX,
            int maxY,
            int maxZ) {
        int maxBitPos = (valuesPerLong - 1) * bits;
        if (entries != null) {
            int palLen = entries.length;
            for (int y = minY; y <= maxY; y++) {
                int yBase = y << 8;
                for (int z = minZ; z <= maxZ; z++) {
                    int row = yBase | (z << 4);
                    int startIdx = row | minX;
                    int endIdx = row | maxX;
                    int wordIdx =
                            cellLocator != null ? cellLocator.ijwfps$cellIndex(startIdx) : (startIdx / valuesPerLong);
                    int bitPos = (startIdx - wordIdx * valuesPerLong) * bits;
                    long word = data[wordIdx];
                    for (int idx = startIdx; idx <= endIdx; idx++) {
                        int palId = (int) ((word >>> bitPos) & mask);
                        Object e = palId < palLen ? entries[palId] : null;
                        out[idx] = e != null ? (T) e : palette.valueFor(palId);
                        bitPos += bits;
                        if (bitPos > maxBitPos && idx < endIdx) {
                            word = data[++wordIdx];
                            bitPos = 0;
                        }
                    }
                }
            }
            return;
        }
        for (int y = minY; y <= maxY; y++) {
            int yBase = y << 8;
            for (int z = minZ; z <= maxZ; z++) {
                int row = yBase | (z << 4);
                int startIdx = row | minX;
                int endIdx = row | maxX;
                int wordIdx = cellLocator != null ? cellLocator.ijwfps$cellIndex(startIdx) : (startIdx / valuesPerLong);
                int bitPos = (startIdx - wordIdx * valuesPerLong) * bits;
                long word = data[wordIdx];
                for (int idx = startIdx; idx <= endIdx; idx++) {
                    out[idx] = palette.valueFor((int) ((word >>> bitPos) & mask));
                    bitPos += bits;
                    if (bitPos > maxBitPos && idx < endIdx) {
                        word = data[++wordIdx];
                        bitPos = 0;
                    }
                }
            }
        }
    }
}
