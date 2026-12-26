package com.ijwfps.bridge.vulkan;

/**
 * Bridge on {@code VulkanQueue$Submission} to attach a binary swapchain acquire wait to the
 * active submission stage without splitting offscreen rendering from swapchain blitting.
 */
public interface IjwfpsVulkanSubmissionAccess {
    boolean ijwfps$hasSignalsInTopStage();

    void ijwfps$waitSemaphoreOnCurrentStage(long vkSemaphore, long value, long stageMask);
}
