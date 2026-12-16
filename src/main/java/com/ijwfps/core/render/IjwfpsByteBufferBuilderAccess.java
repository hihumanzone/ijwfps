package com.ijwfps.core.render;

/**
 * Direct native pointer bridge on {@code ByteBufferBuilder}.
 */
public interface IjwfpsByteBufferBuilderAccess {
    long ijwfps$pointer();

    boolean ijwfps$isValid(int generation);
}
