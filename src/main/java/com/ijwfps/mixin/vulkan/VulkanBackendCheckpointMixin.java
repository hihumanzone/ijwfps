package com.ijwfps.mixin.vulkan;

import com.ijwfps.IjwfpsConfig;
import com.mojang.renderpearl.api.device.GpuDebugOptions;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps {@code VulkanBackend.createDevice()} on {@code NoopCheckpointExtension.INSTANCE} whenever
 * Vulkan validation layers and {@code -Dijwfps.vulkanCheckpoints=true} are both inactive,
 * eliminating 16-26+ driver diagnostic checkpoint commands and heap Checkpoint wrappers per frame.
 */
@Mixin(VulkanBackend.class)
public abstract class VulkanBackendCheckpointMixin {
    @Unique
    private boolean ijwfps$allowCheckpoints;

    @Inject(method = "createDevice", at = @At("HEAD"))
    private void ijwfps$recordCheckpointPolicy(
            String applicationName,
            int applicationVersion,
            GpuDebugOptions debugOptions,
            CallbackInfoReturnable<GpuDevice> cir) {
        this.ijwfps$allowCheckpoints =
                IjwfpsConfig.VULKAN_CHECKPOINTS_ENABLED || debugOptions.useValidationLayers();
    }

    @Redirect(
            method = "createDevice",
            at = @At(value = "INVOKE", target = "Ljava/util/Set;contains(Ljava/lang/Object;)Z"))
    private boolean ijwfps$skipNonDebugCheckpoints(Set<?> enabledFeatureSets, Object featureSet) {
        if (!this.ijwfps$allowCheckpoints
                && (featureSet == VulkanFeatureSets.AMD_BUFFER_MARKER_FEATURESET
                        || featureSet == VulkanFeatureSets.NV_DIAGNOSTIC_CHECKPOINT_FEATURESET)) {
            return false;
        }
        return enabledFeatureSets.contains(featureSet);
    }
}
