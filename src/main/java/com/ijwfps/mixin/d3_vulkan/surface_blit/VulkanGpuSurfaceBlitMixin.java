package com.ijwfps.mixin.d3_vulkan.surface_blit;

import com.ijwfps.bridge.vulkan.IjwfpsEncoderBlitAccess;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.api.CommandEncoderBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuSurface;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import it.unimi.dsi.fastutil.longs.LongList;
import org.lwjgl.vulkan.KHRSynchronization2;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Unifies swapchain blitting onto the encoder's primary {@code VkCommandBuffer} with reused
 * encoder-owned synchronization structs and exact {@code BLIT_BIT} semaphore wait/signal, falling
 * back safely to vanilla if the blit bridge is unavailable.
 */
@Mixin(VulkanGpuSurface.class)
public abstract class VulkanGpuSurfaceBlitMixin {
    @Shadow
    private int swapchainWidth;

    @Shadow
    private int swapchainHeight;

    @Shadow
    @Final
    private LongList swapchainImages;

    @Shadow
    @Final
    private long[] acquireSemaphores;

    @Shadow
    private int currentAcquireSemaphore;

    @Shadow
    private long[] presentSemaphores;

    @Shadow
    private int currentImageIndex;

    @Shadow
    private boolean swapchainOutOfDate;

    @Inject(method = "blitFromTexture", at = @At("HEAD"), cancellable = true)
    private void ijwfps$singleCbBlitFromTexture(
            CommandEncoderBackend commandEncoder, GpuTextureView textureView, CallbackInfo ci) {
        if (!(commandEncoder instanceof VulkanCommandEncoder vulkanEncoder)
                || !(commandEncoder instanceof IjwfpsEncoderBlitAccess blitAccess)
                || !blitAccess.ijwfps$canSingleCbBlit()) {
            return;
        }
        if (this.swapchainOutOfDate) {
            throw new IllegalStateException("Attempt to use out of date swapchain");
        }
        if (this.currentImageIndex == -1) {
            throw new AssertionError("No swapchain image acquired");
        }

        blitAccess.ijwfps$flushIfTopStageHasSignals();

        VkCommandBuffer cmd = blitAccess.ijwfps$commandBuffer();
        int copyWidth = Math.min(this.swapchainWidth, textureView.getWidth(0));
        int copyHeight = Math.min(this.swapchainHeight, textureView.getHeight(0));
        long srcImage = ((VulkanGpuTexture) textureView.texture()).vkImage();
        long swapchainImage = this.swapchainImages.getLong(this.currentImageIndex);

        blitAccess
                .ijwfps$blitScratch()
                .blitVulkan(cmd, srcImage, swapchainImage, copyWidth, copyHeight, textureView.baseMipLevel());

        blitAccess.ijwfps$waitSemaphoreOnCurrentStage(
                this.acquireSemaphores[this.currentAcquireSemaphore],
                0L,
                KHRSynchronization2.VK_PIPELINE_STAGE_2_BLIT_BIT_KHR);
        vulkanEncoder.signalSemaphore(
                this.presentSemaphores[this.currentImageIndex],
                0L,
                KHRSynchronization2.VK_PIPELINE_STAGE_2_BLIT_BIT_KHR);
        ci.cancel();
    }
}
