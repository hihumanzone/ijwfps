package com.ijwfps.mixin.d2_loop.core_priority_arbiter;

import com.ijwfps.bridge.v5.WindowsThreadQoS;
import com.ijwfps.core.v5.ThreadBudgetPolicy;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Removes vanilla's {@code availableProcessors() > 4} guard on the Render thread and opts the
 * focused Render thread out of Windows EcoQoS/power throttling (V5-RFC-001).
 */
@Mixin(Minecraft.class)
public abstract class MinecraftPriorityMixin {
    @Inject(method = "run", at = @At("HEAD"))
    private void ijwfps$elevateRenderThreadPriority(CallbackInfo ci) {
        int cpus = Runtime.getRuntime().availableProcessors();
        if (!ThreadBudgetPolicy.shouldArbitrateSystem(cpus)) {
            return;
        }
        Thread.currentThread().setPriority(ThreadBudgetPolicy.renderThreadPriority(cpus));
        WindowsThreadQoS.optOutPowerThrottlingForCurrentThread();
    }
}
