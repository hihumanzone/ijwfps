package com.ijwfps.core.network;

import io.netty.buffer.ByteBuf;
import java.nio.ByteBuffer;
import java.util.zip.Deflater;

/**
 * Direct-{@link ByteBuffer} zlib helper for {@code CompressionEncoder}. Avoids allocating a
 * heap {@code byte[]} copy for every packet and reduces JNI heap-pinning during {@link Deflater}
 * execution while producing byte-for-byte identical RFC-1950 output.
 */
public final class CompressionFastPath {
    private static final int SCRATCH_OUT_BYTES = 16384;
    private static final int MAX_CACHED_INPUT_BYTES = 262144;

    private CompressionFastPath() {}

    public static final class ScratchBuffers {
        private final ByteBuffer directOut = ByteBuffer.allocateDirect(SCRATCH_OUT_BYTES);
        private ByteBuffer directInput;

        ByteBuffer ensureInputScratch(int length) {
            ByteBuffer buf = this.directInput;
            if (buf == null || buf.capacity() < length) {
                int cap = Math.max(length, 8192);
                ByteBuffer next = ByteBuffer.allocateDirect(cap);
                if (cap <= MAX_CACHED_INPUT_BYTES) {
                    this.directInput = next;
                }
                next.limit(length);
                return next;
            }
            buf.clear();
            buf.limit(length);
            return buf;
        }

        ByteBuffer outputScratch() {
            this.directOut.clear();
            return this.directOut;
        }
    }

    /**
     * Compresses {@code uncompressedLength} readable bytes from {@code uncompressed} into {@code out}.
     * Caller must have already validated {@code uncompressedLength} and written the uncompressed-length VarInt.
     */
    public static void deflatePacket(
            Deflater deflater, ByteBuf uncompressed, int uncompressedLength, ByteBuf out, ScratchBuffers scratch) {
        try {
            ByteBuffer inputNio;
            if (uncompressed.nioBufferCount() == 1) {
                inputNio = uncompressed.nioBuffer(uncompressed.readerIndex(), uncompressedLength);
            } else {
                inputNio = scratch.ensureInputScratch(uncompressedLength);
                uncompressed.getBytes(uncompressed.readerIndex(), inputNio);
                inputNio.flip();
            }

            deflater.setInput(inputNio);
            deflater.finish();

            int maxBound = compressBound(uncompressedLength);
            if (out.nioBufferCount() == 1) {
                out.ensureWritable(maxBound);
                int writerIndex = out.writerIndex();
                ByteBuffer outNio = out.internalNioBuffer(writerIndex, out.writableBytes());
                int pos = outNio.position();
                int written = deflater.deflate(outNio);
                if (deflater.finished()) {
                    out.writerIndex(writerIndex + written);
                    uncompressed.skipBytes(uncompressedLength);
                    return;
                }
                if (written > 0) {
                    out.writerIndex(writerIndex + written);
                }
            }

            ByteBuffer outScratch = scratch.outputScratch();
            while (!deflater.finished()) {
                outScratch.clear();
                int written = deflater.deflate(outScratch);
                if (written > 0) {
                    outScratch.flip();
                    out.writeBytes(outScratch);
                } else if (deflater.needsInput()) {
                    break;
                }
            }
            uncompressed.skipBytes(uncompressedLength);
        } finally {
            deflater.reset();
        }
    }

    private static int compressBound(int uncompressedLength) {
        return uncompressedLength + (uncompressedLength >>> 12) + (uncompressedLength >>> 14) + (uncompressedLength >>> 25) + 16;
    }
}
