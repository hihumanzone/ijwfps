package com.ijwfps.mixin.d8_network.chunk_loopback;

import com.ijwfps.engine.net.SingleplayerChunkLoopback;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.BitSet;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Intercepts {@code new ClientboundLevelChunkWithLightPacket(...)} inside
 * {@link PlayerChunkSender#sendChunk} for singleplayer in-memory connections ({@code V5-RFC-012}),
 * leaving {@code sendChunk}, Fabric attachment sync hooks, and Netty FIFO ordering 100% intact.
 */
@Mixin(PlayerChunkSender.class)
public abstract class PlayerChunkSenderLoopbackMixin {
    @WrapOperation(
            method = "sendChunk",
            at =
                    @At(
                            value = "NEW",
                            target =
                                    "(Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/world/level/lighting/LevelLightEngine;Ljava/util/BitSet;Ljava/util/BitSet;)Lnet/minecraft/network/protocol/game/ClientboundLevelChunkWithLightPacket;"))
    private static ClientboundLevelChunkWithLightPacket ijwfps$createLoopbackChunkPacket(
            LevelChunk chunk,
            LevelLightEngine lightEngine,
            @Nullable BitSet skyLight,
            @Nullable BitSet blockLight,
            Operation<ClientboundLevelChunkWithLightPacket> original,
            ServerGamePacketListenerImpl listener,
            ServerLevel level,
            LevelChunk chunkArg) {
        ClientboundLevelChunkWithLightPacket loopback = SingleplayerChunkLoopback.tryCreateLoopbackPacket(
                listener.connection, chunk, lightEngine, skyLight, blockLight);
        return loopback != null ? loopback : original.call(chunk, lightEngine, skyLight, blockLight);
    }
}
