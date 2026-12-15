package com.ijwfps.mixin.vulkan;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.DynamicGpuDataStorageMapped;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Raises undersized initial capacities on small {@code DynamicGpuDataStorageMapped} rings so first-frame draws
 * avoid repeated Vulkan buffer reallocations and {@code oldBuffers} churn.
 */
@Mixin(DynamicGpuDataStorageMapped.class)
public abstract class DynamicGpuDataStorageMappedMixin {
    @ModifyArg(
            method = "<init>",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;smallestEncompassingPowerOfTwo(I)I"),
            index = 0)
    private static int ijwfps$raiseSmallInitialCapacity(
            int initialCapacity, @Local(argsOnly = true, ordinal = 0) int blockSize) {
        if (blockSize <= 512 && initialCapacity < 64) {
            return 64;
        }
        return initialCapacity;
    }
}
