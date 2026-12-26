package com.ijwfps.bridge.worldgen;

import org.jspecify.annotations.Nullable;

/**
 * Internal flat-SoA search bridge on {@code Climate$RTree$Node} subclasses ({@code SubTree} and
 * {@code Leaf}) (RFC-035).
 */
public interface IjwfpsClimateNodeAccess<T> {
    Object ijwfps$searchSoA(long t, long h, long c, long e, long d, long w, @Nullable Object candidate);

    long ijwfps$distance6(long t, long h, long c, long e, long d, long w);
}
