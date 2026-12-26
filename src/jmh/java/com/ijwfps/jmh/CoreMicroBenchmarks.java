package com.ijwfps.jmh;

import com.ijwfps.core.collections.IjwfpsSmallTagMap;
import com.ijwfps.core.math.XoroshiroFastMath;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.infra.Blackhole;

/**
 * Stage-S0 OpenJDK JMH microbenchmark scaffold (run via {@code ./gradlew jmh -PjmhInclude=...}).
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@State(Scope.Thread)
public class CoreMicroBenchmarks {
    private static final int TRACE_LEN = 256;

    private final int[] xs = new int[TRACE_LEN];
    private final int[] ys = new int[TRACE_LEN];
    private final int[] zs = new int[TRACE_LEN];
    private XoroshiroRandomSource.XoroshiroPositionalRandomFactory factory;
    private long seedLo;
    private long seedHi;
    private int idx;
    private Tag tagA;
    private Tag tagB;

    @Setup
    public void setup() {
        this.seedLo = 0x517CC1B727220A95L;
        this.seedHi = 0x9E3779B97F4A7C15L;
        this.factory = new XoroshiroRandomSource.XoroshiroPositionalRandomFactory(this.seedLo, this.seedHi);
        for (int i = 0; i < TRACE_LEN; i++) {
            this.xs[i] = i * 17 - 1024;
            this.ys[i] = (i & 127) - 64;
            this.zs[i] = i * 31 + 512;
        }
        this.tagA = IntTag.valueOf(1);
        this.tagB = IntTag.valueOf(2);
    }

    @Benchmark
    public float xoroshiroVanilla() {
        int i = (this.idx++) & (TRACE_LEN - 1);
        return this.factory.at(this.xs[i], this.ys[i], this.zs[i]).nextFloat();
    }

    @Benchmark
    public float xoroshiroFastMath() {
        int i = (this.idx++) & (TRACE_LEN - 1);
        return XoroshiroFastMath.nextFloatAt(this.seedLo, this.seedHi, this.xs[i], this.ys[i], this.zs[i]);
    }

    @Benchmark
    public void smallMapTwoEntriesVanilla(Blackhole bh) {
        Map<String, Tag> m = new Object2ObjectOpenHashMap<>();
        m.put("id", this.tagA);
        m.put("lvl", this.tagB);
        bh.consume(m.get("lvl"));
        bh.consume(m);
    }

    @Benchmark
    public void smallMapTwoEntriesIjwfps(Blackhole bh) {
        Map<String, Tag> m = new IjwfpsSmallTagMap();
        m.put("id", this.tagA);
        m.put("lvl", this.tagB);
        bh.consume(m.get("lvl"));
        bh.consume(m);
    }
}
