package com.ijwfps.mixin.d4_render.byte_buffer_access;

import com.ijwfps.bridge.render.IjwfpsByteBufferBuilderAccess;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Exposes the native pointer and generation validity of {@link ByteBufferBuilder} so
 * {@code StagedVertexBuffer} can copy directly from native memory without intermediate
 * {@code ByteBuffer} view allocations.
 */
@Mixin(ByteBufferBuilder.class)
public abstract class ByteBufferBuilderFastReserveMixin implements IjwfpsByteBufferBuilderAccess {
    @Shadow
    private long pointer;

    @Shadow
    private int generation;

    @Override
    public long ijwfps$pointer() {
        return this.pointer;
    }

    @Override
    public boolean ijwfps$isValid(int generation) {
        return generation == this.generation && this.pointer != 0L;
    }
}
