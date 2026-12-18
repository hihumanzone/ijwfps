package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.core.vulkan.FramebufferCache;
import com.ijwfps.core.vulkan.FramebufferInvalidationBus;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class FramebufferCacheTest {
    @Test
    void invalidationBusPropagatesAcrossAllCaches() {
        FramebufferInvalidationBus.INSTANCE.resetForTest();
        List<Long> deferredA = new ArrayList<>();
        List<Long> deferredB = new ArrayList<>();
        FramebufferCache cacheA = new FramebufferCache(16, deferredA::add, fb -> {});
        FramebufferCache cacheB = new FramebufferCache(16, deferredB::add, fb -> {});

        cacheA.insertRaw(1L, 100, 100, 1, new long[] {42L}, 1001L);
        cacheB.insertRaw(2L, 100, 100, 1, new long[] {42L, 77L}, 2002L);
        cacheB.insertRaw(2L, 100, 100, 1, new long[] {99L}, 2003L);

        FramebufferInvalidationBus.INSTANCE.publishClosedView(42L);
        cacheA.syncInvalidations();
        cacheB.syncInvalidations();

        assertEquals(0L, cacheA.findArray(1L, 100, 100, 1, new long[] {42L}, 1));
        assertEquals(0L, cacheB.findArray(2L, 100, 100, 1, new long[] {42L, 77L}, 2));
        assertEquals(2003L, cacheB.findArray(2L, 100, 100, 1, new long[] {99L}, 1));
        assertEquals(List.of(1001L), deferredA);
        assertEquals(List.of(2002L), deferredB);
    }

    @Test
    void hitsInvalidateViewsAndEvictCleanly() {
        List<Long> deferred = new ArrayList<>();
        List<Long> immediate = new ArrayList<>();
        FramebufferCache cache = new FramebufferCache(4, deferred::add, immediate::add);

        long[] att1 = new long[] {101L, 102L};
        cache.insertRaw(10L, 1920, 1080, 1, att1, 9001L);
        assertEquals(9001L, cache.findArray(10L, 1920, 1080, 1, new long[] {101L, 102L}, 2));
        assertEquals(0L, cache.findArray(10L, 1920, 1081, 1, new long[] {101L, 102L}, 2));
        assertEquals(0L, cache.findArray(10L, 1920, 1080, 1, new long[] {101L, 999L}, 2));

        cache.insertRaw(10L, 800, 600, 1, new long[] {102L, 103L}, 9002L);
        cache.insertRaw(11L, 800, 600, 1, new long[] {104L}, 9003L);
        assertEquals(3, cache.size());

        // Closing view 102L must invalidate BOTH 9001L and 9002L without touching 9003L
        cache.invalidateView(102L);
        assertEquals(1, cache.size());
        assertEquals(0L, cache.findArray(10L, 1920, 1080, 1, att1, 2));
        assertEquals(9003L, cache.findArray(11L, 800, 600, 1, new long[] {104L}, 1));
        assertTrue(deferred.contains(9001L));
        assertTrue(deferred.contains(9002L));

        // Encoder teardown clears remaining entry immediately
        cache.destroyAllImmediate();
        assertEquals(0, cache.size());
        assertEquals(List.of(9003L), immediate);
    }

    @Test
    void enforcesMaxCapacityEviction() {
        List<Long> deferred = new ArrayList<>();
        FramebufferCache cache = new FramebufferCache(16, deferred::add, fb -> {});
        for (int i = 1; i <= 32; i++) {
            cache.insertRaw(1L, 64, 64, 1, new long[] {i * 10L}, 5000L + i);
        }
        assertEquals(16, cache.size());
        assertEquals(16, deferred.size());
        for (int i = 17; i <= 32; i++) {
            assertEquals(5000L + i, cache.findArray(1L, 64, 64, 1, new long[] {i * 10L}, 1));
        }
    }

    @Test
    void invalidationBusHandlesConcurrentPublishAndDrainWithoutToctouErrors() throws Exception {
        FramebufferInvalidationBus.INSTANCE.resetForTest();
        List<Long> deferred = new ArrayList<>();
        FramebufferCache cache = new FramebufferCache(32, deferred::add, fb -> {});
        cache.insertRaw(1L, 64, 64, 1, new long[] {999L}, 7777L);

        Thread publisher = new Thread(() -> {
            for (long i = 1; i <= 2000; i++) {
                FramebufferInvalidationBus.INSTANCE.publishClosedView(i);
            }
        });
        publisher.start();
        for (int i = 0; i < 500; i++) {
            cache.syncInvalidations();
        }
        publisher.join();
        cache.syncInvalidations();

        assertEquals(0L, cache.findArray(1L, 64, 64, 1, new long[] {999L}, 1));
        assertTrue(deferred.contains(7777L));
    }
}
