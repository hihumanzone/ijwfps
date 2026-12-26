package com.ijwfps.core.vulkan;

import com.ijwfps.bridge.vulkan.PersistentMappingTarget;

/**
 * Idempotent unmap callback that decrements the host mapping reference count without invoking {@code vmaUnmapMemory}.
 */
public final class PersistentUnmapRunnable implements Runnable {
    private final PersistentMappingTarget target;
    private boolean closed;

    public PersistentUnmapRunnable(PersistentMappingTarget target) {
        this.target = target;
    }

    @Override
    public void run() {
        if (!this.closed) {
            this.closed = true;
            this.target.ijwfps$decrementMappingRefCount();
        }
    }
}
