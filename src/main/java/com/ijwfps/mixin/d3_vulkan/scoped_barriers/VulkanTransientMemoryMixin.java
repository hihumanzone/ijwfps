package com.ijwfps.mixin.d3_vulkan.scoped_barriers;

import com.ijwfps.bridge.vulkan.VulkanEncoderAccess;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanTransientMemory;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Narrows {@code VulkanTransientMemory.endSubmit()}'s blanket {@code ALL_COMMANDS} barrier to the
 * scoped buffer-transfer barrier via {@link VulkanEncoderAccess}, falling back safely to vanilla if
 * the encoder bridge is absent.
 */
@Mixin(VulkanTransientMemory.class)
public abstract class VulkanTransientMemoryMixin {
    @Shadow
    @Final
    private VulkanCommandEncoder encoder;

    @Redirect(
            method = "endSubmit",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lcom/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder;memoryBarrier(Lorg/lwjgl/vulkan/VkCommandBuffer;Lorg/lwjgl/system/MemoryStack;)V"))
    private void ijwfps$scopedTransientBarrier(VkCommandBuffer cmd, MemoryStack stack) {
        if (this.encoder instanceof VulkanEncoderAccess access) {
            access.ijwfps$emitTransientBufferBarrier(cmd);
            return;
        }
        VulkanCommandEncoder.memoryBarrier(cmd, stack);
    }
}
