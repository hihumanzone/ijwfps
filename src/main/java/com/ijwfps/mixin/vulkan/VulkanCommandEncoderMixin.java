package com.ijwfps.mixin.vulkan;

import com.ijwfps.core.vulkan.DescriptorScratch;
import com.ijwfps.core.vulkan.FrameDescriptorCache;
import com.ijwfps.core.vulkan.FramebufferCache;
import com.ijwfps.core.vulkan.IjwfpsVulkanBarriers;
import com.ijwfps.core.vulkan.VulkanEncoderAccess;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.backend.api.RenderPassBackend;
import com.mojang.renderpearl.backend.vulkan.Destroyable;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuBuffer;
import java.nio.LongBuffer;
import org.lwjgl.vulkan.KHRSynchronization2;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkAllocationCallbacks;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkFramebufferCreateInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Caches {@code VkFramebuffer} handles per {@code VulkanCommandEncoder}, pools per-submit descriptors and
 * native scratch buffers, and ensures deterministic cleanup on view close, submit rotation, and encoder teardown.
 */
@Mixin(VulkanCommandEncoder.class)
public abstract class VulkanCommandEncoderMixin implements VulkanEncoderAccess {
    @Shadow
    @Final
    private VulkanDevice device;

    @Shadow
    public abstract void queueForDestroy(Destroyable destroyable);

    @Shadow
    abstract long allocateDescriptorSet(long layout);

    @Shadow
    protected abstract VkCommandBuffer commandBuffer();

    @Unique
    private FramebufferCache ijwfps$fbCache;

    @Unique
    private boolean ijwfps$skipNextFramebufferDestroy;

    @Unique
    private DescriptorScratch ijwfps$scratch;

    @Unique
    private FrameDescriptorCache ijwfps$descriptorCache;

    @Override
    public DescriptorScratch ijwfps$scratch() {
        if (this.ijwfps$scratch == null) {
            this.ijwfps$scratch = new DescriptorScratch();
        }
        return this.ijwfps$scratch;
    }

    @Override
    public FrameDescriptorCache ijwfps$descriptorCache() {
        if (this.ijwfps$descriptorCache == null) {
            this.ijwfps$descriptorCache = new FrameDescriptorCache();
        }
        return this.ijwfps$descriptorCache;
    }

    @Override
    public long ijwfps$allocateDescriptorSet(long descriptorSetLayout) {
        return this.allocateDescriptorSet(descriptorSetLayout);
    }

    @Override
    public void ijwfps$queueDestroyBufferView(long vkBufferView) {
        if (vkBufferView != 0L) {
            VkDevice vkDev = this.device.vkDevice();
            this.queueForDestroy(() -> VK12.vkDestroyBufferView(vkDev, vkBufferView, null));
        }
    }

    @Override
    public void ijwfps$invalidateFramebufferView(long vkImageView) {
        if (this.ijwfps$fbCache != null) {
            this.ijwfps$fbCache.invalidateView(vkImageView);
        }
    }

    @Override
    public VkDevice ijwfps$vkDevice() {
        return this.device.vkDevice();
    }

    @Override
    public void ijwfps$copyToBufferNoBarrier(
            GpuBuffer source, long sourceOffset, GpuBuffer target, long targetOffset, long length) {
        DescriptorScratch scratch = this.ijwfps$scratch();
        VK12.vkCmdCopyBuffer(
                this.commandBuffer(),
                ((VulkanGpuBuffer) source).vkBuffer(),
                ((VulkanGpuBuffer) target).vkBuffer(),
                scratch.bufferCopy(sourceOffset, targetOffset, length));
    }

    @Override
    public void ijwfps$emitBufferBarrier() {
        DescriptorScratch scratch = this.ijwfps$scratch();
        KHRSynchronization2.vkCmdPipelineBarrier2KHR(
                this.commandBuffer(),
                scratch.barrierDependency(
                        IjwfpsVulkanBarriers.TRANSFER_SRC_STAGE,
                        IjwfpsVulkanBarriers.TRANSFER_SRC_ACCESS,
                        IjwfpsVulkanBarriers.BUFFER_DST_STAGE,
                        IjwfpsVulkanBarriers.BUFFER_DST_ACCESS));
    }

    @Override
    public void ijwfps$emitTransientBufferBarrier(VkCommandBuffer transientCmd) {
        DescriptorScratch scratch = this.ijwfps$scratch();
        KHRSynchronization2.vkCmdPipelineBarrier2KHR(
                transientCmd,
                scratch.barrierDependency(
                        IjwfpsVulkanBarriers.TRANSFER_SRC_STAGE,
                        IjwfpsVulkanBarriers.TRANSFER_SRC_ACCESS,
                        IjwfpsVulkanBarriers.BUFFER_DST_STAGE,
                        IjwfpsVulkanBarriers.BUFFER_DST_ACCESS));
    }

    @Inject(method = "createRenderPass", at = {@At("HEAD"), @At("RETURN")})
    private void ijwfps$resetManagedFramebufferFlag(
            RenderPassDescriptor descriptor, CallbackInfoReturnable<RenderPassBackend> cir) {
        this.ijwfps$skipNextFramebufferDestroy = false;
    }

    @Redirect(
            method = "createRenderPass",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/lwjgl/vulkan/VK12;vkCreateFramebuffer(Lorg/lwjgl/vulkan/VkDevice;Lorg/lwjgl/vulkan/VkFramebufferCreateInfo;Lorg/lwjgl/vulkan/VkAllocationCallbacks;Ljava/nio/LongBuffer;)I"))
    private int ijwfps$getOrCreateFramebuffer(
            VkDevice vkDevice,
            VkFramebufferCreateInfo createInfo,
            VkAllocationCallbacks allocator,
            LongBuffer pFramebuffer) {
        FramebufferCache cache = this.ijwfps$getOrCreateFbCache(vkDevice);
        cache.syncInvalidations();
        long cached = cache.find(createInfo);
        if (cached != 0L) {
            pFramebuffer.put(0, cached);
            this.ijwfps$skipNextFramebufferDestroy = true;
            return VK12.VK_SUCCESS;
        }
        int rc = VK12.vkCreateFramebuffer(vkDevice, createInfo, allocator, pFramebuffer);
        if (rc == VK12.VK_SUCCESS) {
            long created = pFramebuffer.get(0);
            if (created != 0L) {
                cache.insert(createInfo, created);
                this.ijwfps$skipNextFramebufferDestroy = true;
            } else {
                this.ijwfps$skipNextFramebufferDestroy = false;
            }
        } else {
            this.ijwfps$skipNextFramebufferDestroy = false;
        }
        return rc;
    }

    @Redirect(
            method = "createRenderPass",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder;queueForDestroy(Lcom/mojang/renderpearl/backend/vulkan/Destroyable;)V"))
    private void ijwfps$skipManagedFramebufferDestroy(VulkanCommandEncoder self, Destroyable destroyable) {
        if (this.ijwfps$skipNextFramebufferDestroy) {
            this.ijwfps$skipNextFramebufferDestroy = false;
            return;
        }
        self.queueForDestroy(destroyable);
    }

    @Inject(method = "submit", at = @At("HEAD"))
    private void ijwfps$onSubmitHead(CallbackInfo ci) {
        if (this.ijwfps$descriptorCache != null) {
            VkDevice vkDev = this.device.vkDevice();
            this.ijwfps$descriptorCache.endSubmit(
                    view -> this.queueForDestroy(() -> VK12.vkDestroyBufferView(vkDev, view, null)));
        }
    }

    @Inject(method = "destroy", at = @At("HEAD"))
    private void ijwfps$onDestroyHead(CallbackInfo ci) {
        if (this.ijwfps$fbCache != null) {
            this.ijwfps$fbCache.destroyAllImmediate();
            this.ijwfps$fbCache = null;
        }
        if (this.ijwfps$descriptorCache != null) {
            VkDevice vkDev = this.device.vkDevice();
            this.ijwfps$descriptorCache.endSubmit(
                    view -> this.queueForDestroy(() -> VK12.vkDestroyBufferView(vkDev, view, null)));
            this.ijwfps$descriptorCache = null;
        }
        if (this.ijwfps$scratch != null) {
            this.ijwfps$scratch.free();
            this.ijwfps$scratch = null;
        }
    }

    @Unique
    private FramebufferCache ijwfps$getOrCreateFbCache(VkDevice vkDevice) {
        if (this.ijwfps$fbCache == null) {
            this.ijwfps$fbCache = new FramebufferCache(
                    fb -> this.queueForDestroy(() -> VK12.vkDestroyFramebuffer(vkDevice, fb, null)),
                    fb -> VK12.vkDestroyFramebuffer(vkDevice, fb, null));
        }
        return this.ijwfps$fbCache;
    }
}
