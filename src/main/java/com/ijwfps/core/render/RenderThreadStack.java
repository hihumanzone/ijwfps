package com.ijwfps.core.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.core.BlockPos;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.system.MemoryStack;

/**
 * Caches single-thread Render-thread resources ({@link MemoryStack}, reusable
 * {@link BlockPos.MutableBlockPos}, {@link Quaternionf}, and {@link Matrix4f}) using an
 * inexpensive thread identity check instead of repeated {@code ThreadLocal.get()} lookups or
 * per-frame heap allocations.
 */
public final class RenderThreadStack {
    private static volatile Thread renderThread;
    private static MemoryStack cachedStack;
    private static final BlockPos.MutableBlockPos RENDER_BLOCK_POS = new BlockPos.MutableBlockPos();
    private static final Quaternionf RENDER_QUAT = new Quaternionf();
    private static final Matrix4f RENDER_MAT4 = new Matrix4f();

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

    public static BlockPos.MutableBlockPos acquireMutableBlockPos() {
        return isRenderThreadFast() ? RENDER_BLOCK_POS : new BlockPos.MutableBlockPos();
    }

    public static Quaternionf acquireScratchQuat() {
        return isRenderThreadFast() ? RENDER_QUAT : new Quaternionf();
    }

    public static Matrix4f acquireScratchMat4() {
        return isRenderThreadFast() ? RENDER_MAT4 : new Matrix4f();
    }
}
