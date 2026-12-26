package com.ijwfps.mixin.d3_vulkan.surface_blit;

import com.ijwfps.bridge.vulkan.IjwfpsEncoderBlitAccess;
import com.ijwfps.bridge.vulkan.IjwfpsVulkanSubmissionAccess;
import com.ijwfps.core.vulkan.SurfaceBlitScratch;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanQueue;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPass;
import org.jspecify.annotations.Nullable;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Exposes {@code VulkanCommandEncoder}'s open primary {@code VkCommandBuffer}, encoder-owned
 * {@link SurfaceBlitScratch}, and current-stage semaphore wait helper for single-command-buffer
 * swapchain presentation, with deterministic post-{@code waitIdle()} native cleanup.
 */
@Mixin(VulkanCommandEncoder.class)
public abstract class VulkanCommandEncoderBlitMixin implements IjwfpsEncoderBlitAccess {
    @Shadow
    private @Nullable VulkanRenderPass currentRenderPass;

    @Shadow
    private VulkanQueue.Submission submissionBuilder;

    @Shadow
    private VkCommandBuffer commandBuffer() {
        throw new AssertionError();
    }

    @Shadow
    private void endCommandBuffer() {
        throw new AssertionError();
    }

    @Unique
    private @Nullable SurfaceBlitScratch ijwfps$blitScratch;

    @Override
    public boolean ijwfps$canSingleCbBlit() {
        return this.submissionBuilder instanceof IjwfpsVulkanSubmissionAccess;
    }

    @Override
    public VkCommandBuffer ijwfps$commandBuffer() {
        return this.commandBuffer();
    }

    @Override
    public SurfaceBlitScratch ijwfps$blitScratch() {
        SurfaceBlitScratch scratch = this.ijwfps$blitScratch;
        if (scratch == null) {
            scratch = new SurfaceBlitScratch();
            this.ijwfps$blitScratch = scratch;
        }
        return scratch;
    }

    @Override
    public void ijwfps$flushIfTopStageHasSignals() {
        if (this.submissionBuilder instanceof IjwfpsVulkanSubmissionAccess sub && sub.ijwfps$hasSignalsInTopStage()) {
            this.endCommandBuffer();
        }
    }

    @Override
    public void ijwfps$waitSemaphoreOnCurrentStage(long vkSemaphore, long value, long stageMask) {
        if (this.currentRenderPass != null) {
            throw new IllegalStateException("Cannot add semaphore operation while inside RenderPass");
        }
        if (this.submissionBuilder instanceof IjwfpsVulkanSubmissionAccess sub) {
            sub.ijwfps$waitSemaphoreOnCurrentStage(vkSemaphore, value, stageMask);
            return;
        }
        this.endCommandBuffer();
        this.submissionBuilder.waitSemaphore(vkSemaphore, value, stageMask);
    }

    @Inject(
            method = "destroy",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanQueue;waitIdle()V",
                            shift = At.Shift.AFTER))
    private void ijwfps$freeBlitScratchAfterWaitIdle(CallbackInfo ci) {
        if (this.ijwfps$blitScratch != null) {
            this.ijwfps$blitScratch.free();
            this.ijwfps$blitScratch = null;
        }
    }
}
