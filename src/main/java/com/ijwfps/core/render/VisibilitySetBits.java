package com.ijwfps.core.render;

import java.util.Set;
import net.minecraft.core.Direction;

/**
 * Bitmask representation of {@link net.minecraft.client.renderer.chunk.VisibilitySet} stored in a
 * single 64-bit {@code long} ({@code 6 * 6 = 36} bits), eliminating {@link java.util.BitSet}
 * objects, backing {@code long[1]} arrays, and {@code BitSet.expandTo} calls.
 */
public final class VisibilitySetBits {
    public static final int FACINGS = 6;
    public static final long ALL_VISIBLE_MASK = (1L << (FACINGS * FACINGS)) - 1L;
    private static final long[] SUBSET_PAIR_MASKS = new long[1 << FACINGS];

    static {
        for (int subset = 0; subset < SUBSET_PAIR_MASKS.length; subset++) {
            long mask = 0L;
            for (int o1 = 0; o1 < FACINGS; o1++) {
                if ((subset & (1 << o1)) != 0) {
                    int row = o1 * FACINGS;
                    for (int o2 = 0; o2 < FACINGS; o2++) {
                        if ((subset & (1 << o2)) != 0) {
                            mask |= 1L << (o1 + o2 * FACINGS);
                            mask |= 1L << (o2 + row);
                        }
                    }
                }
            }
            SUBSET_PAIR_MASKS[subset] = mask;
        }
    }

    private VisibilitySetBits() {}

    public static long set(long bits, Direction d1, Direction d2, boolean visible) {
        int o1 = d1.ordinal();
        int o2 = d2.ordinal();
        long mask = (1L << (o1 + o2 * FACINGS)) | (1L << (o2 + o1 * FACINGS));
        return visible ? (bits | mask) : (bits & ~mask);
    }

    public static long addAll(long bits, Set<Direction> directions) {
        if (directions.isEmpty()) {
            return bits;
        }
        int subset = 0;
        for (Direction dir : directions) {
            subset |= 1 << dir.ordinal();
        }
        return bits | SUBSET_PAIR_MASKS[subset];
    }

    public static long setAll(boolean visible) {
        return visible ? ALL_VISIBLE_MASK : 0L;
    }

    public static boolean visibilityBetween(long bits, Direction d1, Direction d2) {
        int idx = d1.ordinal() + d2.ordinal() * FACINGS;
        return ((bits >>> idx) & 1L) != 0L;
    }
}
