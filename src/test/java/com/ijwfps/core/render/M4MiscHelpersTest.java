package com.ijwfps.core.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

final class M4MiscHelpersTest {
    @Test
    void frameGraphScratchPoolSupportsNestingClearsRefsAndBoundsDepth() {
        FrameGraphScratchPool.ScratchFrame f0 = FrameGraphScratchPool.tryAcquire();
        assertNotNull(f0);
        f0.passesToKeep.set(3);
        f0.visiting.set(7);
        f0.queue.add("outer-q");
        f0.passesInOrder.add("outer-p");
        Object[] arr0 = f0.ensureLastPassCapacity(80);
        arr0[79] = "ref79";

        FrameGraphScratchPool.ScratchFrame f1 = FrameGraphScratchPool.tryAcquire();
        assertNotNull(f1);
        assertNotSame(f0, f1);
        assertEquals(0, f1.passesToKeep.cardinality());
        assertEquals(0, f1.queue.size());
        assertEquals(0, f1.passesInOrder.size());
        f1.passesInOrder.add("inner-p");

        FrameGraphScratchPool.ScratchFrame f2 = FrameGraphScratchPool.tryAcquire();
        FrameGraphScratchPool.ScratchFrame f3 = FrameGraphScratchPool.tryAcquire();
        assertNotNull(f2);
        assertNotNull(f3);
        // Exceeding MAX_DEPTH (4) cleanly returns null to trigger unpooled fallback.
        assertNull(FrameGraphScratchPool.tryAcquire());

        f3.release(0);
        f2.release(0);
        f1.release(0);
        f0.release(80);

        // Released references must be wiped, and stack reuses f0 cleanly at depth 0.
        assertNull(arr0[79]);
        FrameGraphScratchPool.ScratchFrame reused = FrameGraphScratchPool.tryAcquire();
        assertSame(f0, reused);
        assertEquals(0, reused.passesToKeep.cardinality());
        assertEquals(0, reused.visiting.cardinality());
        assertEquals(0, reused.queue.size());
        assertEquals(0, reused.passesInOrder.size());
        reused.release(0);
    }
}
