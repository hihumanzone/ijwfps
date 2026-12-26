package com.ijwfps.mixin.d3_vulkan.scoped_barriers;

import com.ijwfps.bridge.vulkan.VulkanEncoderAccess;
import com.ijwfps.core.vulkan.DescriptorScratch;
import com.ijwfps.core.vulkan.IjwfpsVulkanBarriers;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.KHRSynchronization2;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Narrows RenderPearl's blanket {@code ALL_COMMANDS -> ALL_COMMANDS} pipeline barriers to
 * spec-compliant producer/consumer stage and access masks using reusable off-heap
 * {@code VkDependencyInfo} structs. Priority 1100 ensures Iris's {@code submitRenderPass}
 * {@code WrapOperation} executes outside ours.
 */
@Mixin(value = VulkanCommandEncoder.class, priority = 1100)
public abstract class VulkanCommandEncoderBarrierMixin {
    @Shadow
    protected abstract VkCommandBuffer commandBuffer();

    @WrapOperation(
            method = "submitRenderPass",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lcom/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder;memoryBarrier(Lorg/lwjgl/system/MemoryStack;)V"))
    private void ijwfps$scopedRenderPassBarrier(
            VulkanCommandEncoder self, MemoryStack stack, Operation<Void> original) {
        if (self instanceof VulkanEncoderAccess) {
            ijwfps$emitScopedBarrier(
                    self,
                    stack,
                    IjwfpsVulkanBarriers.RENDER_PASS_SRC_STAGE,
                    IjwfpsVulkanBarriers.RENDER_PASS_SRC_ACCESS,
                    IjwfpsVulkanBarriers.RENDER_PASS_DST_STAGE,
                    IjwfpsVulkanBarriers.RENDER_PASS_DST_ACCESS);
            return;
        }
        original.call(self, stack);
    }

    @Redirect(
            method = {"writeToBuffer", "copyToBuffer"},
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lcom/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder;memoryBarrier(Lorg/lwjgl/system/MemoryStack;)V"))
    private void ijwfps$scopedBufferTransferBarrier(VulkanCommandEncoder self, MemoryStack stack) {
        ijwfps$emitScopedBarrier(
                self,
                stack,
                IjwfpsVulkanBarriers.TRANSFER_SRC_STAGE,
                IjwfpsVulkanBarriers.TRANSFER_SRC_ACCESS,
                IjwfpsVulkanBarriers.BUFFER_DST_STAGE,
                IjwfpsVulkanBarriers.BUFFER_DST_ACCESS);
    }

    @Redirect(
            method = {
                "clearColorTexture",
                "clearColorAndDepthTextures",
                "clearDepthTexture",
                "clearStencilTexture",
                "writeToTexture",
                "copyBufferToTexture",
                "copyTextureToTexture"
            },
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lcom/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder;memoryBarrier(Lorg/lwjgl/system/MemoryStack;)V"))
    private void ijwfps$scopedTextureTransferBarrier(VulkanCommandEncoder self, MemoryStack stack) {
        ijwfps$emitScopedBarrier(
                self,
                stack,
                IjwfpsVulkanBarriers.TRANSFER_SRC_STAGE,
                IjwfpsVulkanBarriers.TRANSFER_SRC_ACCESS,
                IjwfpsVulkanBarriers.TEXTURE_DST_STAGE,
                IjwfpsVulkanBarriers.TEXTURE_DST_ACCESS);
    }

    @Redirect(
            method = "copyTextureToBuffer",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lcom/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder;memoryBarrier(Lorg/lwjgl/system/MemoryStack;)V"))
    private void ijwfps$scopedReadbackTransferBarrier(VulkanCommandEncoder self, MemoryStack stack) {
        ijwfps$emitScopedBarrier(
                self,
                stack,
                IjwfpsVulkanBarriers.TRANSFER_SRC_STAGE,
                IjwfpsVulkanBarriers.TRANSFER_SRC_ACCESS,
                IjwfpsVulkanBarriers.READBACK_DST_STAGE,
                IjwfpsVulkanBarriers.READBACK_DST_ACCESS);
    }

    @Unique
    private void ijwfps$emitScopedBarrier(
            VulkanCommandEncoder self,
            MemoryStack stack,
            long srcStage,
            long srcAccess,
            long dstStage,
            long dstAccess) {
        if (self instanceof VulkanEncoderAccess access) {
            DescriptorScratch scratch = access.ijwfps$scratch();
            KHRSynchronization2.vkCmdPipelineBarrier2KHR(
                    this.commandBuffer(), scratch.barrierDependency(srcStage, srcAccess, dstStage, dstAccess));
            return;
        }
        VulkanCommandEncoder.memoryBarrier(this.commandBuffer(), stack);
    }
}
