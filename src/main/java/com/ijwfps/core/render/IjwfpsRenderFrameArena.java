package com.ijwfps.core.render;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Arrays;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * Bounded, G1GC-clean frame arena for Render-thread primitive math snapshots
 * ({@code PoseStack.Pose} and {@code Matrix4f}) submitted into {@code SubmitNodeCollection}.
 *
 * <p>Strictly scoped to the active {@code Minecraft.renderFrame} on the Render thread via
 * {@code try/finally}: any off-thread or overflowing call falls back cleanly to standard fresh
 * object allocation. Pooled objects contain zero external object references and automatically
 * shrink back to baseline capacity after idle frames.
 */
public final class IjwfpsRenderFrameArena {
    public static final int MAX_POOLED_POSES = 4096;
    public static final int MAX_POOLED_MAT4 = 4096;
    private static final int INITIAL_CAP = 128;
    private static final int SHRINK_LOW_WATERMARK_FRAMES = 300;

    private static volatile Thread renderThread;
    private static boolean inFrame;

    private static PoseStack.Pose[] poseSlab = new PoseStack.Pose[INITIAL_CAP];
    private static int poseCount = 0;
    private static int poseCursor = 0;
    private static int lowPoseFrames = 0;

    private static Matrix4f[] mat4Slab = new Matrix4f[INITIAL_CAP];
    private static int mat4Count = 0;
    private static int mat4Cursor = 0;
    private static int lowMat4Frames = 0;

    private IjwfpsRenderFrameArena() {}

    public static void beginFrame() {
        renderThread = Thread.currentThread();
        inFrame = true;
        poseCursor = 0;
        mat4Cursor = 0;
    }

    public static void endFrame() {
        if (Thread.currentThread() != renderThread) {
            return;
        }
        inFrame = false;

        if (poseSlab.length > INITIAL_CAP && poseCursor < (poseSlab.length >>> 2)) {
            if (++lowPoseFrames >= SHRINK_LOW_WATERMARK_FRAMES) {
                int target = Math.max(INITIAL_CAP, Integer.highestOneBit(Math.max(INITIAL_CAP, poseCursor)) << 2);
                if (target < poseSlab.length) {
                    poseSlab = Arrays.copyOf(poseSlab, target);
                    poseCount = Math.min(poseCount, target);
                }
                lowPoseFrames = 0;
            }
        } else {
            lowPoseFrames = 0;
        }

        if (mat4Slab.length > INITIAL_CAP && mat4Cursor < (mat4Slab.length >>> 2)) {
            if (++lowMat4Frames >= SHRINK_LOW_WATERMARK_FRAMES) {
                int target = Math.max(INITIAL_CAP, Integer.highestOneBit(Math.max(INITIAL_CAP, mat4Cursor)) << 2);
                if (target < mat4Slab.length) {
                    mat4Slab = Arrays.copyOf(mat4Slab, target);
                    mat4Count = Math.min(mat4Count, target);
                }
                lowMat4Frames = 0;
            }
        } else {
            lowMat4Frames = 0;
        }

        poseCursor = 0;
        mat4Cursor = 0;
    }

    public static boolean isInFrame() {
        return inFrame && Thread.currentThread() == renderThread;
    }

    public static PoseStack.Pose copyPosePooled(PoseStack.Pose src) {
        if (!inFrame || Thread.currentThread() != renderThread || poseCursor >= MAX_POOLED_POSES) {
            return src.copy();
        }
        int idx = poseCursor++;
        if (idx >= poseSlab.length) {
            int nextCap = Math.min(MAX_POOLED_POSES, poseSlab.length << 1);
            poseSlab = Arrays.copyOf(poseSlab, nextCap);
        }
        PoseStack.Pose slot = poseSlab[idx];
        if (slot == null) {
            slot = new PoseStack().last();
            poseSlab[idx] = slot;
            if (idx >= poseCount) {
                poseCount = idx + 1;
            }
        }
        slot.set(src);
        return slot;
    }

    public static Matrix4f copyMatrix4fPooled(Matrix4fc src) {
        if (!inFrame || Thread.currentThread() != renderThread || mat4Cursor >= MAX_POOLED_MAT4) {
            return new Matrix4f(src);
        }
        int idx = mat4Cursor++;
        if (idx >= mat4Slab.length) {
            int nextCap = Math.min(MAX_POOLED_MAT4, mat4Slab.length << 1);
            mat4Slab = Arrays.copyOf(mat4Slab, nextCap);
        }
        Matrix4f slot = mat4Slab[idx];
        if (slot == null) {
            slot = new Matrix4f(src);
            mat4Slab[idx] = slot;
            if (idx >= mat4Count) {
                mat4Count = idx + 1;
            }
        } else {
            slot.set(src);
        }
        return slot;
    }

    public static void clearForTest() {
        inFrame = false;
        poseSlab = new PoseStack.Pose[INITIAL_CAP];
        poseCount = 0;
        poseCursor = 0;
        lowPoseFrames = 0;
        mat4Slab = new Matrix4f[INITIAL_CAP];
        mat4Count = 0;
        mat4Cursor = 0;
        lowMat4Frames = 0;
    }

    public static int pooledPoseCountForTest() {
        return poseCount;
    }

    public static int pooledMat4CountForTest() {
        return mat4Count;
    }
}
