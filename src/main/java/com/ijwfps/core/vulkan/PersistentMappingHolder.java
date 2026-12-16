package com.ijwfps.core.vulkan;

/**
 * Duck interface implemented on {@code VulkanGpuBuffer$Direct} to expose its persistently mapped native address.
 */
public interface PersistentMappingHolder {
    long ijwfps$persistentAddress();

    long ijwfps$ensurePersistentAddress();
}
