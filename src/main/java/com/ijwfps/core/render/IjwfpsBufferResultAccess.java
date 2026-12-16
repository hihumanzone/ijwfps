package com.ijwfps.core.render;

/**
 * Direct off-heap pointer and byte-length bridge on {@code ByteBufferBuilder.Result}, avoiding
 * transient {@link java.nio.ByteBuffer} wrappers when copying into persistent GPU staging buffers.
 */
public interface IjwfpsBufferResultAccess {
    long ijwfps$address();

    int ijwfps$size();
}
