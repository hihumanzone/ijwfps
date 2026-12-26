package com.ijwfps.core.worldgen;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import org.jspecify.annotations.Nullable;

/**
 * Bounded per-worker-thread {@link DensityBuffer} pool eliminating megabyte-per-chunk
 * {@code DensityBuffer.createUnpooled} float[] allocations in {@code MaterialRuleContext} and
 * {@code MultiNoiseBiomeSource} (RFC-034).
 *
 * <p>All pooled buffers are strictly thread-local and explicitly released inside {@code finally}
 * blocks. Buffers outside a tracked scope fall back to vanilla unpooled allocation so no caller
 * can ever observe aliasing or leak memory.
 */
public final class IjwfpsDensityBufferPool {
    public static final int MAX_POOLED_PER_THREAD = 10;
    public static final int MAX_POOLED_FLOATS = 131_072; // 512 KiB max per buffer

    private static final ThreadLocal<LocalPool> LOCAL_POOL = ThreadLocal.withInitial(LocalPool::new);

    private IjwfpsDensityBufferPool() {}

    public static DensityBuffer acquire(int size, List<DensityBuffer> ownerList) {
        DensityBuffer buf = LOCAL_POOL.get().borrow(size);
        ownerList.add(buf);
        return buf;
    }

    public static void releaseAll(List<DensityBuffer> ownerList) {
        int n = ownerList.size();
        if (n == 0) {
            return;
        }
        LocalPool pool = LOCAL_POOL.get();
        for (int i = 0; i < n; i++) {
            pool.giveBack(ownerList.get(i));
        }
        ownerList.clear();
    }

    public static ScopeToken enterScope() {
        return LOCAL_POOL.get().enterScope();
    }

    public static void exitScope(ScopeToken token) {
        LOCAL_POOL.get().exitScope(token);
    }

    public static DensityBuffer acquireInActiveScopeOrUnpooled(int size) {
        LocalPool pool = LOCAL_POOL.get();
        if (pool.activeScope != null) {
            DensityBuffer buf = pool.borrow(size);
            pool.activeScope.buffers.add(buf);
            return buf;
        }
        return DensityBuffer.createUnpooled(size);
    }

    public static int pooledCountForCurrentThread() {
        return LOCAL_POOL.get().count;
    }

    public static void clearCurrentThread() {
        LocalPool pool = LOCAL_POOL.get();
        for (int i = 0; i < pool.count; i++) {
            pool.slots[i] = null;
        }
        pool.count = 0;
        pool.activeScope = null;
    }

    public static final class ScopeToken {
        final @Nullable ScopeToken previous;
        final ArrayList<DensityBuffer> buffers = new ArrayList<>(6);

        ScopeToken(@Nullable ScopeToken previous) {
            this.previous = previous;
        }
    }

    private static final class LocalPool {
        final DensityBuffer[] slots = new DensityBuffer[MAX_POOLED_PER_THREAD];
        int count;

        @Nullable
        ScopeToken activeScope;

        DensityBuffer borrow(int size) {
            if (size <= MAX_POOLED_FLOATS) {
                // Find smallest pooled buffer with capacity >= size (prefer exact match)
                int bestIdx = -1;
                int bestCap = Integer.MAX_VALUE;
                for (int i = 0; i < this.count; i++) {
                    int cap = this.slots[i].size();
                    if (cap == size) {
                        bestIdx = i;
                        break;
                    }
                    if (cap >= size && cap <= size * 2 && cap < bestCap) {
                        bestIdx = i;
                        bestCap = cap;
                    }
                }
                if (bestIdx >= 0) {
                    DensityBuffer backing = this.slots[bestIdx];
                    int last = --this.count;
                    this.slots[bestIdx] = this.slots[last];
                    this.slots[last] = null;
                    return backing.size() == size ? backing : backing.slice(size);
                }
            }
            return DensityBuffer.createUnpooled(size);
        }

        void giveBack(DensityBuffer buf) {
            if (buf == null || this.count >= MAX_POOLED_PER_THREAD || buf.capacity() > MAX_POOLED_FLOATS) {
                return;
            }
            this.slots[this.count++] = buf;
        }

        ScopeToken enterScope() {
            ScopeToken next = new ScopeToken(this.activeScope);
            this.activeScope = next;
            return next;
        }

        void exitScope(ScopeToken token) {
            if (this.activeScope == token) {
                this.activeScope = token.previous;
            }
            int n = token.buffers.size();
            for (int i = 0; i < n; i++) {
                giveBack(token.buffers.get(i));
            }
            token.buffers.clear();
        }
    }
}
