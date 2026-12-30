package com.ijwfps.jmh;

import com.ijwfps.core.server.EntityDistanceSort;
import com.ijwfps.core.v5.PagedCowLongMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import net.minecraft.core.SectionPos;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * S0 Cold-Heap JMH microbenchmarks for Milestone M2 ({@code V5-RFC-003}, {@code V5-RFC-005}) —
 * executed under BOTH {@code ZGC_OFFICIAL} and {@code G1_LEGACY}.
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(value = 1)
public class M2MicroBenchmarks {

    @State(Scope.Thread)
    public static class LightSwapState {
        static final int SECTION_COUNT = 12_800; // Matches RD 12 live W7_flight / W2_entities N=12,500-13,200
        long[] allKeys;
        long[] deltaKeys;
        Object[] payloads;
        Long2ObjectOpenHashMap<Object> fastutilMap;
        PagedCowLongMap<Object> pagedMap;
        int cursor;

        @Setup(Level.Trial)
        public void setup() {
            Random rng = new Random(0x5A17L);
            allKeys = new long[SECTION_COUNT];
            payloads = new Object[64];
            for (int i = 0; i < payloads.length; i++) {
                payloads[i] = new byte[2048];
            }
            fastutilMap = new Long2ObjectOpenHashMap<>(SECTION_COUNT);
            pagedMap = new PagedCowLongMap<>();
            int idx = 0;
            for (int sx = -12; sx <= 12 && idx < SECTION_COUNT; sx++) {
                for (int sz = -12; sz <= 12 && idx < SECTION_COUNT; sz++) {
                    for (int sy = -4; sy <= 19 && idx < SECTION_COUNT; sy++) {
                        long k = SectionPos.asLong(sx, sy, sz);
                        allKeys[idx] = k;
                        Object p = payloads[idx & 63];
                        fastutilMap.put(k, p);
                        pagedMap.put(k, p);
                        idx++;
                    }
                }
            }
            deltaKeys = new long[16];
            for (int i = 0; i < 16; i++) {
                deltaKeys[i] = allKeys[rng.nextInt(SECTION_COUNT)];
            }
        }
    }

    @Benchmark
    public Object rfc003_baseline_fastutilClone10Updates(LightSwapState s) {
        int c = s.cursor++;
        Object p = s.payloads[c & 63];
        for (int i = 0; i < 10; i++) {
            s.fastutilMap.put(s.deltaKeys[(c + i) & 15], p);
        }
        return s.fastutilMap.clone();
    }

    @Benchmark
    public Object rfc003_pagedCowSnapshot10Updates(LightSwapState s) {
        int c = s.cursor++;
        Object p = s.payloads[c & 63];
        for (int i = 0; i < 10; i++) {
            s.pagedMap.put(s.deltaKeys[(c + i) & 15], p);
        }
        return s.pagedMap.snapshot();
    }

    @Benchmark
    public long rfc003_baseline_fastutilRead64(LightSwapState s) {
        long sum = 0;
        int base = (s.cursor += 64) & 4095;
        for (int i = 0; i < 64; i++) {
            Object v = s.fastutilMap.get(s.allKeys[base + i]);
            if (v != null) sum++;
        }
        return sum;
    }

    @Benchmark
    public long rfc003_pagedCowRead64(LightSwapState s) {
        long sum = 0;
        int base = (s.cursor += 64) & 4095;
        for (int i = 0; i < 64; i++) {
            Object v = s.pagedMap.get(s.allKeys[base + i]);
            if (v != null) sum++;
        }
        return sum;
    }

    @State(Scope.Thread)
    public static class SortState {
        static final int N = 64;
        Object[] baseItems;
        double[] keys;
        List<Object> workList;
        Object[] legacyObjs = new Object[N];
        double[] legacyDists = new double[N];

        @Setup(Level.Trial)
        public void setup() {
            Random rng = new Random(0xBEEFL);
            baseItems = new Object[N];
            keys = new double[N];
            for (int i = 0; i < N; i++) {
                baseItems[i] = new Object();
                keys[i] = rng.nextDouble() * 1024.0;
            }
            workList = new ArrayList<>(N);
            for (int i = 0; i < N; i++) {
                workList.add(baseItems[i]);
            }
        }
    }

    @Benchmark
    public Object rfc005_primitiveCycleSort64(SortState s) {
        for (int i = 0; i < SortState.N; i++) {
            s.workList.set(i, s.baseItems[i]);
        }
        EntityDistanceSort.sortByPrecomputedKeys(s.workList, s.keys);
        return s.workList.get(0);
    }

    @Benchmark
    public Object rfc005_baseline_oldGenObjectScratchSort64(SortState s) {
        for (int i = 0; i < SortState.N; i++) {
            s.workList.set(i, s.baseItems[i]);
        }
        double[] d = s.legacyDists;
        Object[] o = s.legacyObjs;
        for (int i = 0; i < SortState.N; i++) {
            o[i] = s.workList.get(i);
            d[i] = s.keys[i];
        }
        for (int i = 1; i < SortState.N; i++) {
            double kd = d[i];
            Object ko = o[i];
            int j = i - 1;
            while (j >= 0 && Double.compare(d[j], kd) > 0) {
                d[j + 1] = d[j];
                o[j + 1] = o[j];
                j--;
            }
            d[j + 1] = kd;
            o[j + 1] = ko;
        }
        for (int i = 0; i < SortState.N; i++) {
            s.workList.set(i, o[i]);
            o[i] = null;
        }
        return s.workList.get(0);
    }
}
