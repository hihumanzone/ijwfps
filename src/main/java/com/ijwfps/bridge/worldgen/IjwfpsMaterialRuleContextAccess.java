package com.ijwfps.bridge.worldgen;

import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;

/**
 * Bridge on {@link net.minecraft.world.level.levelgen.material.MaterialRuleContext} to acquire and
 * release worker-thread pooled {@link DensityBuffer} instances across a chunk terrain fill (RFC-034).
 */
public interface IjwfpsMaterialRuleContextAccess {
    DensityBuffer ijwfps$acquirePooledBuffer(int size);

    void ijwfps$releasePooledBuffers();
}
