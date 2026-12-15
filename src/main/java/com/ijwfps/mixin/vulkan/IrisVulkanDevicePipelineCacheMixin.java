package com.ijwfps.mixin.vulkan;

import com.ijwfps.IjwfpsConfig;
import com.ijwfps.core.vulkan.PipelineCacheDiskStore;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanInstance;
import com.mojang.renderpearl.backend.vulkan.VulkanPhysicalDevice;
import com.mojang.renderpearl.backend.vulkan.checkpoints.CheckpointExtension;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkDevice;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Seeds and persists Iris's own in-memory {@code VkPipelineCache} on disk when Iris is loaded
 * using {@code vkMergePipelineCaches}, avoiding duplicate caches and maintaining Iris shader compatibility.
 * Priority 900 ensures disk save executes cleanly before Iris's default priority 1000 teardown.
 */
@Mixin(value = VulkanDevice.class, priority = 900)
public abstract class IrisVulkanDevicePipelineCacheMixin {
    @Shadow
    @Final
    private VkDevice vkDevice;

    @Unique
    private long ijwfps$irisPipelineCache;

    @Unique
    private PipelineCacheDiskStore.DeviceIdentity ijwfps$deviceIdentity;

    @Unique
    private Path ijwfps$cacheDir;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ijwfps$seedIrisPipelineCache(
            VulkanInstance instance,
            VulkanPhysicalDevice physicalDevice,
            FeatureSet features,
            VkDevice vkDev,
            long vma,
            CheckpointExtension checkpoints,
            CallbackInfo ci) {
        this.ijwfps$deviceIdentity = PipelineCacheDiskStore.DeviceIdentity.fromPhysicalDevice(
                physicalDevice.vkPhysicalDeviceProperties());
        this.ijwfps$cacheDir = FabricLoader.getInstance().getConfigDir().resolve("ijwfps_cache");
        long irisCache = ijwfps$readIrisPipelineCache();
        this.ijwfps$irisPipelineCache = irisCache;
        if (irisCache == 0L) {
            return;
        }
        byte[] diskPayload = PipelineCacheDiskStore.loadPayload(this.ijwfps$cacheDir, this.ijwfps$deviceIdentity);
        if (diskPayload == null || diskPayload.length == 0) {
            return;
        }
        long tempCache = PipelineCacheDiskStore.createVkPipelineCache(this.vkDevice, diskPayload);
        if (tempCache != 0L) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                VK10.vkMergePipelineCaches(this.vkDevice, irisCache, stack.longs(tempCache));
            } catch (Throwable t) {
                IjwfpsConfig.LOGGER.debug("Failed to merge cached VkPipelineCache into Iris cache", t);
            } finally {
                VK10.vkDestroyPipelineCache(this.vkDevice, tempCache, null);
            }
        }
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ijwfps$saveIrisPipelineCache(CallbackInfo ci) {
        long cache = this.ijwfps$irisPipelineCache;
        this.ijwfps$irisPipelineCache = 0L;
        if (cache != 0L && this.ijwfps$cacheDir != null && this.ijwfps$deviceIdentity != null) {
            try {
                PipelineCacheDiskStore.saveVkPipelineCache(
                        this.vkDevice, cache, this.ijwfps$cacheDir, this.ijwfps$deviceIdentity);
            } catch (Throwable t) {
                IjwfpsConfig.LOGGER.debug("Failed to persist Iris VkPipelineCache cleanly", t);
            }
        }
    }

    @Unique
    private long ijwfps$readIrisPipelineCache() {
        try {
            Object result = this.getClass().getMethod("iris$getPipelineCache").invoke(this);
            if (result instanceof Long l) {
                return l;
            }
        } catch (Throwable ignored) {
        }
        return 0L;
    }
}
