package com.ijwfps.jmh;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.infra.Blackhole;

/**
 * IJWFPS V5 Phase 0 — Standing Cold/Shuffled-Heap (>L2 Cache) Dual-GC JMH Suite.
 *
 * <p>Deliberately defeats warm-L1 JMH mirages (such as V4 RFC-041's 17.77x mirage) by using a
 * shuffled heap working set exceeding L2 cache and running under BOTH Mojang official ZGC +
 * CompactObjectHeaders ({@code -PjmhGc=zgc}) and third-party G1GC ({@code -PjmhGc=g1}).
 *
 * <p>Covers:
 * <ol>
 *   <li><b>RFC-032 re-eval:</b> Linear palette scan vs. 1-slot MRU (G1 write-barrier vs ZGC load-barrier).</li>
 *   <li><b>RFC-041 re-eval:</b> Direct {@code Long2ObjectOpenHashMap} vs. 2-level chunk-column object indirection.</li>
 *   <li><b>V5 Frontier #2 probe:</b> Object reference graph vs. flat primitive {@code int[]} handle table under ZGC 8B refs.</li>
 * </ol>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@State(Scope.Benchmark)
public class V5ZgcRejectReevalBenchmarks {
    private static final int PALETTE_ARENA = 16_384; // > L2 working set
    private static final int QUERIES = 2_048;

    private Object[][] palettes;
    private Object[] mruKey;
    private int[] mruIdx;
    private int[] queryPaletteIdx;
    private Object[] queryTargets;

    // RFC-041 shuffled working set (>L2)
    private static final int COLUMNS = 4_096;
    private static final int SECTIONS_PER_COL = 24;
    private Long2ObjectOpenHashMap<byte[]> directSectionMap;
    private Long2ObjectOpenHashMap<byte[][]> columnSectionMap;
    private long[] lookupSectionKeys;
    private long[] lookupColKeys;
    private int[] lookupSecOffset;

    // V5 Frontier #2: Reference chain vs flat int[] handles (>L2)
    private static final int GRAPH_NODES = 262_144; // ~12-16 MiB under ZGC

    private static final class RefNode {
        RefNode next;
        int value;
    }

    private RefNode[] refNodes;
    private int[] nextHandle;
    private int[] handleValues;

    @Setup(Level.Trial)
    public void setup() {
        Random rng = new Random(202605L);

        // 1. RFC-032 palettes (8 entries each) with ~25% cache-miss transitions across shuffled arena
        Object[] pool = new Object[16];
        for (int i = 0; i < pool.length; i++) {
            pool[i] = new Object();
        }
        palettes = new Object[PALETTE_ARENA][8];
        mruKey = new Object[PALETTE_ARENA];
        mruIdx = new int[PALETTE_ARENA];
        for (int p = 0; p < PALETTE_ARENA; p++) {
            for (int i = 0; i < 8; i++) {
                palettes[p][i] = pool[(p + i) & 15];
            }
            mruKey[p] = palettes[p][0];
            mruIdx[p] = 0;
        }
        queryPaletteIdx = new int[QUERIES];
        queryTargets = new Object[QUERIES];
        for (int q = 0; q < QUERIES; q++) {
            int p = rng.nextInt(PALETTE_ARENA);
            queryPaletteIdx[q] = p;
            // 75% hit slot 0, 25% miss to slots 1..7 (triggers MRU write on miss!)
            int slot = rng.nextInt(4) == 0 ? (1 + rng.nextInt(7)) : 0;
            queryTargets[q] = palettes[p][slot];
        }

        // 2. RFC-041 shuffled section map (>L2)
        directSectionMap = new Long2ObjectOpenHashMap<>(COLUMNS * SECTIONS_PER_COL);
        columnSectionMap = new Long2ObjectOpenHashMap<>(COLUMNS);
        long[] allColKeys = new long[COLUMNS];
        for (int c = 0; c < COLUMNS; c++) {
            int cx = (c & 63) - 32;
            int cz = (c >> 6) - 32;
            long ck = (((long) cx) << 32) ^ (cz & 0xFFFFFFFFL);
            allColKeys[c] = ck;
            byte[][] colArr = new byte[SECTIONS_PER_COL][];
            for (int sy = 0; sy < SECTIONS_PER_COL; sy++) {
                byte[] layer = new byte[64];
                layer[0] = (byte) (c ^ sy);
                colArr[sy] = layer;
                long sk = (ck * 31L) ^ sy;
                directSectionMap.put(sk, layer);
            }
            columnSectionMap.put(ck, colArr);
        }
        lookupSectionKeys = new long[QUERIES];
        lookupColKeys = new long[QUERIES];
        lookupSecOffset = new int[QUERIES];
        for (int q = 0; q < QUERIES; q++) {
            int c = rng.nextInt(COLUMNS);
            int sy = rng.nextInt(SECTIONS_PER_COL);
            long ck = allColKeys[c];
            lookupColKeys[q] = ck;
            lookupSecOffset[q] = sy;
            lookupSectionKeys[q] = (ck * 31L) ^ sy;
        }

        // 3. Frontier #2: Random-permutation pointer chase vs int[] handle chase
        int[] perm = new int[GRAPH_NODES];
        for (int i = 0; i < GRAPH_NODES; i++) {
            perm[i] = i;
        }
        for (int i = GRAPH_NODES - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            int tmp = perm[i];
            perm[i] = perm[j];
            perm[j] = tmp;
        }
        refNodes = new RefNode[GRAPH_NODES];
        nextHandle = new int[GRAPH_NODES];
        handleValues = new int[GRAPH_NODES];
        for (int i = 0; i < GRAPH_NODES; i++) {
            refNodes[i] = new RefNode();
            refNodes[i].value = i * 3 + 1;
            handleValues[i] = i * 3 + 1;
        }
        for (int i = 0; i < GRAPH_NODES; i++) {
            int u = perm[i];
            int v = perm[(i + 1) % GRAPH_NODES];
            refNodes[u].next = refNodes[v];
            nextHandle[u] = v;
        }
    }

    @Benchmark
    public void rfc032_linearScan(Blackhole bh) {
        int acc = 0;
        for (int q = 0; q < QUERIES; q++) {
            Object[] arr = palettes[queryPaletteIdx[q]];
            Object target = queryTargets[q];
            for (int i = 0; i < arr.length; i++) {
                if (arr[i] == target) {
                    acc += i;
                    break;
                }
            }
        }
        bh.consume(acc);
    }

    @Benchmark
    public void rfc032_mru1Slot(Blackhole bh) {
        int acc = 0;
        for (int q = 0; q < QUERIES; q++) {
            int p = queryPaletteIdx[q];
            Object target = queryTargets[q];
            if (mruKey[p] == target) {
                acc += mruIdx[p];
                continue;
            }
            Object[] arr = palettes[p];
            for (int i = 0; i < arr.length; i++) {
                if (arr[i] == target) {
                    mruKey[p] = target;
                    mruIdx[p] = i;
                    acc += i;
                    break;
                }
            }
        }
        bh.consume(acc);
    }

    @Benchmark
    public void rfc041_directLongMapLookup(Blackhole bh) {
        int acc = 0;
        for (int q = 0; q < QUERIES; q++) {
            byte[] layer = directSectionMap.get(lookupSectionKeys[q]);
            if (layer != null) {
                acc += layer[0];
            }
        }
        bh.consume(acc);
    }

    @Benchmark
    public void rfc041_twoLevelColumnLookup(Blackhole bh) {
        int acc = 0;
        for (int q = 0; q < QUERIES; q++) {
            byte[][] col = columnSectionMap.get(lookupColKeys[q]);
            if (col != null) {
                byte[] layer = col[lookupSecOffset[q]];
                if (layer != null) {
                    acc += layer[0];
                }
            }
        }
        bh.consume(acc);
    }

    @Benchmark
    public void frontier2_refGraphChase(Blackhole bh) {
        RefNode cur = refNodes[0];
        int acc = 0;
        for (int i = 0; i < QUERIES; i++) {
            acc += cur.value;
            cur = cur.next;
        }
        bh.consume(acc);
    }

    @Benchmark
    public void frontier2_intHandleChase(Blackhole bh) {
        int cur = 0;
        int acc = 0;
        int[] next = this.nextHandle;
        int[] vals = this.handleValues;
        for (int i = 0; i < QUERIES; i++) {
            acc += vals[cur];
            cur = next[cur];
        }
        bh.consume(acc);
    }
}
