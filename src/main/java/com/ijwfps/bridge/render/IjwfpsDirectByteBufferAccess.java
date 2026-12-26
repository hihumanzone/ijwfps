package com.ijwfps.bridge.render;

import org.jspecify.annotations.Nullable;

/**
 * External persistently-mapped staging buffer attachment hook on {@code ByteBufferBuilder}
 * enabling zero-copy direct vertex writes from {@code BufferBuilder} into host-cached Vulkan
 * staging buffers with automatic C-heap overflow fallback (RFC-040).
 */
public interface IjwfpsDirectByteBufferAccess {
    boolean ijwfps$attachExternal(long extPtr, long extCapacity, @Nullable Runnable onOverflow);

    void ijwfps$detachExternal();

    boolean ijwfps$alignWriteOffset(int alignment);

    long ijwfps$writeOffset();

    boolean ijwfps$isExternalBacked();
}
