package com.ijwfps.bridge.entity;

/**
 * Exposes the mirrored {@code DATA_SHARED_FLAGS_ID} byte on {@code Entity} for zero-unboxing flag
 * reads across client rendering and server ticks.
 */
public interface EntitySharedFlagsAccess {
    byte ijwfps$sharedFlags();

    void ijwfps$setSharedFlagsMirror(byte flags);
}
