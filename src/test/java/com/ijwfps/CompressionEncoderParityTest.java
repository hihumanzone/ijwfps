package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.ijwfps.core.network.CompressionFastPath;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.CompositeByteBuf;
import io.netty.buffer.Unpooled;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import org.junit.jupiter.api.Test;

final class CompressionEncoderParityTest {
    @Test
    void deflateMatchesStandardZlibAcrossHeapDirectAndCompositeBuffers() throws Exception {
        Random rng = new Random(0x264_CAFEL);
        byte[][] payloads = new byte[5][];
        payloads[0] = new byte[1];
        payloads[1] = "chunk-section-repeated-data-".repeat(600).getBytes(StandardCharsets.UTF_8);
        payloads[2] = new byte[4096];
        rng.nextBytes(payloads[2]);
        payloads[3] = new byte[98304];
        for (int i = 0; i < payloads[3].length; i++) {
            payloads[3][i] = (byte) ((i & 31) < 20 ? 0x2A : rng.nextInt(256));
        }
        payloads[4] = new byte[256];
        for (int i = 0; i < 256; i++) {
            payloads[4][i] = (byte) i;
        }

        CompressionFastPath.ScratchBuffers scratch = new CompressionFastPath.ScratchBuffers();
        Deflater fastDeflater = new Deflater();
        Deflater refDeflater = new Deflater();
        Inflater inflater = new Inflater();

        for (byte[] data : payloads) {
            byte[] refCompressed = deflateWithReference(refDeflater, data);

            for (int kind = 0; kind < 3; kind++) {
                ByteBuf in = switch (kind) {
                    case 0 -> Unpooled.wrappedBuffer(data);
                    case 1 -> Unpooled.directBuffer(data.length).writeBytes(data);
                    default -> {
                        int split = Math.max(1, data.length / 3);
                        CompositeByteBuf comp = Unpooled.compositeBuffer(3);
                        comp.addComponent(true, Unpooled.wrappedBuffer(data, 0, split));
                        comp.addComponent(true, Unpooled.directBuffer(data.length - split).writeBytes(data, split, data.length - split));
                        yield comp;
                    }
                };
                ByteBuf outDirect = Unpooled.directBuffer(Math.max(64, data.length + 64));
                ByteBuf outHeap = Unpooled.buffer(Math.max(64, data.length + 64));
                try {
                    CompressionFastPath.deflatePacket(fastDeflater, in.retainedDuplicate(), data.length, outDirect, scratch);
                    CompressionFastPath.deflatePacket(fastDeflater, in, data.length, outHeap, scratch);
                    assertEquals(0, in.readableBytes());

                    byte[] actualDirect = new byte[outDirect.readableBytes()];
                    outDirect.readBytes(actualDirect);
                    byte[] actualHeap = new byte[outHeap.readableBytes()];
                    outHeap.readBytes(actualHeap);

                    assertArrayEquals(refCompressed, actualDirect);
                    assertArrayEquals(refCompressed, actualHeap);

                    byte[] roundTrip = inflate(inflater, actualDirect, data.length);
                    assertArrayEquals(data, roundTrip);
                } finally {
                    in.release();
                    outDirect.release();
                    outHeap.release();
                }
            }
        }
        fastDeflater.end();
        refDeflater.end();
        inflater.end();
    }

    private static byte[] deflateWithReference(Deflater deflater, byte[] data) {
        byte[] tmp = new byte[8192];
        java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
        deflater.setInput(data, 0, data.length);
        deflater.finish();
        while (!deflater.finished()) {
            int n = deflater.deflate(tmp);
            baos.write(tmp, 0, n);
        }
        deflater.reset();
        return baos.toByteArray();
    }

    private static byte[] inflate(Inflater inflater, byte[] compressed, int expectedLen) throws Exception {
        byte[] out = new byte[expectedLen];
        inflater.setInput(compressed);
        int read = inflater.inflate(out);
        assertEquals(expectedLen, read);
        assertEquals(true, inflater.finished());
        inflater.reset();
        return out;
    }
}
