package com.ijwfps.bridge.render;

/**
 * Direct native pointer bridge on {@code ByteBufferBuilder}.
 */
public interface IjwfpsByteBufferBuilderAccess {
    long ijwfps$pointer();

    boolean ijwfps$isValid(int generation);
}
