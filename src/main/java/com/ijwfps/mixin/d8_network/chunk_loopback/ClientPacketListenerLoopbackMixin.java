package com.ijwfps.mixin.d8_network.chunk_loopback;

import com.ijwfps.engine.net.SingleplayerChunkLoopback;
import java.util.BitSet;
import java.util.Iterator;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feeds singleplayer loopback {@code DataLayer} snapshots directly into {@link LevelLightEngine}
 * inside {@link ClientPacketListener#readSectionList} (zero {@code byte[2048].clone()}, zero
 * homogeneous sky=15 expansion) while leaving {@code applyLightData} and Sodium's light-ready
 * hook 100% intact ({@code V5-RFC-012}).
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerLoopbackMixin {
    @Shadow
    private ClientLevel level;

    @Inject(method = "readSectionList", at = @At("HEAD"), cancellable = true)
    private void ijwfps$applyLoopbackLightSectionsDirect(
            int chunkX,
            int chunkZ,
            LevelLightEngine lightEngine,
            LightLayer layer,
            BitSet yMask,
            BitSet emptyMask,
            Iterator<byte[]> updates,
            boolean updateNeighbors,
            CallbackInfo ci) {
        if (updates instanceof SingleplayerChunkLoopback.LazyLayerIterator lazyIter) {
            SingleplayerChunkLoopback.applyDirectLightSections(
                    this.level, chunkX, chunkZ, lightEngine, layer, yMask, emptyMask, lazyIter, updateNeighbors);
            ci.cancel();
        }
    }
}
