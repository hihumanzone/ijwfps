package com.ijwfps.core.noise;

import it.unimi.dsi.fastutil.HashCommon;

/**
 * Direct-mapped primitive cache for {@code Aquifer$NoiseBasedAquifer.surfaceLevel(int, int)}.
 * Eliminates per-call {@code invokedynamic Long2IntFunction} capture and FastUtil map lookups.
 */
public final class AquiferSurfaceCache {
    private static final int SIZE = 128;
    private static final int MASK = SIZE - 1;

    private final long[] keys = new long[SIZE];
    private final int[] values = new int[SIZE];
    private final boolean[] occupied = new boolean[SIZE];

    public static int slot(long packedKey) {
        return (int) HashCommon.mix(packedKey) & MASK;
    }

    public boolean contains(long packedKey, int slot) {
        return occupied[slot] && keys[slot] == packedKey;
    }

    public int valueAt(int slot) {
        return values[slot];
    }

    public void put(long packedKey, int slot, int value) {
        keys[slot] = packedKey;
        values[slot] = value;
        occupied[slot] = true;
    }
}
