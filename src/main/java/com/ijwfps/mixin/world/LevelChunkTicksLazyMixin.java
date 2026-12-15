package com.ijwfps.mixin.world;

import it.unimi.dsi.fastutil.Hash;
import it.unimi.dsi.fastutil.objects.ObjectOpenCustomHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.SavedTick;
import net.minecraft.world.ticks.ScheduledTick;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lazily allocates per-chunk {@link PriorityQueue} and {@link ObjectOpenCustomHashSet} instances in
 * {@link LevelChunkTicks} only when ticks are actually scheduled by substituting shared immutable
 * empty sentinels at construction time (active only when Lithium is absent; Lithium replaces
 * {@link LevelChunkTicks} via {@code LevelChunkTicksMixin}).
 */
@Mixin(LevelChunkTicks.class)
public abstract class LevelChunkTicksLazyMixin<T> {
    @Unique
    private static final PriorityQueue<?> IJWFPS_EMPTY_QUEUE =
            new PriorityQueue<>(1, ScheduledTick.DRAIN_ORDER);

    @Unique
    private static final ObjectOpenCustomHashSet<?> IJWFPS_EMPTY_SET =
            new ObjectOpenCustomHashSet<>(0, ScheduledTick.UNIQUE_TICK_HASH);

    @Shadow
    @Final
    private static Comparator<ScheduledTick<?>> SUB_TICK_ORDERING;

    @Mutable
    @Shadow
    @Final
    private Queue<ScheduledTick<T>> tickQueue;

    @Shadow
    private @Nullable List<SavedTick<T>> pendingTicks;

    @Mutable
    @Shadow
    @Final
    private Set<ScheduledTick<?>> ticksPerPosition;

    @Shadow
    private @Nullable BiConsumer<LevelChunkTicks<T>, ScheduledTick<T>> onTickAdded;

    @Redirect(
            method = {"<init>()V", "<init>(Ljava/util/List;)V"},
            at = @At(value = "NEW", target = "java/util/PriorityQueue"))
    @SuppressWarnings("unchecked")
    private PriorityQueue<ScheduledTick<T>> ijwfps$useSharedEmptyQueue(
            Comparator<? super ScheduledTick<T>> comparator) {
        return (PriorityQueue<ScheduledTick<T>>) IJWFPS_EMPTY_QUEUE;
    }

    @Redirect(
            method = "<init>()V",
            at = @At(value = "NEW", target = "it/unimi/dsi/fastutil/objects/ObjectOpenCustomHashSet"))
    @SuppressWarnings("unchecked")
    private ObjectOpenCustomHashSet<ScheduledTick<?>> ijwfps$useSharedEmptySet(
            Hash.Strategy<? super ScheduledTick<?>> strategy) {
        return (ObjectOpenCustomHashSet<ScheduledTick<?>>) IJWFPS_EMPTY_SET;
    }

    @Inject(method = "<init>(Ljava/util/List;)V", at = @At("RETURN"))
    @SuppressWarnings("unchecked")
    private void ijwfps$dropEmptyPendingSet(List<SavedTick<T>> pendingTicks, CallbackInfo ci) {
        if (pendingTicks == null || pendingTicks.isEmpty()) {
            this.ticksPerPosition = (Set<ScheduledTick<?>>) IJWFPS_EMPTY_SET;
        }
    }

    @Unique
    private boolean ijwfps$isEmptyQueue(Queue<ScheduledTick<T>> q) {
        return q == null || q == IJWFPS_EMPTY_QUEUE;
    }

    @Unique
    private boolean ijwfps$isEmptySet(Set<ScheduledTick<?>> s) {
        return s == null || s == IJWFPS_EMPTY_SET;
    }

    @Unique
    private Queue<ScheduledTick<T>> ijwfps$ensureTickQueue() {
        Queue<ScheduledTick<T>> q = this.tickQueue;
        if (ijwfps$isEmptyQueue(q)) {
            q = new PriorityQueue<>(ScheduledTick.DRAIN_ORDER);
            this.tickQueue = q;
        }
        return q;
    }

    @Unique
    private Set<ScheduledTick<?>> ijwfps$ensureTicksPerPosition() {
        Set<ScheduledTick<?>> s = this.ticksPerPosition;
        if (ijwfps$isEmptySet(s)) {
            s = new ObjectOpenCustomHashSet<>(ScheduledTick.UNIQUE_TICK_HASH);
            this.ticksPerPosition = s;
        }
        return s;
    }

    /**
     * @author IJWFPS
     * @reason Fast null return on shared empty sentinel queue.
     */
    @Overwrite
    public @Nullable ScheduledTick<T> peek() {
        Queue<ScheduledTick<T>> q = this.tickQueue;
        return ijwfps$isEmptyQueue(q) ? null : q.peek();
    }

    /**
     * @author IJWFPS
     * @reason Fast null return on shared empty sentinel queue.
     */
    @Overwrite
    public @Nullable ScheduledTick<T> poll() {
        Queue<ScheduledTick<T>> q = this.tickQueue;
        if (ijwfps$isEmptyQueue(q)) {
            return null;
        }
        ScheduledTick<T> result = q.poll();
        if (result != null && !ijwfps$isEmptySet(this.ticksPerPosition)) {
            this.ticksPerPosition.remove(result);
        }
        return result;
    }

    /**
     * @author IJWFPS
     * @reason Lazily allocate per-chunk tick structures only on first scheduled tick.
     */
    @Overwrite
    public void schedule(ScheduledTick<T> tick) {
        if (this.ijwfps$ensureTicksPerPosition().add(tick)) {
            this.scheduleUnchecked(tick);
        }
    }

    /**
     * @author IJWFPS
     * @reason Lazily allocate tickQueue only when queuing the first tick.
     */
    @Overwrite
    private void scheduleUnchecked(ScheduledTick<T> tick) {
        this.ijwfps$ensureTickQueue().add(tick);
        if (this.onTickAdded != null) {
            @SuppressWarnings("unchecked")
            LevelChunkTicks<T> self = (LevelChunkTicks<T>) (Object) this;
            this.onTickAdded.accept(self, tick);
        }
    }

    /**
     * @author IJWFPS
     * @reason Fast false when no ticks exist on chunk.
     */
    @Overwrite
    public boolean hasScheduledTick(BlockPos pos, T type) {
        Set<ScheduledTick<?>> s = this.ticksPerPosition;
        return !ijwfps$isEmptySet(s) && s.contains(ScheduledTick.probe(type, pos));
    }

    /**
     * @author IJWFPS
     * @reason Avoid allocating iterator when chunk has zero queued ticks.
     */
    @Overwrite
    public void removeIf(Predicate<ScheduledTick<T>> test) {
        Queue<ScheduledTick<T>> q = this.tickQueue;
        if (ijwfps$isEmptyQueue(q) || q.isEmpty()) {
            return;
        }
        Iterator<ScheduledTick<T>> iterator = q.iterator();
        Set<ScheduledTick<?>> s = this.ticksPerPosition;
        while (iterator.hasNext()) {
            ScheduledTick<T> tick = iterator.next();
            if (test.test(tick)) {
                iterator.remove();
                if (!ijwfps$isEmptySet(s)) {
                    s.remove(tick);
                }
            }
        }
    }

    /**
     * @author IJWFPS
     * @reason Fast empty stream when chunk has zero queued ticks.
     */
    @Overwrite
    public Stream<ScheduledTick<T>> getAll() {
        Queue<ScheduledTick<T>> q = this.tickQueue;
        return ijwfps$isEmptyQueue(q) ? Stream.empty() : q.stream();
    }

    /**
     * @author IJWFPS
     * @reason Handle shared empty sentinel queue in count().
     */
    @Overwrite
    public int count() {
        int queued = ijwfps$isEmptyQueue(this.tickQueue) ? 0 : this.tickQueue.size();
        int pending = this.pendingTicks == null ? 0 : this.pendingTicks.size();
        return queued + pending;
    }

    /**
     * @author IJWFPS
     * @reason Avoid sizing or sorting allocations on empty chunks during save/pack.
     */
    @Overwrite
    public List<SavedTick<T>> pack(long currentTick) {
        Queue<ScheduledTick<T>> q = this.tickQueue;
        int queueSize = ijwfps$isEmptyQueue(q) ? 0 : q.size();
        if (queueSize == 0 && (this.pendingTicks == null || this.pendingTicks.isEmpty())) {
            return new ArrayList<>(0);
        }
        List<SavedTick<T>> ticks = new ArrayList<>(queueSize);
        if (this.pendingTicks != null) {
            ticks.addAll(this.pendingTicks);
        }
        if (queueSize > 0) {
            List<ScheduledTick<T>> sortedTicks = new ArrayList<>(q);
            sortedTicks.sort(SUB_TICK_ORDERING);
            for (int i = 0, n = sortedTicks.size(); i < n; i++) {
                ticks.add(sortedTicks.get(i).toSavedTick(currentTick));
            }
        }
        return ticks;
    }
}
