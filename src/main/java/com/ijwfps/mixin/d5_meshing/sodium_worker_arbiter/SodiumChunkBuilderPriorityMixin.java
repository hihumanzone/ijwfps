package com.ijwfps.mixin.d5_meshing.sodium_worker_arbiter;

import com.ijwfps.core.v5.ThreadBudgetPolicy;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.executor.ChunkBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Drops Sodium {@link ChunkBuilder} worker priority to {@link Thread#MIN_PRIORITY} on constrained
 * CPUs so chunk meshing cannot starve the Render thread (V5-RFC-001).
 */
@Mixin(value = ChunkBuilder.class, remap = false)
public abstract class SodiumChunkBuilderPriorityMixin {
    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Ljava/lang/Thread;setPriority(I)V"), index = 0)
    private int ijwfps$lowerMesherPriority(int vanillaPriority) {
        int cpus = Runtime.getRuntime().availableProcessors();
        if (!ThreadBudgetPolicy.shouldArbitrateSystem(cpus)) {
            return vanillaPriority;
        }
        return Math.min(vanillaPriority, ThreadBudgetPolicy.backgroundWorkerPriority(cpus));
    }
}
