package com.ijwfps.jcstress;

import com.ijwfps.core.v5.PagedCowLongMap;
import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Expect;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.IIII_Result;

/**
 * Verifies that concurrent readers hammering distinct {@code 4 x 4 x 4} pages of the same
 * published {@link PagedCowLongMap} snapshot (benignly racing on the {@code lastPage} cache)
 * NEVER observe a wrong page, torn key, or null entry while a writer mutates future epochs.
 */
@JCStressTest
@Outcome(id = "10, 20, 20, 10", expect = Expect.ACCEPTABLE, desc = "Both readers read epoch=1 pages cleanly")
@Outcome(id = "11, 21, 21, 11", expect = Expect.ACCEPTABLE, desc = "Both readers read epoch=2 pages cleanly")
@Outcome(id = "10, 20, 21, 11", expect = Expect.ACCEPTABLE, desc = "Reader1 saw epoch=1, Reader2 saw epoch=2")
@Outcome(id = "11, 21, 20, 10", expect = Expect.ACCEPTABLE, desc = "Reader1 saw epoch=2, Reader2 saw epoch=1")
@State
public class PagedCowLongMapMultiReaderJcstressTest {
    private static final long PAGE1_KEY = 0L;
    private static final long PAGE2_KEY = 4L; // Distinct 4x4x4 page (y=4 vs y=0)

    private final PagedCowLongMap<Integer> updating;
    private volatile PagedCowLongMap<Integer> visible;

    public PagedCowLongMapMultiReaderJcstressTest() {
        this.updating = new PagedCowLongMap<>();
        this.updating.put(PAGE1_KEY, 10);
        this.updating.put(PAGE2_KEY, 20);
        this.visible = this.updating.snapshot();
    }

    @Actor
    public void writer() {
        this.updating.put(PAGE1_KEY, 11);
        this.updating.put(PAGE2_KEY, 21);
        this.visible = this.updating.snapshot();
        this.updating.put(PAGE1_KEY, 12);
        this.updating.put(PAGE2_KEY, 22);
    }

    @Actor
    public void reader1(IIII_Result r) {
        PagedCowLongMap<Integer> snap = this.visible;
        Integer p1 = snap.get(PAGE1_KEY);
        Integer p2 = snap.get(PAGE2_KEY);
        r.r1 = p1 == null ? -1 : p1;
        r.r2 = p2 == null ? -1 : p2;
    }

    @Actor
    public void reader2(IIII_Result r) {
        PagedCowLongMap<Integer> snap = this.visible;
        Integer p2 = snap.get(PAGE2_KEY);
        Integer p1 = snap.get(PAGE1_KEY);
        r.r3 = p2 == null ? -1 : p2;
        r.r4 = p1 == null ? -1 : p1;
    }
}
