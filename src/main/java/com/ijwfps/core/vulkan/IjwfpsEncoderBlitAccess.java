package com.ijwfps.core.vulkan;

import org.lwjgl.vulkan.VkCommandBuffer;

/**
 * Bridge exposing {@code VulkanCommandEncoder} primary command-buffer and stage-wait helpers to
 * swapchain surface blitting without allocating a second command buffer.
 */
public interface IjwfpsEncoderBlitAccess {
    VkCommandBuffer ijwfps$commandBuffer();

    void ijwfps$flushIfTopStageHasSignals();

    void ijwfps$waitSemaphoreOnCurrentStage(long vkSemaphore, long value, long stageMask);
}
