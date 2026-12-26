package com.ijwfps.bridge.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

/**
 * Bridge on {@link net.minecraft.world.level.biome.CachedChunkBiomeResolver} for lazy on-demand
 * fiddle evaluation and uniform 8-corner fast path (RFC-035).
 */
public interface IjwfpsLazyFiddleAccess {
    Holder<Biome> ijwfps$getBiomeLazy(int x, int y, int z);
}
