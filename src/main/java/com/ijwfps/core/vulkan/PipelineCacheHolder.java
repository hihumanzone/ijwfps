package com.ijwfps.core.vulkan;

/**
 * Duck interface implemented on {@code VulkanDevice} to expose the disk-persisted {@code VkPipelineCache}.
 */
public interface PipelineCacheHolder {
    long ijwfps$getPipelineCache();
}
