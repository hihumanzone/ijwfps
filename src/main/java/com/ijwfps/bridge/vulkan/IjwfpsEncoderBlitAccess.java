package com.ijwfps.bridge.vulkan;

import com.ijwfps.core.vulkan.SurfaceBlitScratch;
import org.lwjgl.vulkan.VkCommandBuffer;

/**
 * Bridge exposing {@code VulkanCommandEncoder}'s open primary command buffer, off-heap blit
 * scratch structs, and active-stage semaphore wait helper to swapchain blitting without allocating
 * a second transient command buffer per frame.
 */
public interface IjwfpsEncoderBlitAccess {
    boolean ijwfps$canSingleCbBlit();

    VkCommandBuffer ijwfps$commandBuffer();

    SurfaceBlitScratch ijwfps$blitScratch();

    void ijwfps$flushIfTopStageHasSignals();

    void ijwfps$waitSemaphoreOnCurrentStage(long vkSemaphore, long value, long stageMask);
}
