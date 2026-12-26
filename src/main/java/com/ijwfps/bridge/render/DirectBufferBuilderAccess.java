package com.ijwfps.bridge.render;

import com.mojang.blaze3d.vertex.VertexFormat;

/**
 * Direct buffer reservation bridge for raw {@code BufferBuilder} instances allowing Sodium entity
 * and particle writers to emit directly into {@code ByteBufferBuilder} without intermediate staging
 * native copies or {@code MemoryStack.stackPush()} lookups.
 */
public interface DirectBufferBuilderAccess {
    long ijwfps$reserveRawDirect(int vertexCount, VertexFormat expectedFormat);
}
