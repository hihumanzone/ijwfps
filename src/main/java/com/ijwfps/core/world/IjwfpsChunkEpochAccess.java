package com.ijwfps.core.world;

/**
 * Tracks monotonic per-chunk block mutation epochs so stationary entity collision caches can verify
 * chunk geometry immutability in O(1).
 */
public interface IjwfpsChunkEpochAccess {
    long ijwfps$blockStateEpoch();
}
