package com.ijwfps.bridge.vulkan;

/**
 * Duck interface implemented on {@code VulkanGpuBuffer$Direct} to expose its persistently mapped
 * native address and memory-property capability flags.
 */
public interface PersistentMappingHolder {
    long ijwfps$ensurePersistentAddress();

    /**
     * Returns {@code true} iff this buffer's backing Vulkan memory has all three flags
     * {@code HOST_VISIBLE | HOST_COHERENT | HOST_CACHED}, making both CPU writes and
     * {@code decodeSortingPoints} readbacks full L1/L2-cached DRAM speed (RFC-040).
     */
    default boolean ijwfps$isHostCachedCoherent() {
        return false;
    }
}
