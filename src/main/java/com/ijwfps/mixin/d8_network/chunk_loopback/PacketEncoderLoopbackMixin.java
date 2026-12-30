package com.ijwfps.mixin.d8_network.chunk_loopback;

import com.ijwfps.engine.net.SingleplayerChunkLoopback;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import io.netty.handler.codec.MessageToByteEncoder;
import net.minecraft.network.PacketEncoder;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Bypasses {@code PacketEncoder} (and peer {@code PacketDecoder}) byte serialization for loopback
 * chunk packets traveling through a clean Netty {@code LocalChannel} ({@code V5-RFC-012}), keeping
 * strict FIFO ordering with all other serialized packets.
 */
@Mixin(PacketEncoder.class)
public abstract class PacketEncoderLoopbackMixin<T extends PacketListener> extends MessageToByteEncoder<Packet<T>> {
    @Override
    public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
        if (SingleplayerChunkLoopback.shouldBypassEncoder(ctx, msg)) {
            ctx.write(msg, promise);
            return;
        }
        super.write(ctx, msg, promise);
    }
}
