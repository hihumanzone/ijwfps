package com.ijwfps.core.vulkan;

/**
 * Callback interface invoked when closing a persistently mapped {@code GpuBufferSlice.MappedView}.
 */
public interface PersistentMappingTarget {
    void ijwfps$decrementMappingRefCount();
}
