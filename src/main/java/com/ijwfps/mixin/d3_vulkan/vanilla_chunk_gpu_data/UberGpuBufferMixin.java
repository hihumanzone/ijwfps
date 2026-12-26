package com.ijwfps.mixin.d3_vulkan.vanilla_chunk_gpu_data;

import com.mojang.blaze3d.vertex.StagingBuffer;
import com.mojang.blaze3d.vertex.TlsfAllocator;
import com.mojang.blaze3d.vertex.UberGpuBuffer;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.Map;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces the boxed {@code java.util.HashMap} in {@link UberGpuBuffer} with an open-addressed Fastutil
 * {@link Object2ObjectOpenHashMap}, removing {@code HashMap$Node} heap churn and cutting section lookup latency.
 */
@Mixin(UberGpuBuffer.class)
public abstract class UberGpuBufferMixin<T> {
    @Shadow
    @Final
    @Mutable
    private Map<T, TlsfAllocator.Allocation> allocationMap;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ijwfps$useOpenHashMap(
            String name, int usage, int heapSize, int alignSize, StagingBuffer staging, CallbackInfo ci) {
        this.allocationMap = new Object2ObjectOpenHashMap<>(256);
    }
}
