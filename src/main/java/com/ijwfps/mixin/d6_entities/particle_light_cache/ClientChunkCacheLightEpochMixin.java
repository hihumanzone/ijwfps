package com.ijwfps.mixin.d6_entities.particle_light_cache;

import com.ijwfps.bridge.render.ClientLevelLightEpoch;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Invalidates {@link ClientLevelLightEpoch} whenever chunk lighting or full chunk packet data arrives on client.
 */
@Mixin(ClientChunkCache.class)
public abstract class ClientChunkCacheLightEpochMixin {
    @Shadow
    @Final
    private ClientLevel level;

    @Inject(method = "onLightUpdate", at = @At("HEAD"))
    private void ijwfps$onLightUpdate(LightLayer layer, SectionPos pos, CallbackInfo ci) {
        if (this.level instanceof ClientLevelLightEpoch epoch) {
            epoch.ijwfps$bumpLightEpoch();
        }
    }

    @Inject(method = "replaceWithPacketData", at = @At("RETURN"))
    private void ijwfps$onChunkReplace(
            int chunkX, int chunkZ, ClientboundLevelChunkPacketData data, CallbackInfoReturnable<LevelChunk> cir) {
        if (this.level instanceof ClientLevelLightEpoch epoch) {
            epoch.ijwfps$bumpLightEpoch();
        }
    }

    @Inject(
            method = {"drop", "replaceBiomes"},
            at = @At("HEAD"))
    private void ijwfps$onChunkDrop(CallbackInfo ci) {
        if (this.level instanceof ClientLevelLightEpoch epoch) {
            epoch.ijwfps$bumpLightEpoch();
        }
    }
}
