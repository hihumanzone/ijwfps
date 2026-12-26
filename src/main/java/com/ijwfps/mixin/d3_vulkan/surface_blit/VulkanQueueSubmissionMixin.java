package com.ijwfps.mixin.d3_vulkan.surface_blit;

import com.ijwfps.bridge.vulkan.IjwfpsVulkanSubmissionAccess;
import com.mojang.renderpearl.backend.vulkan.VulkanQueue;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Allows {@code VulkanGpuSurface.blitFromTexture} to attach the binary swapchain acquire semaphore
 * wait directly onto the active submission stage without splitting offscreen work into an extra
 * {@code VkCommandBuffer}.
 */
@Mixin(VulkanQueue.Submission.class)
public abstract class VulkanQueueSubmissionMixin implements IjwfpsVulkanSubmissionAccess {
    @Shadow
    private boolean closed;

    @Shadow
    @Final
    private ReferenceArrayList<VulkanQueue.Submission.SubmitStage> stages;

    @Override
    public boolean ijwfps$hasSignalsInTopStage() {
        return !this.stages.isEmpty() && !this.stages.top().signals().isEmpty();
    }

    @Override
    public void ijwfps$waitSemaphoreOnCurrentStage(long vkSemaphore, long value, long stageMask) {
        if (this.closed) {
            throw new IllegalStateException("Attempt to use closed Submission");
        }
        if (this.stages.isEmpty() || !this.stages.top().signals().isEmpty()) {
            this.stages.add(new VulkanQueue.Submission.SubmitStage());
        }
        this.stages.top().waits().add(new VulkanQueue.Submission.SemaphoreOp(vkSemaphore, value, stageMask));
    }
}
