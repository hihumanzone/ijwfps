package com.ijwfps.core.render;

import com.ijwfps.bridge.render.TrackingItemStatePoolAccess;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Arrays;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * Bounded, G1GC-clean frame arena for Render-thread snapshots ({@code PoseStack.Pose},
 * {@code Matrix4f}, and {@code TrackingItemStackRenderState}).
 *
 * <p>Strictly scoped to the active {@code Minecraft.renderFrame} on the Render thread via
 * {@code try/finally}: any off-thread or overflowing call falls back cleanly to standard fresh
 * object allocation. Pooled {@code TrackingItemStackRenderState} entries are fully cleared at
 * {@link #endFrame()} so no live model/quad/identity references survive across frames, and all
 * slabs automatically shrink back toward baseline capacity after idle frames.
 */
public final class IjwfpsRenderFrameArena {
    public static final int MAX_POOLED_POSES = 4096;
    public static final int MAX_POOLED_MAT4 = 4096;
    public static final int MAX_POOLED_ITEM_STATES = 512;
    private static final int INITIAL_CAP = 128;
    private static final int INITIAL_ITEM_CAP = 64;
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

    private static TrackingItemStackRenderState[] itemStateSlab = new TrackingItemStackRenderState[INITIAL_ITEM_CAP];
    private static int itemStateCount = 0;
    private static int itemStateCursor = 0;
    private static int lowItemStateFrames = 0;

    private IjwfpsRenderFrameArena() {}

    public static void beginFrame() {
        renderThread = Thread.currentThread();
        inFrame = true;
        poseCursor = 0;
        mat4Cursor = 0;
        itemStateCursor = 0;
    }

    public static void endFrame() {
        if (Thread.currentThread() != renderThread) {
            return;
        }
        inFrame = false;

        // Clear all references held by pooled TrackingItemStackRenderState slots immediately so
        // no ItemQuads, SpecialModelRenderer arguments, or identity elements leak into Old-gen.
        for (int i = 0; i < itemStateCursor; i++) {
            TrackingItemStackRenderState slot = itemStateSlab[i];
            if (slot instanceof TrackingItemStatePoolAccess resettable) {
                resettable.ijwfps$resetPooled();
            } else if (slot != null) {
                slot.clear();
            }
        }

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

        if (itemStateSlab.length > INITIAL_ITEM_CAP && itemStateCursor < (itemStateSlab.length >>> 2)) {
            if (++lowItemStateFrames >= SHRINK_LOW_WATERMARK_FRAMES) {
                int target = Math.max(
                        INITIAL_ITEM_CAP, Integer.highestOneBit(Math.max(INITIAL_ITEM_CAP, itemStateCursor)) << 2);
                if (target < itemStateSlab.length) {
                    itemStateSlab = Arrays.copyOf(itemStateSlab, target);
                    itemStateCount = Math.min(itemStateCount, target);
                }
                lowItemStateFrames = 0;
            }
        } else {
            lowItemStateFrames = 0;
        }

        poseCursor = 0;
        mat4Cursor = 0;
        itemStateCursor = 0;
    }

    public static boolean isInFrame() {
        return Thread.currentThread() == renderThread && inFrame;
    }

    public static PoseStack.Pose copyPosePooled(PoseStack.Pose src) {
        if (Thread.currentThread() != renderThread || !inFrame || poseCursor >= MAX_POOLED_POSES) {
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
        if (Thread.currentThread() != renderThread || !inFrame || mat4Cursor >= MAX_POOLED_MAT4) {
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

    public static TrackingItemStackRenderState acquireTrackingItemState() {
        if (Thread.currentThread() != renderThread || !inFrame || itemStateCursor >= MAX_POOLED_ITEM_STATES) {
            return new TrackingItemStackRenderState();
        }
        int idx = itemStateCursor++;
        if (idx >= itemStateSlab.length) {
            int nextCap = Math.min(MAX_POOLED_ITEM_STATES, itemStateSlab.length << 1);
            itemStateSlab = Arrays.copyOf(itemStateSlab, nextCap);
        }
        TrackingItemStackRenderState slot = itemStateSlab[idx];
        if (slot == null) {
            slot = new TrackingItemStackRenderState();
            itemStateSlab[idx] = slot;
            if (idx >= itemStateCount) {
                itemStateCount = idx + 1;
            }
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
        itemStateSlab = new TrackingItemStackRenderState[INITIAL_ITEM_CAP];
        itemStateCount = 0;
        itemStateCursor = 0;
        lowItemStateFrames = 0;
    }

    public static int pooledPoseCountForTest() {
        return poseCount;
    }

    public static int pooledMat4CountForTest() {
        return mat4Count;
    }

    public static int pooledItemStateCountForTest() {
        return itemStateCount;
    }
}
