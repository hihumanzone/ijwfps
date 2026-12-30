package com.ijwfps.mixin.d8_network.chunk_loopback;

import com.ijwfps.bridge.v5.IjwfpsLoopbackChunkPacketAccess;
import com.ijwfps.engine.net.SingleplayerChunkLoopback;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Applies singleplayer loopback {@link SingleplayerChunkLoopback.SectionSnapshot}s in-place onto
 * existing client {@link LevelChunkSection}s inside {@link LevelChunk#replaceWithPacketData},
 * preserving heightmaps, light sources, block entities, Lithium {@code SectionData}, and all
 * chunk-load events ({@code V5-RFC-012}).
 */
@Mixin(LevelChunk.class)
public abstract class LevelChunkLoopbackMixin {
    @WrapOperation(
            method = "replaceWithPacketData",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/network/protocol/game/ClientboundLevelChunkPacketData;getReadBuffer()Lnet/minecraft/network/FriendlyByteBuf;"))
    private @Nullable FriendlyByteBuf ijwfps$skipReadBufferOnLoopback(
            ClientboundLevelChunkPacketData data, Operation<FriendlyByteBuf> original) {
        if (data instanceof IjwfpsLoopbackChunkPacketAccess acc) {
            SingleplayerChunkLoopback.SectionSnapshot[] snaps = acc.ijwfps$getLoopbackSections();
            if (snaps != null && snaps.length == ((LevelChunk) (Object) this).getSections().length) {
                return null;
            }
        }
        return original.call(data);
    }

    @WrapOperation(
            method = "replaceWithPacketData",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/world/level/chunk/LevelChunkSection;read(Lnet/minecraft/network/FriendlyByteBuf;)V"))
    private void ijwfps$applyLoopbackSectionInPlace(
            LevelChunkSection section,
            @Nullable FriendlyByteBuf buf,
            Operation<Void> original,
            int chunkX,
            int chunkZ,
            ClientboundLevelChunkPacketData data,
            @Local(index = 8) int sectionIdx) {
        if (buf == null && data instanceof IjwfpsLoopbackChunkPacketAccess acc) {
            SingleplayerChunkLoopback.SectionSnapshot[] snaps = acc.ijwfps$getLoopbackSections();
            if (snaps != null && sectionIdx >= 0 && sectionIdx < snaps.length) {
                SingleplayerChunkLoopback.applySectionInPlace(section, snaps[sectionIdx]);
                return;
            }
        }
        original.call(section, buf);
    }
}
