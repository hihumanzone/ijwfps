package com.ijwfps.mixin.vulkan;

import com.mojang.renderpearl.backend.vulkan.VulkanGpuSurface;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Expands {@code VulkanGpuSurface.acquireSemaphores} from 2 to 3 binary semaphores so
 * {@code vkAcquireNextImageKHR} never reuses an acquire semaphore still referenced by a 3-deep
 * in-flight GPU submission queue ({@code V3-A1}).
 */
@Mixin(VulkanGpuSurface.class)
public abstract class VulkanGpuSurfaceAcquireMixin {
    @Shadow
    @Final
    @Mutable
    private long[] acquireSemaphores;

    @Inject(
            method = "<init>",
            at = @At(
                    value = "FIELD",
                    target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanGpuSurface;acquireSemaphores:[J",
                    opcode = Opcodes.PUTFIELD,
                    shift = At.Shift.AFTER))
    private void ijwfps$expandAcquireSemaphores(CallbackInfo ci) {
        this.acquireSemaphores = new long[3];
    }
}
