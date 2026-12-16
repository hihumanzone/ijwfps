package com.ijwfps.core.world;

/**
 * Exposes a 64-section bitmask of randomly ticking chunk sections on {@code LevelChunk}.
 */
public interface IjwfpsLevelChunkTickMaskAccess {
    long ijwfps$tickingSectionsMask();

    boolean ijwfps$hasTickingSectionsMask();

    void ijwfps$setSectionTicking(int sectionIndex, boolean ticking);

    void ijwfps$recomputeTickingMask();
}
