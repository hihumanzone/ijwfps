package com.ijwfps.bridge.vulkan;

import com.ijwfps.core.vulkan.DescriptorScratch;
import com.ijwfps.core.vulkan.FrameDescriptorCache;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import org.jspecify.annotations.Nullable;
import org.lwjgl.vulkan.VkCommandBuffer;

/**
 * Internal bridge on {@code VulkanCommandEncoder} providing access to reusable off-heap
 * {@link DescriptorScratch}, per-submit {@link FrameDescriptorCache}, scoped barrier emission,
 * and coalesced staged vertex+index buffer uploads.
 */
public interface VulkanEncoderAccess {
    DescriptorScratch ijwfps$scratch();

    FrameDescriptorCache ijwfps$descriptorCache();

    long ijwfps$allocateDescriptorSet(long descriptorSetLayout);

    void ijwfps$queueDestroyBufferView(long vkBufferView);

    void ijwfps$emitTransientBufferBarrier(VkCommandBuffer transientCmd);

    void ijwfps$copyStagedBuffers(
            GpuBuffer stagingBuffer,
            GpuBuffer vertexGpuBuffer,
            @Nullable GpuBuffer indexGpuBuffer,
            long vertexBufferSize,
            long indexBufferSize);
}
