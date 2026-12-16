package com.ijwfps.core.entity;

/**
 * Exposes cached {@code Entity.DATA_SHARED_FLAGS_ID} glowing bit updated when synchronized entity
 * metadata changes, eliminating per-frame {@code SynchedEntityData.get} + virtual level dispatches.
 */
public interface IjwfpsEntityFlagBridge {
    void ijwfps$setClientGlowingFlag(boolean glowing);

    boolean ijwfps$clientGlowingFlag();
}
