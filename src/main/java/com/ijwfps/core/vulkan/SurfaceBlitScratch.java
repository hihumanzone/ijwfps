package com.ijwfps.core.vulkan;

import org.lwjgl.vulkan.KHRSynchronization2;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDependencyInfo;
import org.lwjgl.vulkan.VkImageBlit;
import org.lwjgl.vulkan.VkImageMemoryBarrier2;
import org.lwjgl.vulkan.VkImageSubresourceLayers;
import org.lwjgl.vulkan.VkImageSubresourceRange;
import org.lwjgl.vulkan.VkMemoryBarrier2;
import org.lwjgl.vulkan.VkOffset3D;

/**
 * Reusable off-heap synchronization2 and image-blit structs owned per {@code VulkanCommandEncoder}
 * and deterministically freed after {@code VulkanQueue.waitIdle()} on encoder teardown.
 *
 * <p>Preserves vanilla RenderPearl's exact pre-blit and post-blit barriers, including the
 * post-blit {@code VkMemoryBarrier2} protecting {@code mainRenderTarget} against inter-frame
 * write-after-read hazards on both native Vulkan and Windows D3D12 interop surfaces.
 */
public final class SurfaceBlitScratch {
    private static final int IMAGE_LAYOUT_UNDEFINED = 0;
    private static final int IMAGE_LAYOUT_GENERAL = 1;
    private static final int IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL = 7;
    private static final int IMAGE_LAYOUT_PRESENT_SRC_KHR = 1000001002;
    private static final int QUEUE_FAMILY_IGNORED = -1;
    private static final int QUEUE_FAMILY_EXTERNAL = -2;

    private final VkImageMemoryBarrier2.Buffer preImageBarriers = VkImageMemoryBarrier2.calloc(1);
    private final VkDependencyInfo preDepInfo = VkDependencyInfo.calloc();
    private final VkImageBlit.Buffer blitRegion = VkImageBlit.calloc(1);
    private final VkImageMemoryBarrier2.Buffer postImageBarriers = VkImageMemoryBarrier2.calloc(1);
    private final VkMemoryBarrier2.Buffer postMemBarriers = VkMemoryBarrier2.calloc(1);
    private final VkDependencyInfo postDepInfo = VkDependencyInfo.calloc();

    public SurfaceBlitScratch() {
        VkImageMemoryBarrier2 pre = this.preImageBarriers.get(0);
        pre.sType$Default();
        pre.srcStageMask(0L);
        pre.srcAccessMask(0L);
        pre.oldLayout(IMAGE_LAYOUT_UNDEFINED);
        pre.newLayout(IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
        pre.srcQueueFamilyIndex(QUEUE_FAMILY_IGNORED);
        pre.dstQueueFamilyIndex(QUEUE_FAMILY_IGNORED);
        initColorRange(pre.subresourceRange());
        this.preDepInfo.sType$Default();
        this.preDepInfo.pImageMemoryBarriers(this.preImageBarriers);

        VkImageBlit blit = this.blitRegion.get(0);
        VkImageSubresourceLayers srcSub = blit.srcSubresource();
        srcSub.aspectMask(1);
        srcSub.baseArrayLayer(0);
        srcSub.layerCount(1);
        VkImageSubresourceLayers dstSub = blit.dstSubresource();
        dstSub.aspectMask(1);
        dstSub.mipLevel(0);
        dstSub.baseArrayLayer(0);
        dstSub.layerCount(1);
        VkOffset3D.Buffer srcOffsets = blit.srcOffsets();
        srcOffsets.position(0).x(0).y(0).z(0);
        srcOffsets.position(0);
        VkOffset3D.Buffer dstOffsets = blit.dstOffsets();
        dstOffsets.position(0).x(0).y(0).z(0);
        dstOffsets.position(0);

        VkImageMemoryBarrier2 post = this.postImageBarriers.get(0);
        post.sType$Default();
        post.oldLayout(IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
        post.dstStageMask(KHRSynchronization2.VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT_KHR);
        post.dstAccessMask(0L);
        initColorRange(post.subresourceRange());

        VkMemoryBarrier2 mem = this.postMemBarriers.get(0);
        mem.sType$Default();
        mem.srcAccessMask(KHRSynchronization2.VK_ACCESS_2_TRANSFER_READ_BIT_KHR);
        mem.dstStageMask(KHRSynchronization2.VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT_KHR);
        mem.dstAccessMask(KHRSynchronization2.VK_ACCESS_2_MEMORY_READ_BIT_KHR
                | KHRSynchronization2.VK_ACCESS_2_MEMORY_WRITE_BIT_KHR);

        this.postDepInfo.sType$Default();
        this.postDepInfo.pMemoryBarriers(this.postMemBarriers);
        this.postDepInfo.pImageMemoryBarriers(this.postImageBarriers);
    }

    private static void initColorRange(VkImageSubresourceRange range) {
        range.aspectMask(1);
        range.baseMipLevel(0);
        range.levelCount(1);
        range.baseArrayLayer(0);
        range.layerCount(1);
    }

    public void blitVulkan(
            VkCommandBuffer cmd, long srcImage, long swapchainImage, int copyWidth, int copyHeight, int srcMipLevel) {
        VkImageMemoryBarrier2 pre = this.preImageBarriers.get(0);
        // Must overlap the acquire semaphore's BLIT_BIT wait stage so the UNDEFINED -> TRANSFER_DST
        // layout transition has a valid execution dependency after vkAcquireNextImageKHR (SyncVal).
        pre.srcStageMask(KHRSynchronization2.VK_PIPELINE_STAGE_2_BLIT_BIT_KHR);
        pre.dstStageMask(KHRSynchronization2.VK_PIPELINE_STAGE_2_BLIT_BIT_KHR);
        pre.dstAccessMask(KHRSynchronization2.VK_ACCESS_2_TRANSFER_WRITE_BIT_KHR);
        pre.image(swapchainImage);
        KHRSynchronization2.vkCmdPipelineBarrier2KHR(cmd, this.preDepInfo);

        recordFlipBlit(cmd, srcImage, swapchainImage, copyWidth, copyHeight, srcMipLevel);

        VkImageMemoryBarrier2 post = this.postImageBarriers.get(0);
        post.srcStageMask(KHRSynchronization2.VK_PIPELINE_STAGE_2_BLIT_BIT_KHR);
        post.srcAccessMask(KHRSynchronization2.VK_ACCESS_2_TRANSFER_WRITE_BIT_KHR);
        post.newLayout(IMAGE_LAYOUT_PRESENT_SRC_KHR);
        post.srcQueueFamilyIndex(QUEUE_FAMILY_IGNORED);
        post.dstQueueFamilyIndex(QUEUE_FAMILY_IGNORED);
        post.image(swapchainImage);

        this.postMemBarriers.get(0).srcStageMask(KHRSynchronization2.VK_PIPELINE_STAGE_2_BLIT_BIT_KHR);
        KHRSynchronization2.vkCmdPipelineBarrier2KHR(cmd, this.postDepInfo);
    }

    public void blitD3d12(
            VkCommandBuffer cmd,
            long srcImage,
            long vkBlitTarget,
            int copyWidth,
            int copyHeight,
            int srcMipLevel,
            int graphicsQueueFamilyIndex) {
        VkImageMemoryBarrier2 pre = this.preImageBarriers.get(0);
        pre.srcStageMask(0L);
        pre.dstStageMask(KHRSynchronization2.VK_PIPELINE_STAGE_2_TRANSFER_BIT_KHR);
        pre.dstAccessMask(KHRSynchronization2.VK_ACCESS_2_TRANSFER_WRITE_BIT_KHR);
        pre.image(vkBlitTarget);
        KHRSynchronization2.vkCmdPipelineBarrier2KHR(cmd, this.preDepInfo);

        recordFlipBlit(cmd, srcImage, vkBlitTarget, copyWidth, copyHeight, srcMipLevel);

        VkImageMemoryBarrier2 post = this.postImageBarriers.get(0);
        post.srcStageMask(KHRSynchronization2.VK_PIPELINE_STAGE_2_TRANSFER_BIT_KHR);
        post.srcAccessMask(KHRSynchronization2.VK_ACCESS_2_TRANSFER_WRITE_BIT_KHR);
        post.newLayout(IMAGE_LAYOUT_GENERAL);
        post.srcQueueFamilyIndex(graphicsQueueFamilyIndex);
        post.dstQueueFamilyIndex(QUEUE_FAMILY_EXTERNAL);
        post.image(vkBlitTarget);

        this.postMemBarriers.get(0).srcStageMask(KHRSynchronization2.VK_PIPELINE_STAGE_2_TRANSFER_BIT_KHR);
        KHRSynchronization2.vkCmdPipelineBarrier2KHR(cmd, this.postDepInfo);
    }

    private void recordFlipBlit(
            VkCommandBuffer cmd, long srcImage, long dstImage, int copyWidth, int copyHeight, int srcMipLevel) {
        VkImageBlit blit = this.blitRegion.get(0);
        blit.srcSubresource().mipLevel(srcMipLevel);
        VkOffset3D.Buffer srcOffsets = blit.srcOffsets();
        srcOffsets.position(1).x(copyWidth).y(copyHeight).z(1);
        srcOffsets.position(0);
        VkOffset3D.Buffer dstOffsets = blit.dstOffsets();
        dstOffsets.position(0).x(0).y(copyHeight).z(0);
        dstOffsets.position(1).x(copyWidth).y(0).z(1);
        dstOffsets.position(0);
        VK12.vkCmdBlitImage(
                cmd, srcImage, IMAGE_LAYOUT_GENERAL, dstImage, IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, this.blitRegion, 0);
    }

    public void free() {
        this.preImageBarriers.free();
        this.preDepInfo.free();
        this.blitRegion.free();
        this.postImageBarriers.free();
        this.postMemBarriers.free();
        this.postDepInfo.free();
    }
}
