package com.ijwfps.core.light;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.DataLayer;
import org.junit.jupiter.api.Test;

final class LightingSnapshotStressTest {
    @Test
    void persistentLightMapMatchesFastutilAcrossMutationsAndSnapshots() {
        Long2ObjectOpenHashMap<DataLayer> ref = new Long2ObjectOpenHashMap<>();
        PersistentLightSectionMap dut = new PersistentLightSectionMap();
        List<SnapshotPair> snapshots = new ArrayList<>();
        Random rng = new Random(0x5A17L);

        // Edge keys including 0L, negative coords, and multi-region boundaries.
        long[] seedKeys = new long[] {
            0L,
            SectionPos.asLong(0, 0, 0),
            SectionPos.asLong(7, 4, 7),
            SectionPos.asLong(8, 4, 8),
            SectionPos.asLong(-1, -4, -1),
            SectionPos.asLong(-9, 15, -9),
            SectionPos.asLong(100, 3, -100)
        };
        for (int i = 0; i < seedKeys.length; i++) {
            DataLayer layer = new DataLayer(i & 15);
            ref.put(seedKeys[i], layer);
            dut.put(seedKeys[i], layer);
        }

        for (int step = 0; step < 5000; step++) {
            int sx = rng.nextInt(40) - 20;
            int sy = rng.nextInt(24) - 4;
            int sz = rng.nextInt(40) - 20;
            long key = (step % 97 == 0) ? 0L : SectionPos.asLong(sx, sy, sz);

            int op = rng.nextInt(10);
            if (op < 5) {
                DataLayer layer = new DataLayer(step & 15);
                DataLayer prevRef = ref.put(key, layer);
                DataLayer prevDut = dut.put(key, layer);
                if (prevRef == null) {
                    assertNull(prevDut, "put null mismatch step=" + step);
                } else {
                    assertNotNull(prevDut, "put non-null mismatch step=" + step);
                    assertArrayEquals(prevRef.getData(), prevDut.getData(), "put prev data mismatch step=" + step);
                }
                assertSame(ref.get(key), dut.get(key), "get identity mismatch step=" + step);
            } else if (op < 8) {
                DataLayer remRef = ref.remove(key);
                DataLayer remDut = dut.remove(key);
                if (remRef == null) {
                    assertNull(remDut, "remove null mismatch step=" + step);
                } else {
                    assertNotNull(remDut, "remove non-null mismatch step=" + step);
                    assertArrayEquals(remRef.getData(), remDut.getData(), "remove data mismatch step=" + step);
                }
                assertNull(dut.get(key), "removed get mismatch step=" + step);
            } else if (ref.containsKey(key)) {
                DataLayer copiedRef = ref.get(key).copy();
                copiedRef.set(0, 0, 0, step & 15);
                ref.put(key, copiedRef);
                DataLayer copiedDut = dut.copyDataLayer(key);
                copiedDut.set(0, 0, 0, step & 15);
                assertArrayEquals(copiedRef.getData(), dut.get(key).getData(), "copyDataLayer mismatch step=" + step);
            }

            assertEquals(ref.size(), dut.size(), "size mismatch step=" + step);
            assertEquals(ref.containsKey(key), dut.containsKey(key), "containsKey mismatch step=" + step);

            if (step % 250 == 0) {
                snapshots.add(new SnapshotPair(ref.clone(), dut.snapshot()));
            }
        }

        // All historical snapshots must remain bit-identical after further mutations on live map.
        for (int s = 0; s < snapshots.size(); s++) {
            SnapshotPair pair = snapshots.get(s);
            assertEquals(pair.ref.size(), pair.dut.size(), "snapshot size mismatch idx=" + s);
            for (var entry : pair.ref.long2ObjectEntrySet()) {
                DataLayer dutLayer = pair.dut.get(entry.getLongKey());
                assertNotNull(dutLayer, "missing snapshot entry idx=" + s);
                assertArrayEquals(entry.getValue().getData(), dutLayer.getData(), "snapshot data mismatch idx=" + s);
            }
        }
    }

    @Test
    void persistentTopSectionsMapMatchesFastutilAndDefaultValue() {
        Long2IntOpenHashMap ref = new Long2IntOpenHashMap();
        ref.defaultReturnValue(Integer.MAX_VALUE);
        PersistentTopSectionsMap dut = new PersistentTopSectionsMap(Integer.MAX_VALUE);
        Random rng = new Random(0xBEEFL);

        List<TopSnapshotPair> snapshots = new ArrayList<>();
        int lowestY = Integer.MAX_VALUE;

        for (int step = 0; step < 4000; step++) {
            long col = (step % 53 == 0) ? 0L : SectionPos.getZeroNode(rng.nextInt(48) - 24, rng.nextInt(48) - 24);
            int y = rng.nextInt(30) - 5;
            if (y < lowestY) {
                lowestY = y;
                ref.defaultReturnValue(lowestY);
                dut.defaultReturnValue(lowestY);
            }

            int op = rng.nextInt(10);
            if (op < 6) {
                assertEquals(ref.put(col, y), dut.put(col, y), "top put mismatch step=" + step);
            } else {
                assertEquals(ref.remove(col), dut.remove(col), "top remove mismatch step=" + step);
            }
            assertEquals(ref.get(col), dut.get(col), "top get mismatch step=" + step);

            if (step % 300 == 0) {
                snapshots.add(new TopSnapshotPair(ref.clone(), dut.snapshot()));
            }
        }

        for (TopSnapshotPair pair : snapshots) {
            for (var entry : pair.ref.long2IntEntrySet()) {
                assertEquals(entry.getIntValue(), pair.dut.get(entry.getLongKey()));
            }
            assertEquals(pair.ref.defaultReturnValue(), pair.dut.defaultReturnValue());
            assertEquals(pair.ref.defaultReturnValue(), pair.dut.get(SectionPos.getZeroNode(9999, 9999)));
        }
    }

    @Test
    void concurrentSnapshotReadersObserveZeroTornEntries() throws Exception {
        PersistentLightSectionMap writerMap = new PersistentLightSectionMap();
        AtomicReference<PersistentLightSectionMap> published = new AtomicReference<>(writerMap.snapshot());
        CountDownLatch stop = new CountDownLatch(1);
        AtomicReference<Throwable> error = new AtomicReference<>();

        int readerThreads = 4;
        List<Thread> readers = new ArrayList<>();
        for (int t = 0; t < readerThreads; t++) {
            Thread reader = new Thread(() -> {
                try {
                    while (stop.getCount() > 0) {
                        PersistentLightSectionMap snap = published.get();
                        for (int x = -8; x < 8; x++) {
                            for (int z = -8; z < 8; z++) {
                                long key = SectionPos.asLong(x, 0, z);
                                DataLayer layer = snap.get(key);
                                if (layer != null && layer.get(0, 0, 0) < 0) {
                                    throw new AssertionError("Corrupt DataLayer observed");
                                }
                            }
                        }
                    }
                } catch (Throwable ex) {
                    error.compareAndSet(null, ex);
                }
            }, "light-reader-" + t);
            reader.start();
            readers.add(reader);
        }

        Random rng = new Random(0xCAFEBABEL);
        for (int iter = 0; iter < 1200; iter++) {
            for (int k = 0; k < 20; k++) {
                long key = SectionPos.asLong(rng.nextInt(16) - 8, 0, rng.nextInt(16) - 8);
                if (rng.nextBoolean()) {
                    writerMap.put(key, new DataLayer(iter & 15));
                } else {
                    writerMap.remove(key);
                }
            }
            if ((iter & 3) == 0) {
                published.set(writerMap.snapshot());
            }
        }
        stop.countDown();
        for (Thread r : readers) {
            r.join(5000);
        }
        assertNull(error.get());
    }

    private record SnapshotPair(Long2ObjectOpenHashMap<DataLayer> ref, PersistentLightSectionMap dut) {}

    private record TopSnapshotPair(Long2IntOpenHashMap ref, PersistentTopSectionsMap dut) {}
}
