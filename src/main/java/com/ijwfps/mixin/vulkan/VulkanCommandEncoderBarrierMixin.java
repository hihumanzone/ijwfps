package com.ijwfps.mixin.vulkan;

import com.ijwfps.core.vulkan.DescriptorScratch;
import com.ijwfps.core.vulkan.VulkanEncoderAccess;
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
 * Narrows RenderPearl's blanket {@code ALL_COMMANDS -> ALL_COMMANDS} pipeline barriers to exact
 * producer stages and access masks using reusable off-heap {@code VkDependencyInfo} structs.
 * Priority 1100 ensures Iris's {@code submitRenderPass} {@code WrapOperation} executes outside ours.
 */
@Mixin(value = VulkanCommandEncoder.class, priority = 1100)
public abstract class VulkanCommandEncoderBarrierMixin {
    @Shadow
    protected abstract VkCommandBuffer commandBuffer();

    @Unique
    private static final long TRANSFER_STAGE = KHRSynchronization2.VK_PIPELINE_STAGE_2_TRANSFER_BIT_KHR;

    @Unique
    private static final long TRANSFER_WRITE_ACCESS = KHRSynchronization2.VK_ACCESS_2_TRANSFER_WRITE_BIT_KHR;

    @Unique
    private static final long RENDER_PASS_SRC_STAGES =
            KHRSynchronization2.VK_PIPELINE_STAGE_2_VERTEX_SHADER_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_EARLY_FRAGMENT_TESTS_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_LATE_FRAGMENT_TESTS_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_FRAGMENT_SHADER_BIT_KHR;

    @Unique
    private static final long RENDER_PASS_SRC_ACCESS =
            KHRSynchronization2.VK_ACCESS_2_COLOR_ATTACHMENT_WRITE_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_SHADER_WRITE_BIT_KHR;

    @Unique
    private static final long ALL_COMMANDS_STAGE = KHRSynchronization2.VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT_KHR;

    @Unique
    private static final long MEMORY_RW_ACCESS =
            KHRSynchronization2.VK_ACCESS_2_MEMORY_READ_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_MEMORY_WRITE_BIT_KHR;

    @WrapOperation(
            method = "submitRenderPass",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder;memoryBarrier(Lorg/lwjgl/system/MemoryStack;)V"))
    private void ijwfps$scopedRenderPassBarrier(
            VulkanCommandEncoder self, MemoryStack stack, Operation<Void> original) {
        if (self instanceof VulkanEncoderAccess) {
            ijwfps$emitScopedBarrier(self, stack, RENDER_PASS_SRC_STAGES, RENDER_PASS_SRC_ACCESS);
            return;
        }
        original.call(self, stack);
    }

    @Redirect(
            method = {
                    "clearColorTexture",
                    "clearColorAndDepthTextures",
                    "clearDepthTexture",
                    "clearStencilTexture",
                    "writeToBuffer",
                    "copyToBuffer",
                    "writeToTexture",
                    "copyBufferToTexture",
                    "copyTextureToBuffer",
                    "copyTextureToTexture"
            },
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder;memoryBarrier(Lorg/lwjgl/system/MemoryStack;)V"))
    private void ijwfps$scopedTransferBarrier(VulkanCommandEncoder self, MemoryStack stack) {
        ijwfps$emitScopedBarrier(self, stack, TRANSFER_STAGE, TRANSFER_WRITE_ACCESS);
    }

    @Unique
    private void ijwfps$emitScopedBarrier(
            VulkanCommandEncoder self, MemoryStack stack, long srcStage, long srcAccess) {
        if (self instanceof VulkanEncoderAccess access) {
            DescriptorScratch scratch = access.ijwfps$scratch();
            KHRSynchronization2.vkCmdPipelineBarrier2KHR(
                    this.commandBuffer(),
                    scratch.barrierDependency(srcStage, srcAccess, ALL_COMMANDS_STAGE, MEMORY_RW_ACCESS));
            return;
        }
        VulkanCommandEncoder.memoryBarrier(this.commandBuffer(), stack);
    }
}
