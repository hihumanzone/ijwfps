package com.ijwfps.mixin.d4_render.byte_buffer_access;

import com.ijwfps.bridge.render.IjwfpsBufferResultAccess;
import com.ijwfps.bridge.render.IjwfpsByteBufferBuilderAccess;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Exposes validated native pointer and size directly from {@link ByteBufferBuilder.Result}
 * without allocating transient {@link java.nio.ByteBuffer} wrappers during staged uploads.
 */
@Mixin(ByteBufferBuilder.Result.class)
public abstract class ByteBufferBuilderResultMixin implements IjwfpsBufferResultAccess {
    @Shadow
    @Final
    ByteBufferBuilder this$0;

    @Shadow
    @Final
    private long offset;

    @Shadow
    @Final
    private int size;

    @Shadow
    @Final
    private int generation;

    @Override
    public long ijwfps$address() {
        IjwfpsByteBufferBuilderAccess acc = (IjwfpsByteBufferBuilderAccess) this.this$0;
        if (!acc.ijwfps$isValid(this.generation)) {
            throw new IllegalStateException("Buffer is no longer valid");
        }
        return acc.ijwfps$pointer() + this.offset;
    }

    @Override
    public int ijwfps$size() {
        return this.size;
    }

    @Override
    public long ijwfps$offset() {
        return this.offset;
    }
}
