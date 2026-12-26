package com.ijwfps.mixin.d4_render.staged_direct_write;

import com.ijwfps.bridge.render.IjwfpsDirectByteBufferAccess;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.jtracy.MemoryPool;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Allows {@link ByteBufferBuilder} to write directly into an externally owned persistently mapped
 * Vulkan {@code HOST_VISIBLE | HOST_COHERENT | HOST_CACHED} staging buffer, automatically falling
 * back to its C-heap backing store on overflow without ever passing the Vulkan pointer to
 * {@code realloc} or {@code free} (RFC-040).
 */
@Mixin(ByteBufferBuilder.class)
public abstract class ByteBufferBuilderDirectWriteMixin implements IjwfpsDirectByteBufferAccess {
    @Shadow
    @Final
    private static MemoryPool MEMORY_POOL;

    @Shadow
    @Final
    private static MemoryUtil.MemoryAllocator ALLOCATOR;

    @Shadow
    private long pointer;

    @Shadow
    private long capacity;

    @Shadow
    private long writeOffset;

    @Shadow
    private long nextResultOffset;

    @Shadow
    private int resultCount;

    @Shadow
    private int generation;

    @Shadow
    protected abstract void ensureCapacity(long requiredCapacity);

    @Unique
    private boolean ijwfps$externalBacked;

    @Unique
    private long ijwfps$savedHeapPtr;

    @Unique
    private long ijwfps$savedHeapCap;

    @Unique
    private @Nullable Runnable ijwfps$onExternalOverflow;

    @Override
    public boolean ijwfps$attachExternal(long extPtr, long extCapacity, @Nullable Runnable onOverflow) {
        if (this.ijwfps$externalBacked
                || this.pointer == 0L
                || this.resultCount != 0
                || this.writeOffset != 0L
                || this.nextResultOffset != 0L
                || extPtr == 0L
                || extCapacity <= 0L) {
            return false;
        }
        this.ijwfps$savedHeapPtr = this.pointer;
        this.ijwfps$savedHeapCap = this.capacity;
        this.pointer = extPtr;
        this.capacity = extCapacity;
        this.ijwfps$externalBacked = true;
        this.ijwfps$onExternalOverflow = onOverflow;
        return true;
    }

    @Override
    public void ijwfps$detachExternal() {
        if (!this.ijwfps$externalBacked) {
            return;
        }
        this.pointer = this.ijwfps$savedHeapPtr;
        this.capacity = this.ijwfps$savedHeapCap;
        this.ijwfps$savedHeapPtr = 0L;
        this.ijwfps$savedHeapCap = 0L;
        this.ijwfps$externalBacked = false;
        this.ijwfps$onExternalOverflow = null;
        this.writeOffset = 0L;
        this.nextResultOffset = 0L;
        this.resultCount = 0;
        this.generation++;
    }

    @Override
    public boolean ijwfps$alignWriteOffset(int alignment) {
        if (alignment > 1) {
            long off = this.writeOffset;
            long rem = off % alignment;
            if (rem != 0L) {
                long aligned = off + (alignment - rem);
                this.ensureCapacity(aligned);
                this.writeOffset = aligned;
                this.nextResultOffset = aligned;
            }
        }
        return this.ijwfps$externalBacked;
    }

    @Override
    public long ijwfps$writeOffset() {
        return this.writeOffset;
    }

    @Override
    public boolean ijwfps$isExternalBacked() {
        return this.ijwfps$externalBacked;
    }

    @Inject(method = "resize", at = @At("HEAD"), cancellable = true)
    private void ijwfps$fallbackToHeapOnExternalOverflow(long newCapacity, CallbackInfo ci) {
        if (!this.ijwfps$externalBacked) {
            return;
        }
        long extPtr = this.pointer;
        long used = this.writeOffset;
        long heapPtr = this.ijwfps$savedHeapPtr;
        long heapCap = this.ijwfps$savedHeapCap;

        this.ijwfps$savedHeapPtr = 0L;
        this.ijwfps$savedHeapCap = 0L;
        this.ijwfps$externalBacked = false;
        Runnable overflowCb = this.ijwfps$onExternalOverflow;
        this.ijwfps$onExternalOverflow = null;

        if (newCapacity > heapCap) {
            MEMORY_POOL.free(heapPtr);
            long grown = ALLOCATOR.realloc(heapPtr, newCapacity);
            if (grown == 0L) {
                this.pointer = 0L;
                this.capacity = 0L;
                throw new OutOfMemoryError(
                        "Failed to resize fallback ByteBufferBuilder from " + heapCap + " to " + newCapacity);
            }
            MEMORY_POOL.malloc(grown, (int) Math.min(newCapacity, 2147483647L));
            heapPtr = grown;
            heapCap = newCapacity;
        }
        if (used > 0L) {
            MemoryUtil.memCopy(extPtr, heapPtr, used);
        }
        this.pointer = heapPtr;
        this.capacity = heapCap;
        if (overflowCb != null) {
            overflowCb.run();
        }
        ci.cancel();
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ijwfps$detachBeforeHeapFree(CallbackInfo ci) {
        if (this.ijwfps$externalBacked) {
            this.ijwfps$detachExternal();
        }
    }
}
