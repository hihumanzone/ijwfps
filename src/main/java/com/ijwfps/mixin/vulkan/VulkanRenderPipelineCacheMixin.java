package com.ijwfps.mixin.vulkan;

import com.ijwfps.core.vulkan.PipelineCacheHolder;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Feeds {@code VulkanDevice}'s disk-persisted {@code VkPipelineCache} into {@code vkCreateGraphicsPipelines}
 * when Iris is not loaded.
 */
@Mixin(VulkanRenderPipeline.class)
public abstract class VulkanRenderPipelineCacheMixin {
    @ModifyArg(
            method = "compile",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/lwjgl/vulkan/VK12;vkCreateGraphicsPipelines(Lorg/lwjgl/vulkan/VkDevice;JLorg/lwjgl/vulkan/VkGraphicsPipelineCreateInfo$Buffer;Lorg/lwjgl/vulkan/VkAllocationCallbacks;Ljava/nio/LongBuffer;)I"),
            index = 1)
    private static long ijwfps$providePipelineCache(long existingCache, @Local(argsOnly = true) VulkanDevice device) {
        if (existingCache == 0L && device instanceof PipelineCacheHolder holder) {
            return holder.ijwfps$getPipelineCache();
        }
        return existingCache;
    }
}
