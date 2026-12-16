package com.ijwfps.mixin.vulkan;

import com.ijwfps.core.vulkan.IjwfpsEncoderBlitAccess;
import com.ijwfps.core.vulkan.SurfaceBlitScratch;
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
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Unifies swapchain blitting onto the encoder's primary {@code VkCommandBuffer} with reused
 * off-heap synchronization structs and exact {@code BLIT_BIT} semaphore wait/signal ({@code V3-A3}).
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

    /**
     * @author IJWFPS
     * @reason Record swapchain layout transitions and blit onto the primary command buffer without
     *     three MemoryStack scopes or a second transient VkCommandBuffer ({@code V3-A3}).
     */
    @Overwrite
    public void blitFromTexture(CommandEncoderBackend commandEncoder, GpuTextureView textureView) {
        if (this.swapchainOutOfDate) {
            throw new IllegalStateException("Attempt to use out of date swapchain");
        }
        if (this.currentImageIndex == -1) {
            throw new AssertionError("No swapchain image acquired");
        }

        VulkanCommandEncoder vulkanEncoder = (VulkanCommandEncoder) commandEncoder;
        IjwfpsEncoderBlitAccess blitAccess = (IjwfpsEncoderBlitAccess) vulkanEncoder;
        blitAccess.ijwfps$flushIfTopStageHasSignals();

        VkCommandBuffer cmd = blitAccess.ijwfps$commandBuffer();
        int copyWidth = Math.min(this.swapchainWidth, textureView.getWidth(0));
        int copyHeight = Math.min(this.swapchainHeight, textureView.getHeight(0));
        long srcImage = ((VulkanGpuTexture) textureView.texture()).vkImage();
        long swapchainImage = this.swapchainImages.getLong(this.currentImageIndex);

        SurfaceBlitScratch.get().blitVulkan(
                cmd, srcImage, swapchainImage, copyWidth, copyHeight, textureView.baseMipLevel());

        blitAccess.ijwfps$waitSemaphoreOnCurrentStage(
                this.acquireSemaphores[this.currentAcquireSemaphore],
                0L,
                KHRSynchronization2.VK_PIPELINE_STAGE_2_BLIT_BIT_KHR);
        vulkanEncoder.signalSemaphore(
                this.presentSemaphores[this.currentImageIndex],
                0L,
                KHRSynchronization2.VK_PIPELINE_STAGE_2_BLIT_BIT_KHR);
    }
}
