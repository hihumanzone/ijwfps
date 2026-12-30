package com.ijwfps.mixin.d8_network.chunk_loopback;

import com.ijwfps.bridge.v5.IjwfpsLoopbackChunkPacketAccess;
import com.ijwfps.engine.net.SingleplayerChunkLoopback;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Attaches immutable server-thread {@link SingleplayerChunkLoopback.SectionSnapshot}s to
 * {@link ClientboundLevelChunkPacketData} with lazy wire materialization if any third-party mod or
 * non-local encoder ever invokes {@code getReadBuffer()} or {@code STREAM_CODEC} ({@code V5-RFC-012}).
 */
@Mixin(ClientboundLevelChunkPacketData.class)
public abstract class ClientboundChunkDataLoopbackMixin implements IjwfpsLoopbackChunkPacketAccess {
    @Unique
    private SingleplayerChunkLoopback.SectionSnapshot @Nullable [] ijwfps$loopbackSections;

    @Unique
    private byte @Nullable [] ijwfps$lazyWireBytes;

    @Override
    public SingleplayerChunkLoopback.SectionSnapshot @Nullable [] ijwfps$getLoopbackSections() {
        return this.ijwfps$loopbackSections;
    }

    @Override
    public void ijwfps$setLoopbackSections(SingleplayerChunkLoopback.SectionSnapshot @Nullable [] sections) {
        this.ijwfps$loopbackSections = sections;
        this.ijwfps$lazyWireBytes = null;
    }

    @Unique
    private byte[] ijwfps$getOrMaterializeWireBytes() {
        byte[] bytes = this.ijwfps$lazyWireBytes;
        if (bytes == null) {
            SingleplayerChunkLoopback.SectionSnapshot[] snaps = this.ijwfps$loopbackSections;
            bytes = snaps != null
                    ? SingleplayerChunkLoopback.serializeSnapshotsToWire(snaps)
                    : SingleplayerChunkLoopback.EMPTY_WIRE_BYTES;
            this.ijwfps$lazyWireBytes = bytes;
        }
        return bytes;
    }

    @Inject(method = "getReadBuffer", at = @At("HEAD"), cancellable = true)
    private void ijwfps$lazyMaterializeReadBuffer(CallbackInfoReturnable<FriendlyByteBuf> cir) {
        if (this.ijwfps$loopbackSections != null) {
            cir.setReturnValue(new FriendlyByteBuf(Unpooled.wrappedBuffer(this.ijwfps$getOrMaterializeWireBytes())));
        }
    }

    @Inject(method = "lambda$static$2", at = @At("HEAD"), cancellable = true)
    private static void ijwfps$lazyMaterializeStreamCodecBuffer(
            ClientboundLevelChunkPacketData data, CallbackInfoReturnable<byte[]> cir) {
        if ((Object) data instanceof ClientboundChunkDataLoopbackMixin mixin && mixin.ijwfps$loopbackSections != null) {
            cir.setReturnValue(mixin.ijwfps$getOrMaterializeWireBytes());
        }
    }
}
