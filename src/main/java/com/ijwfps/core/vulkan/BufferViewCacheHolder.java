package com.ijwfps.core.vulkan;

import org.lwjgl.vulkan.VkDevice;

/**
 * Duck interface implemented on {@code VulkanGpuBuffer} subclasses capable of caching {@code VkBufferView}s.
 */
public interface BufferViewCacheHolder {
    /**
     * Returns an existing or newly created {@code VkBufferView} handle, or {@code 0L} on creation failure.
     */
    long ijwfps$getOrCreateBufferView(VkDevice vkDevice, long offset, long range, int vkFormat);
}
