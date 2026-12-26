package com.ijwfps.mixin.d10_world.lighting_propagation_fast_path;

import com.ijwfps.bridge.server.IjwfpsLightEngineState;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import net.minecraft.world.level.lighting.LightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Tracks whether {@link LightEngine#runLightUpdates()} is currently executing so
 * {@link SkyLightEngineFastMixin} can safely reuse {@link LightEngine#getChunk(int, int)}'s
 * 2-slot cache (which is guaranteed to be cleared at the end of {@code runLightUpdates()})
 * without ever caching stale chunks outside a light-update wave (RFC-028).
 */
@Mixin(LightEngine.class)
public abstract class LightEngineStateMixin<M extends DataLayerStorageMap<M>, S extends LayerLightSectionStorage<M>>
        implements IjwfpsLightEngineState {
    @Unique
    private boolean ijwfps$inLightUpdate;

    @Override
    public boolean ijwfps$isInLightUpdate() {
        return this.ijwfps$inLightUpdate;
    }

    @Inject(method = "runLightUpdates", at = @At("HEAD"))
    private void ijwfps$enterLightUpdate(CallbackInfoReturnable<Integer> cir) {
        this.ijwfps$inLightUpdate = true;
    }

    @Inject(method = "runLightUpdates", at = @At("RETURN"))
    private void ijwfps$exitLightUpdate(CallbackInfoReturnable<Integer> cir) {
        this.ijwfps$inLightUpdate = false;
    }
}
