package com.ijwfps.bridge.worldgen;

import net.minecraft.world.level.biome.Climate;

/**
 * Direct zero-allocation 6-coordinate search bridge on {@link Climate.RTree} and
 * {@link Climate.ParameterList} (RFC-035).
 */
public interface IjwfpsClimateRTreeAccess<T> {
    T ijwfps$searchDirect(long t, long h, long c, long e, long d, long w);
}
