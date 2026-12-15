package com.ijwfps.mixin.render;

import com.ijwfps.core.render.DirectBufferBuilderAccess;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Exposes direct raw batch reservation on plain {@code BufferBuilder} instances when the target
 * vertex format matches identically, letting Sodium entity/particle emitters bypass staging
 * {@code MemoryStack} allocations and intermediate {@code copyMemory} passes.
 */
@Mixin(BufferBuilder.class)
public abstract class BufferBuilderDirectAccessMixin implements DirectBufferBuilderAccess {
    @Shadow
    @Final
    private ByteBufferBuilder buffer;

    @Shadow
    @Final
    private VertexFormat format;

    @Shadow
    private long vertexPointer;

    @Shadow
    private int vertices;

    @Shadow
    private int elementsToFill;

    @Shadow
    private boolean building;

    @Override
    public long ijwfps$reserveRawDirect(int vertexCount, VertexFormat expectedFormat) {
        if (((Object) this).getClass() != BufferBuilder.class
                || !this.building
                || this.format != expectedFormat
                || vertexCount <= 0) {
            return 0L;
        }
        int stride = expectedFormat.getVertexSize();
        int bytes = vertexCount * stride;
        long dst = this.buffer.reserve(bytes);
        this.vertices += vertexCount;
        this.vertexPointer = dst + bytes - stride;
        this.elementsToFill = 0;
        return dst;
    }
}
