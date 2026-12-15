package com.ijwfps.mixin.vulkan;

import com.ijwfps.core.vulkan.PipelineCacheDiskStore;
import com.ijwfps.core.vulkan.PipelineCacheHolder;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanInstance;
import com.mojang.renderpearl.backend.vulkan.VulkanPhysicalDevice;
import com.mojang.renderpearl.backend.vulkan.checkpoints.CheckpointExtension;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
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
 * Adds a driver-validated, disk-persisted {@code VkPipelineCache} to {@code VulkanDevice} when Iris is absent.
 */
@Mixin(VulkanDevice.class)
public abstract class VulkanDevicePipelineCacheMixin implements PipelineCacheHolder {
    @Shadow
    @Final
    private VkDevice vkDevice;

    @Unique
    private long ijwfps$pipelineCache;

    @Unique
    private PipelineCacheDiskStore.DeviceIdentity ijwfps$deviceIdentity;

    @Unique
    private Path ijwfps$cacheDir;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ijwfps$initDiskPipelineCache(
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
        byte[] diskPayload = PipelineCacheDiskStore.loadPayload(this.ijwfps$cacheDir, this.ijwfps$deviceIdentity);
        this.ijwfps$pipelineCache = PipelineCacheDiskStore.createVkPipelineCache(this.vkDevice, diskPayload);
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ijwfps$saveDiskPipelineCache(CallbackInfo ci) {
        if (this.ijwfps$pipelineCache != 0L) {
            PipelineCacheDiskStore.saveVkPipelineCache(
                    this.vkDevice, this.ijwfps$pipelineCache, this.ijwfps$cacheDir, this.ijwfps$deviceIdentity);
        }
    }

    @Inject(
            method = "close",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/lwjgl/vulkan/VK12;vkDestroyDevice(Lorg/lwjgl/vulkan/VkDevice;Lorg/lwjgl/vulkan/VkAllocationCallbacks;)V"))
    private void ijwfps$destroyPipelineCache(CallbackInfo ci) {
        if (this.ijwfps$pipelineCache != 0L) {
            VK10.vkDestroyPipelineCache(this.vkDevice, this.ijwfps$pipelineCache, null);
            this.ijwfps$pipelineCache = 0L;
        }
    }

    @Override
    public long ijwfps$getPipelineCache() {
        return this.ijwfps$pipelineCache;
    }
}
