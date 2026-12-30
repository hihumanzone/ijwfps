package com.ijwfps.mixin.d2_loop.core_priority_arbiter;

import com.ijwfps.core.v5.ThreadBudgetPolicy;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Establishes strict priority separation for the server thread on constrained CPUs
 * ({@code Render (10) > Server (6) > AsyncCull (3) > Workers (1)}) instead of dropping to
 * {@code NORM_PRIORITY} (5) when {@code availableProcessors() <= 4} (V5-RFC-001).
 */
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerPriorityMixin {
    @Redirect(method = "spin", at = @At(value = "INVOKE", target = "Ljava/lang/Thread;start()V"))
    private static void ijwfps$setServerPriorityBeforeStart(Thread thread) {
        int cpus = Runtime.getRuntime().availableProcessors();
        if (ThreadBudgetPolicy.isLowCoreSystem(cpus)) {
            thread.setPriority(ThreadBudgetPolicy.serverThreadPriority(cpus));
        }
        thread.start();
    }
}
