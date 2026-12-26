package com.ijwfps.mixin.d3_vulkan.checkpoints;

import com.mojang.renderpearl.api.device.GpuDebugOptions;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import java.util.HashSet;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Strips GPU diagnostic checkpoint extensions ({@code VK_NV_device_diagnostic_checkpoints} and
 * {@code VK_AMD_buffer_marker}) from optional Vulkan device feature sets BEFORE {@code vkCreateDevice}
 * whenever validation layers are inactive, keeping both the driver and RenderPearl on the zero-overhead
 * non-diagnostic path.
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
        this.ijwfps$allowCheckpoints = debugOptions.useValidationLayers();
    }

    @Redirect(
            method = "createDevice",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lcom/mojang/renderpearl/backend/vulkan/VulkanFeatureSets;optionalFeatureSets()Ljava/util/Set;"))
    private Set<FeatureSet> ijwfps$stripNonDebugCheckpointFeatureSets() {
        Set<FeatureSet> base = VulkanFeatureSets.optionalFeatureSets();
        if (this.ijwfps$allowCheckpoints) {
            return base;
        }
        Set<FeatureSet> filtered = new HashSet<>(base.size());
        for (FeatureSet fs : base) {
            if (fs != VulkanFeatureSets.AMD_BUFFER_MARKER_FEATURESET
                    && fs != VulkanFeatureSets.NV_DIAGNOSTIC_CHECKPOINT_FEATURESET) {
                filtered.add(fs);
            }
        }
        return filtered;
    }
}
