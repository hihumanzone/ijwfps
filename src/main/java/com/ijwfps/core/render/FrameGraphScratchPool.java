package com.ijwfps.core.render;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import org.jspecify.annotations.Nullable;

/**
 * Thread-local depth-bounded scratch stack for {@code FrameGraphBuilder.execute} ({@code V3-B7}).
 *
 * <p>Eliminates per-frame {@code ArrayDeque}, {@code ArrayList}, two {@code BitSet}s, and
 * {@code Pass[]} allocations while clearing every reference in {@code finally} to avoid retaining
 * closed frame-graph objects across frames or exceptions.
 */
public final class FrameGraphScratchPool {
    public static final int MAX_DEPTH = 4;

    private static final ThreadLocal<ScratchStack> STACK =
        ThreadLocal.withInitial(ScratchStack::new);

    private FrameGraphScratchPool() {}

    public static @Nullable ScratchFrame tryAcquire() {
        return STACK.get().acquire();
    }

    public static final class ScratchStack {
        private final ScratchFrame[] frames = new ScratchFrame[MAX_DEPTH];
        private int depth;

        public @Nullable ScratchFrame acquire() {
            if (this.depth >= MAX_DEPTH) {
                return null;
            }
            ScratchFrame frame = this.frames[this.depth];
            if (frame == null) {
                frame = new ScratchFrame(this);
                this.frames[this.depth] = frame;
            }
            this.depth++;
            frame.prepare();
            return frame;
        }

        void releaseTop() {
            if (this.depth > 0) {
                this.depth--;
            }
        }

        public int activeDepth() {
            return this.depth;
        }
    }

    public static final class ScratchFrame {
        private final ScratchStack owner;
        public final BitSet passesToKeep = new BitSet(64);
        public final BitSet visiting = new BitSet(64);
        public final ArrayDeque<Object> queue = new ArrayDeque<>(32);
        public final ArrayList<Object> passesInOrder = new ArrayList<>(32);
        private Object[] lastPassByResource = new Object[64];

        ScratchFrame(ScratchStack owner) {
            this.owner = owner;
        }

        void prepare() {
            this.passesToKeep.clear();
            this.visiting.clear();
            this.queue.clear();
            this.passesInOrder.clear();
        }

        public Object[] ensureLastPassCapacity(int resourceCount) {
            if (this.lastPassByResource.length < resourceCount) {
                int newLen = Math.max(resourceCount, this.lastPassByResource.length << 1);
                this.lastPassByResource = new Object[newLen];
            }
            return this.lastPassByResource;
        }

        public void release(int usedResources) {
            this.passesToKeep.clear();
            this.visiting.clear();
            this.queue.clear();
            this.passesInOrder.clear();
            int clearLen = Math.min(usedResources, this.lastPassByResource.length);
            if (clearLen > 0) {
                Arrays.fill(this.lastPassByResource, 0, clearLen, null);
            }
            this.owner.releaseTop();
        }
    }
}
