package com.ijwfps.mixin.d4_render.direct_buffer_access;

import com.ijwfps.bridge.render.DirectBufferBuilderAccess;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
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
    @Final
    private PrimitiveTopology primitiveTopology;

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
                || this.elementsToFill != 0
                || this.primitiveTopology == PrimitiveTopology.LINES
                || this.format != expectedFormat
                || vertexCount <= 0
                || this.vertices > 16777215 - vertexCount) {
            return 0L;
        }
        int stride = expectedFormat.getVertexSize();
        long bytesLong = (long) vertexCount * (long) stride;
        if (bytesLong > Integer.MAX_VALUE) {
            return 0L;
        }
        int bytes = (int) bytesLong;
        long dst = this.buffer.reserve(bytes);
        this.vertices += vertexCount;
        this.vertexPointer = dst + bytes - stride;
        this.elementsToFill = 0;
        return dst;
    }
}
