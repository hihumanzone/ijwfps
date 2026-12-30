package com.ijwfps.v5;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.bridge.v5.SwitchPointCircuitBreaker;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.pastalab.fray.junit.junit5.FrayTestExtension;
import org.pastalab.fray.junit.junit5.annotations.FrayTest;

/**
 * Controlled concurrency tests executed under CMU Fray ({@code ./gradlew frayTest}).
 *
 * <p>Tagged {@code "fray"} so normal {@code test}/{@code testZgc} runs stay fast while Fray's
 * shadow-locking scheduler explores deterministic interleavings.
 */
@Tag("fray")
@ExtendWith(FrayTestExtension.class)
final class FrayConcurrencyTest {
    private static final class PublishedBox {
        private static final VarHandle READY_VH;

        static {
            try {
                READY_VH = MethodHandles.lookup().findVarHandle(PublishedBox.class, "ready", int.class);
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        int payload;
        int ready;
    }

    @FrayTest(iterations = 100)
    void switchPointCircuitBreakerTripsExactlyOnceUnderConcurrentFailures() throws InterruptedException {
        SwitchPointCircuitBreaker breaker = new SwitchPointCircuitBreaker("v5.fray_test");
        AtomicInteger winners = new AtomicInteger();

        Thread t1 = new Thread(() -> {
            if (breaker.trip("thread_1")) {
                winners.incrementAndGet();
            }
        });
        Thread t2 = new Thread(() -> {
            if (breaker.trip("thread_2")) {
                winners.incrementAndGet();
            }
        });
        t1.start();
        t2.start();
        t1.join();
        t2.join();

        assertEquals(1, winners.get(), "Exactly one thread must win trip() CAS");
        assertTrue(breaker.isTripped());
    }

    @FrayTest(iterations = 100)
    void releaseAcquirePublicationNeverExposesZeroPayloadAfterReady() throws InterruptedException {
        PublishedBox box = new PublishedBox();
        AtomicInteger observedBad = new AtomicInteger();

        Thread writer = new Thread(() -> {
            box.payload = 42;
            PublishedBox.READY_VH.setRelease(box, 1);
        });
        Thread reader = new Thread(() -> {
            if ((int) PublishedBox.READY_VH.getAcquire(box) == 1 && box.payload != 42) {
                observedBad.incrementAndGet();
            }
        });
        writer.start();
        reader.start();
        writer.join();
        reader.join();

        assertEquals(0, observedBad.get(), "Acquire read of ready==1 must observe payload==42");
    }
}
