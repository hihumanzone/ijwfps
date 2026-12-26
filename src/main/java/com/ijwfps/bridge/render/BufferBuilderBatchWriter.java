package com.ijwfps.bridge.render;

import java.nio.ByteOrder;

/**
 * Direct batch-reservation bridge for vanilla {@code BufferBuilder} instances and packed normal helpers.
 */
public interface BufferBuilderBatchWriter {
    boolean IS_LITTLE_ENDIAN = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;

    long ijwfps$reserveEntityBatch(int vertexCount);

    static byte packNormalComponent(float value) {
        return (byte) ((int) (Math.clamp(value, -1.0F, 1.0F) * 127.0F) & 0xFF);
    }
}
