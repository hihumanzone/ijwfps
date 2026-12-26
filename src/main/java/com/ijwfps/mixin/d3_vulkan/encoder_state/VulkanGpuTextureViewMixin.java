package com.ijwfps.mixin.d3_vulkan.encoder_state;

import com.ijwfps.core.vulkan.FramebufferInvalidationBus;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Publishes closed {@code VkImageView} handles to {@link FramebufferInvalidationBus} so all
 * active {@code VulkanCommandEncoder} framebuffer caches evict stale framebuffers safely.
 */
@Mixin(VulkanGpuTextureView.class)
public abstract class VulkanGpuTextureViewMixin {
    @Shadow
    @Final
    private long vkImageView;

    @Shadow
    private boolean closed;

    @Inject(method = "close", at = @At("HEAD"))
    private void ijwfps$invalidateCachedFramebuffers(CallbackInfo ci) {
        if (!this.closed && this.vkImageView != 0L) {
            FramebufferInvalidationBus.INSTANCE.publishClosedView(this.vkImageView);
        }
    }
}
