package com.ijwfps.mixin.vulkan;

import com.ijwfps.core.vulkan.IjwfpsEncoderBlitAccess;
import com.ijwfps.core.vulkan.IjwfpsVulkanSubmissionAccess;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanQueue;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPass;
import org.jspecify.annotations.Nullable;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Exposes {@code VulkanCommandEncoder}'s open primary {@code VkCommandBuffer} and stage wait helper
 * for single-command-buffer swapchain blitting ({@code V3-A3}).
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

    @Override
    public VkCommandBuffer ijwfps$commandBuffer() {
        return this.commandBuffer();
    }

    @Override
    public void ijwfps$flushIfTopStageHasSignals() {
        if (((IjwfpsVulkanSubmissionAccess) this.submissionBuilder).ijwfps$hasSignalsInTopStage()) {
            this.endCommandBuffer();
        }
    }

    @Override
    public void ijwfps$waitSemaphoreOnCurrentStage(long vkSemaphore, long value, long stageMask) {
        if (this.currentRenderPass != null) {
            throw new IllegalStateException("Cannot add semaphore operation while inside RenderPass");
        }
        ((IjwfpsVulkanSubmissionAccess) this.submissionBuilder)
                .ijwfps$waitSemaphoreOnCurrentStage(vkSemaphore, value, stageMask);
    }
}
