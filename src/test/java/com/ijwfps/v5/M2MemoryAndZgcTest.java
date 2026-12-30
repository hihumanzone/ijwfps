package com.ijwfps.v5;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.core.server.EntityDistanceSort;
import com.ijwfps.core.v5.PagedCowLongMap;
import com.ijwfps.registry.ExternalOverrideReader;
import com.ijwfps.registry.FeatureRegistry;
import com.ijwfps.registry.FeatureResolver;
import com.ijwfps.registry.ModEnvironment;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;
import net.minecraft.core.SectionPos;
import org.junit.jupiter.api.Test;

/**
 * S0 offline verification for Milestone M2 ({@code V5-RFC-003}, {@code V5-RFC-005}).
 */
final class M2MemoryAndZgcTest {

    @Property(tries = 200)
    void pagedCowLongMapMatchesReferenceAcrossSnapshotsAndMutations(
            @ForAll long seed, @ForAll @IntRange(min = 20, max = 300) int ops) {
        Random rng = new Random(seed);
        PagedCowLongMap<String> map = new PagedCowLongMap<>();
        Map<Long, String> ref = new HashMap<>();

        List<PagedCowLongMap<String>> snapshots = new ArrayList<>();
        List<Map<Long, String>> refSnapshots = new ArrayList<>();

        long[] keyPool = new long[64];
        keyPool[0] = 0L;
        keyPool[1] = Long.MIN_VALUE;
        keyPool[2] = Long.MAX_VALUE;
        keyPool[3] = -1L;
        for (int i = 4; i < keyPool.length; i++) {
            int sx = rng.nextInt(33) - 16;
            int sy = rng.nextInt(26) - 5;
            int sz = rng.nextInt(33) - 16;
            keyPool[i] = SectionPos.asLong(sx, sy, sz);
        }

        for (int step = 0; step < ops; step++) {
            int action = rng.nextInt(10);
            long k = keyPool[rng.nextInt(keyPool.length)];
            if (action < 5) {
                String v = "v" + step + "_" + rng.nextInt(4);
                assertEquals(ref.put(k, v), map.put(k, v));
            } else if (action < 8) {
                assertEquals(ref.remove(k), map.remove(k));
            } else {
                snapshots.add(map.snapshot());
                refSnapshots.add(new HashMap<>(ref));
            }
            assertEquals(ref.get(k), map.get(k));
            assertEquals(ref.containsKey(k), map.containsKey(k));
        }

        for (long k : keyPool) {
            assertEquals(ref.get(k), map.get(k));
        }
        // Every earlier snapshot must remain 100% immutable despite all later mutations!
        for (int s = 0; s < snapshots.size(); s++) {
            PagedCowLongMap<String> snap = snapshots.get(s);
            Map<Long, String> refSnap = refSnapshots.get(s);
            for (long k : keyPool) {
                assertEquals(refSnap.get(k), snap.get(k), "Snapshot #" + s + " mutated for key " + k);
            }
            assertThrows(UnsupportedOperationException.class, () -> snap.put(0L, "bad"));
            assertThrows(UnsupportedOperationException.class, () -> snap.remove(0L));
        }

        // Remove all remaining keys and verify empty pages are pruned (zero memory leak)
        for (long k : keyPool) {
            map.remove(k);
        }
        assertEquals(0, map.pageCount(), "All empty pages must be pruned when entries are removed");
    }

    @Test
    void pagedCowLongMapConcurrentVolatilePublicationNeverSeesTornState() throws Exception {
        PagedCowLongMap<Integer> writerMap = new PagedCowLongMap<>();
        int numKeys = 128;
        long[] keys = new long[numKeys];
        for (int i = 0; i < numKeys; i++) {
            keys[i] = SectionPos.asLong((i & 7) - 4, ((i >> 3) & 3) - 2, ((i >> 5) & 3) - 2);
            writerMap.put(keys[i], 0);
        }
        AtomicReference<PagedCowLongMap<Integer>> visible = new AtomicReference<>(writerMap.snapshot());
        AtomicBoolean running = new AtomicBoolean(true);
        AtomicBoolean failed = new AtomicBoolean(false);

        int readers = 4;
        CountDownLatch done = new CountDownLatch(readers);
        for (int r = 0; r < readers; r++) {
            Thread t = new Thread(() -> {
                try {
                    while (running.get() && !failed.get()) {
                        PagedCowLongMap<Integer> snap = visible.get();
                        Integer expected = snap.get(keys[0]);
                        if (expected == null) {
                            failed.set(true);
                            return;
                        }
                        for (int i = 1; i < numKeys; i++) {
                            Integer got = snap.get(keys[i]);
                            if (!expected.equals(got)) {
                                failed.set(true);
                                return;
                            }
                        }
                    }
                } finally {
                    done.countDown();
                }
            });
            t.start();
        }

        for (int epoch = 1; epoch <= 400 && !failed.get(); epoch++) {
            for (int i = 0; i < numKeys; i++) {
                writerMap.put(keys[i], epoch);
            }
            visible.set(writerMap.snapshot());
        }
        running.set(false);
        done.await();
        assertFalse(failed.get(), "Concurrent reader observed torn/inconsistent snapshot epoch");
    }

    @Property(tries = 300)
    void primitiveCycleEntityDistanceSortMatchesTimSortExact(@ForAll @Size(min = 0, max = 128) List<Double> rawKeys) {
        int n = rawKeys.size();
        record Item(int id, double key) {}
        List<Item> actual = new ArrayList<>(n);
        List<Item> expected = new ArrayList<>(n);
        double[] keys = new double[n];
        for (int i = 0; i < n; i++) {
            double k = rawKeys.get(i);
            Item it = new Item(i, k);
            actual.add(it);
            expected.add(it);
            keys[i] = k;
        }
        EntityDistanceSort.sortByPrecomputedKeys(actual, keys);
        expected.sort(Comparator.comparingDouble(Item::key));
        assertEquals(expected, actual);
    }

    @Test
    void m2FeaturesResolveCleanlyOnVanillaAndModdedStacks() {
        ModEnvironment vanilla = ModEnvironment.ofVersions(Map.of());
        FeatureResolver.ResolutionResult vanRes = FeatureResolver.resolve(
                FeatureRegistry.all(), vanilla, ExternalOverrideReader.OverrideSet.EMPTY, (id, dom) -> false);
        assertTrue(vanRes.isFeatureEnabled("light.incremental_paged_storage"));

        ModEnvironment modded = ModEnvironment.ofVersions(Map.of("sodium", "0.9.4+mc26.4"));
        FeatureResolver.ResolutionResult modRes = FeatureResolver.resolve(
                FeatureRegistry.all(), modded, ExternalOverrideReader.OverrideSet.EMPTY, (id, dom) -> false);
        assertTrue(modRes.isFeatureEnabled("light.incremental_paged_storage"));
        assertNull(modRes.disabledReasons().get("light.incremental_paged_storage"));
    }
}
