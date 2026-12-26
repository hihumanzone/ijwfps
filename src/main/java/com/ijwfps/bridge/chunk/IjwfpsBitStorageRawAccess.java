package com.ijwfps.bridge.chunk;

/**
 * Exposes internal word-packing parameters of {@link net.minecraft.util.SimpleBitStorage} for
 * shift-based contiguous sub-box unpacking without per-voxel integer division (RFC-018).
 */
public interface IjwfpsBitStorageRawAccess {
    long[] ijwfps$rawData();

    int ijwfps$bits();

    long ijwfps$mask();

    int ijwfps$valuesPerLong();

    int ijwfps$cellIndex(int index);
}
