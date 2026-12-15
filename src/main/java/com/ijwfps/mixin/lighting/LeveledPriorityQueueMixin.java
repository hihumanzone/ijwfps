package com.ijwfps.mixin.lighting;

import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import net.minecraft.world.level.lighting.LeveledPriorityQueue;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Accelerates {@link LeveledPriorityQueue#checkFirstQueuedLevel} using a bitmask of non-empty buckets
 * and hardware {@link Long#numberOfTrailingZeros(long)} scan, eliminating {@code CallbackInfoReturnable}
 * and {@code Long} boxing on primitive queue operations.
 */
@Mixin(LeveledPriorityQueue.class)
public abstract class LeveledPriorityQueueMixin {
    @Shadow @Final private int levelCount;
    @Shadow @Final private LongLinkedOpenHashSet[] queues;
    @Shadow private int firstQueuedLevel;

    @Unique
    private long[] ijwfps$activeMask;

    @Inject(method = "<init>(II)V", at = @At("RETURN"))
    private void ijwfps$initMask(int levelCount, int expectedSize, CallbackInfo ci) {
        this.ijwfps$activeMask = new long[(levelCount + 63) >>> 6];
    }

    /**
     * @author IJWFPS
     * @reason Updates bitmask on enqueue with zero CallbackInfo allocation.
     */
    @Overwrite
    public void enqueue(long node, int key) {
        this.queues[key].add(node);
        this.ijwfps$activeMask[key >>> 6] |= (1L << (key & 63));
        if (this.firstQueuedLevel > key) {
            this.firstQueuedLevel = key;
        }
    }

    /**
     * @author IJWFPS
     * @reason Unboxed primitive dequeue eliminating Long boxing and CallbackInfoReturnable.
     */
    @Overwrite
    public long removeFirstLong() {
        int cur = this.firstQueuedLevel;
        LongLinkedOpenHashSet bucket = this.queues[cur];
        long value = bucket.removeFirstLong();
        if (bucket.isEmpty()) {
            this.ijwfps$activeMask[cur >>> 6] &= ~(1L << (cur & 63));
            this.ijwfps$advanceFirstQueuedLevel(cur + 1, this.levelCount);
        }
        return value;
    }

    /**
     * @author IJWFPS
     * @reason Updates bitmask on dequeue with zero CallbackInfo allocation.
     */
    @Overwrite
    public void dequeue(long node, int key, int upperBound) {
        LongLinkedOpenHashSet bucket = this.queues[key];
        bucket.remove(node);
        if (bucket.isEmpty()) {
            this.ijwfps$activeMask[key >>> 6] &= ~(1L << (key & 63));
            if (this.firstQueuedLevel == key) {
                this.ijwfps$advanceFirstQueuedLevel(key + 1, upperBound);
            }
        }
    }

    /**
     * @author IJWFPS
     * @reason Scans bitmask via numberOfTrailingZeros without CallbackInfo allocation.
     */
    @Overwrite
    private void checkFirstQueuedLevel(int upperBound) {
        this.ijwfps$advanceFirstQueuedLevel(this.firstQueuedLevel + 1, upperBound);
    }

    @Unique
    private void ijwfps$advanceFirstQueuedLevel(int startLevel, int maxLevel) {
        if (startLevel >= maxLevel) {
            this.firstQueuedLevel = maxLevel;
            return;
        }
        int wordIdx = startLevel >>> 6;
        int maxWord = (maxLevel - 1) >>> 6;
        long word = this.ijwfps$activeMask[wordIdx] & (~0L << (startLevel & 63));
        while (true) {
            if (word != 0L) {
                int found = (wordIdx << 6) + Long.numberOfTrailingZeros(word);
                this.firstQueuedLevel = Math.min(found, maxLevel);
                return;
            }
            wordIdx++;
            if (wordIdx > maxWord) {
                this.firstQueuedLevel = maxLevel;
                return;
            }
            word = this.ijwfps$activeMask[wordIdx];
        }
    }
}
