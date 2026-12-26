package com.ijwfps.mixin.d6_entities.particle_light_cache;

import com.ijwfps.bridge.render.ClientLevelLightEpoch;
import java.util.Deque;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Maintains a fast monotonic epoch counter on {@link ClientLevel} whenever client block states or
 * queued light updates run, enabling {@code Particle.getLightCoords} to cache packed light cleanly.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelLightEpochMixin implements ClientLevelLightEpoch {
    @Shadow
    @Final
    private Deque<Runnable> lightUpdateQueue;

    @Unique
    private long ijwfps$lightEpoch = 1L;

    @Override
    public long ijwfps$lightEpoch() {
        return this.ijwfps$lightEpoch;
    }

    @Override
    public void ijwfps$bumpLightEpoch() {
        this.ijwfps$lightEpoch++;
    }

    @Inject(method = "pollLightUpdates", at = @At("HEAD"))
    private void ijwfps$onPollLightUpdates(CallbackInfo ci) {
        if (!this.lightUpdateQueue.isEmpty()) {
            this.ijwfps$lightEpoch++;
        }
    }

    @Inject(method = "setBlock", at = @At("RETURN"))
    private void ijwfps$onSetBlock(
            BlockPos pos,
            BlockState blockState,
            int updateFlags,
            int updateLimit,
            CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) {
            this.ijwfps$lightEpoch++;
        }
    }

    @Inject(
            method = {"setServerVerifiedBlockState", "sendBlockUpdated", "setBlocksDirty"},
            at = @At("HEAD"))
    private void ijwfps$onBlockUpdate(CallbackInfo ci) {
        this.ijwfps$lightEpoch++;
    }

    @Inject(method = "unload", at = @At("HEAD"))
    private void ijwfps$onUnload(LevelChunk levelChunk, CallbackInfo ci) {
        this.ijwfps$lightEpoch++;
    }
}
