package com.ijwfps.mixin.d6_entities.entityculling_arbiter;

import com.ijwfps.core.v5.ThreadBudgetPolicy;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Paces EntityCulling's synchronous Render-thread {@code extractEntityData} (289-chunk scan) on
 * low-core CPUs when the player stays within the same chunk, while running immediately on any
 * chunk boundary crossing (V5-RFC-002).
 */
@Pseudo
@Mixin(targets = "dev.tr7zw.entityculling.EntityCullingModBase", remap = false)
public abstract class EntityCullingExtractPacingMixin {
    @Unique
    private int ijwfps$lastChunkX = Integer.MIN_VALUE;

    @Unique
    private int ijwfps$lastChunkZ = Integer.MIN_VALUE;

    @Unique
    private int ijwfps$extractCallCount;

    @Inject(method = "extractEntityData", at = @At("HEAD"), cancellable = true)
    private void ijwfps$paceStationaryExtract(Minecraft client, CallbackInfo ci) {
        int cpus = Runtime.getRuntime().availableProcessors();
        if (!ThreadBudgetPolicy.isLowCoreSystem(cpus) || client == null || client.player == null) {
            return;
        }
        int cx = client.player.chunkPosition().x();
        int cz = client.player.chunkPosition().z();
        boolean sameChunk = (cx == this.ijwfps$lastChunkX && cz == this.ijwfps$lastChunkZ);
        this.ijwfps$lastChunkX = cx;
        this.ijwfps$lastChunkZ = cz;
        if (ThreadBudgetPolicy.shouldSkipStationaryEntityExtract(cpus, sameChunk, this.ijwfps$extractCallCount++)) {
            ci.cancel();
        }
    }
}
