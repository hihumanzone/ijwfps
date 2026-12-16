package com.ijwfps.mixin.vulkan;

import com.ijwfps.core.vulkan.IjwfpsEncoderBlitAccess;
import com.ijwfps.core.vulkan.SurfaceBlitScratch;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.api.CommandEncoderBackend;
import com.mojang.renderpearl.backend.vulkan.D3D12GpuSurface;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import com.mojang.renderpearl.util.dx.DXUtils;
import com.mojang.renderpearl.util.dx.d3d12.D3D12CommandAllocator;
import com.mojang.renderpearl.util.dx.d3d12.D3D12CommandQueue;
import com.mojang.renderpearl.util.dx.d3d12.D3D12Fence;
import com.mojang.renderpearl.util.dx.d3d12.D3D12GraphicsCommandList;
import com.mojang.renderpearl.util.dx.d3d12.D3D12Resource;
import com.mojang.renderpearl.util.dx.dxgi.DXGISwapchain3;
import it.unimi.dsi.fastutil.longs.LongList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Applies single-command-buffer blit and off-heap scratch struct reuse to the Windows DXGI
 * interop swapchain path ({@code V3-A3}).
 */
@Mixin(D3D12GpuSurface.class)
public abstract class D3D12GpuSurfaceBlitMixin {
    @Shadow
    @Final
    private VulkanDevice vulkanDevice;

    @Shadow
    @Final
    private D3D12CommandQueue commandQueue;

    @Shadow
    @Final
    private D3D12Fence fence;

    @Shadow
    private long fenceValue;

    @Shadow
    @Final
    private long vkImportedSemaphore;

    @Shadow
    private boolean blitModeActive;

    @Shadow
    private @Nullable DXGISwapchain3 swapchain;

    @Shadow
    @Final
    private List<D3D12Resource> dxgiSwapchainImages;

    @Shadow
    @Final
    private List<D3D12Resource> d3dBlitTargets;

    @Shadow
    @Final
    private LongList vkImportedImages;

    @Shadow
    private int swapchainWidth;

    @Shadow
    private int swapchainHeight;

    @Shadow
    @Final
    private List<D3D12CommandAllocator> allocators;

    @Shadow
    private @Nullable D3D12GraphicsCommandList commandList;

    /**
     * @author IJWFPS
     * @reason Record D3D12 interop blit directly onto the primary command buffer with reused off-heap structs ({@code V3-A3}).
     */
    @Overwrite
    public void blitFromTexture(CommandEncoderBackend commandEncoder, GpuTextureView textureView) {
        if (this.swapchain == null) {
            throw new IllegalStateException();
        }

        int currentImageIndex = this.swapchain.currentBackBufferIndex();
        int targetCount = this.vkImportedImages.size();
        long vkBlitTarget = this.vkImportedImages.getLong(currentImageIndex % targetCount);
        D3D12Resource d3dBlitTarget = this.d3dBlitTargets.get(currentImageIndex % targetCount);

        VulkanCommandEncoder vulkanEncoder = (VulkanCommandEncoder) commandEncoder;
        VkCommandBuffer cmd = ((IjwfpsEncoderBlitAccess) vulkanEncoder).ijwfps$commandBuffer();
        int copyWidth = Math.min(this.swapchainWidth, textureView.getWidth(0));
        int copyHeight = Math.min(this.swapchainHeight, textureView.getHeight(0));
        long srcImage = ((VulkanGpuTexture) textureView.texture()).vkImage();

        SurfaceBlitScratch.get().blitD3d12(
                cmd,
                srcImage,
                vkBlitTarget,
                copyWidth,
                copyHeight,
                textureView.baseMipLevel(),
                this.vulkanDevice.graphicsQueue().queueFamilyIndex());

        vulkanEncoder.signalSemaphore(this.vkImportedSemaphore, ++this.fenceValue, 4096L);
        DXUtils.crashIfFailure(this.commandQueue.wait(this.fence, this.fenceValue));
        if (this.blitModeActive) {
            D3D12CommandAllocator allocator = this.allocators.get(currentImageIndex);
            allocator.reset();
            assert this.commandList != null;
            this.commandList.reset(allocator);
            this.commandList.copyResource(this.dxgiSwapchainImages.get(currentImageIndex), d3dBlitTarget);
            this.commandList.end();
            this.commandQueue.executeCommandList(this.commandList);
        }
    }
}
