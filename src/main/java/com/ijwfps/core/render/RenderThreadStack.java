package com.ijwfps.core.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.core.BlockPos;
import org.joml.Quaternionf;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * Caches single-thread Render-thread resources ({@link MemoryStack}, aligned native scratch buffer,
 * reusable {@link BlockPos.MutableBlockPos}, and {@link Quaternionf}) using an inexpensive thread
 * identity check instead of repeated {@code ThreadLocal.get()} lookups or per-frame heap allocations.
 */
public final class RenderThreadStack {
    private static final int SCRATCH_BYTES = 1024;

    private static volatile Thread renderThread;
    private static MemoryStack cachedStack;
    private static final long RENDER_SCRATCH_PTR = MemoryUtil.nmemAlignedAlloc(64, SCRATCH_BYTES);
    private static final BlockPos.MutableBlockPos RENDER_BLOCK_POS = new BlockPos.MutableBlockPos();
    private static final Quaternionf RENDER_QUAT = new Quaternionf();

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> MemoryUtil.nmemAlignedFree(RENDER_SCRATCH_PTR)));
    }

    private RenderThreadStack() {}

    public static boolean isRenderThreadFast() {
        Thread cur = Thread.currentThread();
        Thread rt = renderThread;
        if (cur == rt) {
            return true;
        }
        if (rt == null && RenderSystem.isOnRenderThread()) {
            renderThread = cur;
            cachedStack = MemoryStack.stackGet();
            return true;
        }
        return false;
    }

    /**
     * Returns the Render thread's {@link MemoryStack} without {@code ThreadLocal.getEntry()} lookup
     * when called on the Render thread; callers MUST restore pointer with {@link MemoryStack#setPointer(int)}
     * inside a {@code try/finally} block.
     */
    public static MemoryStack acquireStack() {
        if (isRenderThreadFast()) {
            MemoryStack stack = cachedStack;
            if (stack == null) {
                stack = MemoryStack.stackGet();
                cachedStack = stack;
            }
            return stack;
        }
        return MemoryStack.stackGet();
    }

    /**
     * Returns a 64-byte aligned 1024-byte native scratch buffer on the Render thread, or {@code 0L} off-thread.
     */
    public static long acquireRenderScratch1024() {
        return isRenderThreadFast() ? RENDER_SCRATCH_PTR : 0L;
    }

    public static BlockPos.MutableBlockPos acquireMutableBlockPos() {
        return isRenderThreadFast() ? RENDER_BLOCK_POS : new BlockPos.MutableBlockPos();
    }

    public static Quaternionf acquireScratchQuat() {
        return isRenderThreadFast() ? RENDER_QUAT : new Quaternionf();
    }
}
