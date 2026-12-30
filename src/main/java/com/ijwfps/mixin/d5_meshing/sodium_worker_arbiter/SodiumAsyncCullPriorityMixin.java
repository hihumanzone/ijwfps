package com.ijwfps.mixin.d5_meshing.sodium_worker_arbiter;

import com.ijwfps.core.v5.ThreadBudgetPolicy;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Sets Sodium's Async Cull thread strictly ABOVE background workers ({@code 1}) and BELOW Render
 * ({@code 10}) on low-core CPUs, preventing priority inversion when Render blocks on
 * {@code consumeCullTaskResults(true)} (V5-RFC-001).
 */
@Mixin(value = RenderSectionManager.class, remap = false)
public abstract class SodiumAsyncCullPriorityMixin {
    @Inject(method = "makeAsyncCullThread", at = @At("RETURN"))
    private static void ijwfps$setAsyncCullPriority(Runnable r, CallbackInfoReturnable<Thread> cir) {
        int cpus = Runtime.getRuntime().availableProcessors();
        if (!ThreadBudgetPolicy.isLowCoreSystem(cpus)) {
            return;
        }
        Thread t = cir.getReturnValue();
        if (t != null) {
            t.setPriority(ThreadBudgetPolicy.asyncCullThreadPriority(cpus));
        }
    }
}
