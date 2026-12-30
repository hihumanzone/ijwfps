package com.ijwfps.jcstress;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Arbiter;
import org.openjdk.jcstress.annotations.Expect;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.II_Result;

/**
 * Weak-memory-model (ARM64 + x86-64) JCStress verification of the release/acquire publication
 * pattern used by IJWFPS V5 retained-geometry and chunk-snapshot bridges.
 *
 * <p>On x86 TSO, missing release/acquire barriers can appear safe; executing this test on ARM64
 * ({@code ubuntu-24.04-arm}) with {@code -XX:+StressLCM/-XX:+StressGCM} rigorously verifies that a
 * reader observing {@code epoch == 1} via {@code getAcquire} NEVER observes stale {@code payload == 0}.
 */
@JCStressTest
@Outcome(id = "0, 0", expect = Expect.ACCEPTABLE, desc = "Reader observed unpublished epoch=0 and payload=0")
@Outcome(id = "0, 42", expect = Expect.ACCEPTABLE, desc = "Reader observed epoch=0 before release store of payload=42")
@Outcome(id = "1, 42", expect = Expect.ACCEPTABLE, desc = "Reader observed published epoch=1 and full payload=42")
@Outcome(id = "1, 0", expect = Expect.FORBIDDEN, desc = "Weak-memory reordering: observed epoch=1 with stale payload=0")
@State
public class EpochPublicationJcstressTest {
    private static final VarHandle EPOCH_VH;

    static {
        try {
            EPOCH_VH = MethodHandles.lookup().findVarHandle(EpochPublicationJcstressTest.class, "epoch", int.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    int payload;
    int epoch;

    @Actor
    public void writer() {
        payload = 42;
        EPOCH_VH.setRelease(this, 1);
    }

    @Actor
    public void reader(II_Result r) {
        int e = (int) EPOCH_VH.getAcquire(this);
        int p = payload;
        r.r1 = e;
        r.r2 = p;
    }

    @Arbiter
    public void arbiter(II_Result r) {
        // No post-check mutations needed; outcomes asserted declaratively above.
    }
}
