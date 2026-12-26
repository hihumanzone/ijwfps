package com.ijwfps.bridge.render;

/**
 * Direct off-heap pointer, buffer offset, and byte-length bridge on {@code ByteBufferBuilder.Result},
 * avoiding transient {@link java.nio.ByteBuffer} wrappers during staged uploads.
 */
public interface IjwfpsBufferResultAccess {
    long ijwfps$address();

    int ijwfps$size();

    default long ijwfps$offset() {
        return 0L;
    }
}
