package com.ijwfps.bridge.vulkan;

import org.lwjgl.vulkan.VkDevice;

/**
 * Duck interface implemented on {@code VulkanGpuBuffer} subclasses capable of caching persistent
 * {@code VkBufferView} handles.
 */
public interface BufferViewCacheHolder {
    /**
     * Returns an existing or newly created {@code VkBufferView} handle, or {@code 0L} when the
     * persistent cache is full or the buffer is already closed (signaling fallback to transient
     * per-submit view handling).
     */
    long ijwfps$getOrCreateBufferView(VkDevice vkDevice, long offset, long range, int vkFormat);
}
