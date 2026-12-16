package com.ijwfps.mixin.network;

import com.ijwfps.core.network.CompressionFastPath;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.zip.Deflater;
import net.minecraft.network.CompressionEncoder;
import net.minecraft.network.VarInt;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Eliminates per-packet heap {@code byte[]} input allocations and JNI heap pinning during
 * {@link CompressionEncoder#encode} by feeding Netty {@link java.nio.ByteBuffer} views directly
 * into {@link Deflater}, matching Minecraft's {@code CompressionDecoder}.
 */
@Mixin(CompressionEncoder.class)
public abstract class CompressionEncoderFastMixin {
    @Shadow
    @Final
    private Deflater deflater;

    @Shadow
    private int threshold;

    @Unique
    private final CompressionFastPath.ScratchBuffers ijwfps$scratch = new CompressionFastPath.ScratchBuffers();

    /**
     * @author IJWFPS
     * @reason Direct ByteBuffer zlib deflate avoiding heap input/output byte[] copy churn.
     */
    @Overwrite
    protected void encode(ChannelHandlerContext ctx, ByteBuf uncompressed, ByteBuf out) {
        int uncompressedLength = uncompressed.readableBytes();
        if (uncompressedLength > 8388608) {
            throw new IllegalArgumentException(
                    "Packet too big (is " + uncompressedLength + ", should be less than 8388608)");
        }
        if (uncompressedLength < this.threshold) {
            VarInt.write(out, 0);
            out.writeBytes(uncompressed);
            return;
        }
        VarInt.write(out, uncompressedLength);
        CompressionFastPath.deflatePacket(this.deflater, uncompressed, uncompressedLength, out, this.ijwfps$scratch);
    }
}
