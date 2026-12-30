package com.ijwfps.jcstress;

import com.ijwfps.core.v5.PagedCowLongMap;
import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Expect;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.II_Result;

/**
 * Weak-memory-model (ARM64 + x86-64) JCStress verification for {@link PagedCowLongMap}
 * ({@code V5-RFC-003}): proves that once {@code writer.snapshot()} is published via a
 * {@code volatile} reference ({@code visibleSectionData}), subsequent COW mutations by the writer
 * on the exact same {@code 4 x 4 x 4} page NEVER leak into or tear reads on the published snapshot.
 */
@JCStressTest
@Outcome(id = "1, 1", expect = Expect.ACCEPTABLE, desc = "Reader read initial epoch=1 snapshot cleanly")
@Outcome(id = "2, 2", expect = Expect.ACCEPTABLE, desc = "Reader read published epoch=2 snapshot cleanly")
@Outcome(id = "1, 2", expect = Expect.FORBIDDEN, desc = "Torn/leaked COW write from epoch 2 into epoch 1 snapshot")
@Outcome(id = "2, 1", expect = Expect.FORBIDDEN, desc = "Torn read of partially published epoch 2 snapshot")
@Outcome(id = "-1, -1", expect = Expect.FORBIDDEN, desc = "Null page or entry seen on valid keys")
@State
public class PagedCowLongMapJcstressTest {
    private static final long KEY_A = 0L;
    private static final long KEY_B = 1L; // Same 4x4x4 page as KEY_A!

    private final PagedCowLongMap<Integer> updating;
    private volatile PagedCowLongMap<Integer> visible;

    public PagedCowLongMapJcstressTest() {
        this.updating = new PagedCowLongMap<>();
        this.updating.put(KEY_A, 1);
        this.updating.put(KEY_B, 1);
        this.visible = this.updating.snapshot();
    }

    @Actor
    public void writer() {
        // Epoch 2 mutation on same page, publish snapshot, then immediately mutate again for epoch 3!
        this.updating.put(KEY_A, 2);
        this.updating.put(KEY_B, 2);
        this.visible = this.updating.snapshot();
        this.updating.put(KEY_A, 3);
        this.updating.put(KEY_B, 3);
    }

    @Actor
    public void reader(II_Result r) {
        PagedCowLongMap<Integer> snap = this.visible;
        Integer a = snap.get(KEY_A);
        Integer b = snap.get(KEY_B);
        r.r1 = a == null ? -1 : a;
        r.r2 = b == null ? -1 : b;
    }
}
