package com.ijwfps.mixin.render;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Keeps the common-case capacity check inside {@link ByteBufferBuilder#reserve(int)} small enough to inline cleanly
 * into {@code BufferBuilder#beginVertex()}, moving bounds checks and {@link #ensureCapacity(long)} off the hot path.
 */
@Mixin(ByteBufferBuilder.class)
public abstract class ByteBufferBuilderFastReserveMixin {
    @Shadow
    private long pointer;

    @Shadow
    private long capacity;

    @Shadow
    private long writeOffset;

    @Shadow
    private void ensureCapacity(long needed) {}

    /**
     * @author IJWFPS
     * @reason Outlines overflow arithmetic and resize logic so the common path stays small and inlines into vertex writes.
     */
    @Overwrite
    public long reserve(int bytes) {
        long offset = this.writeOffset;
        long nextOffset = offset + (long) bytes;
        if (bytes < 0 || nextOffset < offset || nextOffset > this.capacity) {
            return this.ijwfps$reserveSlow(bytes);
        }
        this.writeOffset = nextOffset;
        return this.pointer + offset;
    }

    @Unique
    private long ijwfps$reserveSlow(int bytes) {
        long offset = this.writeOffset;
        long nextOffset = Math.addExact(offset, (long) bytes);
        this.ensureCapacity(nextOffset);
        this.writeOffset = nextOffset;
        return Math.addExact(this.pointer, offset);
    }
}
