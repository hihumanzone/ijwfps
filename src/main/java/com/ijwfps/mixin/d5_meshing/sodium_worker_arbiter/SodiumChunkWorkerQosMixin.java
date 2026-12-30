package com.ijwfps.mixin.d5_meshing.sodium_worker_arbiter;

import com.ijwfps.bridge.v5.WindowsThreadQoS;
import com.ijwfps.core.v5.ThreadBudgetPolicy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Opts Sodium {@code ChunkBuilder$WorkerRunnable} threads into Windows EcoQoS on constrained CPUs,
 * steering chunk meshing to E-cores and preserving shared CPU+iGPU package power for the Render
 * thread (V5-RFC-001).
 */
@Pseudo
@Mixin(
        targets = "net.caffeinemc.mods.sodium.client.render.chunk.compile.executor.ChunkBuilder$WorkerRunnable",
        remap = false)
public abstract class SodiumChunkWorkerQosMixin {
    @Inject(method = "run", at = @At("HEAD"))
    private void ijwfps$enableMesherEcoQoS(CallbackInfo ci) {
        if (ThreadBudgetPolicy.shouldEnableWorkerEcoQoS(Runtime.getRuntime().availableProcessors())) {
            WindowsThreadQoS.enableEcoQoSForCurrentThread();
        }
    }
}
