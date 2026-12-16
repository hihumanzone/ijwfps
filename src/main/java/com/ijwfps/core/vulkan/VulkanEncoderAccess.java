package com.ijwfps.core.vulkan;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDevice;

/**
 * Internal bridge exposed by {@code VulkanCommandEncoderMixin} to collaborating Vulkan mixins and helpers.
 */
public interface VulkanEncoderAccess {
    DescriptorScratch ijwfps$scratch();

    FrameDescriptorCache ijwfps$descriptorCache();

    long ijwfps$allocateDescriptorSet(long descriptorSetLayout);

    void ijwfps$queueDestroyBufferView(long vkBufferView);

    void ijwfps$invalidateFramebufferView(long vkImageView);

    VkDevice ijwfps$vkDevice();

    void ijwfps$copyToBufferNoBarrier(
            GpuBuffer source, long sourceOffset, GpuBuffer target, long targetOffset, long length);

    void ijwfps$emitBufferBarrier();

    void ijwfps$emitTransientBufferBarrier(VkCommandBuffer transientCmd);
}
