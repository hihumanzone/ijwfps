package com.ijwfps.jmh;

import com.ijwfps.bridge.chunk.IjwfpsBitStorageRawAccess;
import com.ijwfps.core.chunk.DirectionalVisGraphSolver;
import com.ijwfps.core.chunk.PalettedSubBoxUnpacker;
import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import net.caffeinemc.mods.sodium.client.render.chunk.occlusion.DirectionalVisGraph;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import net.minecraft.core.IdMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PaletteResize;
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
 * S0 microbenchmarks for Milestone M3 terrain-meshing hot loops:
 * <ul>
 *   <li>RFC-016: inline 36-bit {@code long} VisibilitySet vs {@link BitSet}(36)
 *   <li>RFC-018: {@link PalettedSubBoxUnpacker#unpackRows16} vs per-voxel {@link SimpleBitStorage#get}
 *   <li>RFC-020: {@link DirectionalVisGraphSolver#computeVisibilityBits} vs Sodium {@link DirectionalVisGraph#resolve}
 * </ul>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 2, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Measurement(iterations = 3, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Fork(1)
@State(Scope.Benchmark)
public class M3MicroBenchmarks {
    private static final int[] DIRECTION_SETS = {21, 22, 25, 37};
    private static final int VIS_POOL = 32;

    // RFC-018 state
    private SimpleBitStorage storage4;
    private SimpleBitStorage storage4Sparse;
    private SimpleBitStorage storage6;
    private IjwfpsBitStorageRawAccess locator4;
    private IjwfpsBitStorageRawAccess locator4Sparse;
    private IjwfpsBitStorageRawAccess locator6;
    private String[] entries4;
    private String[] entries4Sparse;
    private String[] entries6;
    private Palette<String> palette4;
    private Palette<String> palette4Sparse;
    private Palette<String> palette6;
    private String[] out4096;

    // RFC-020 state
    private DirectionalVisGraph[] sodiumGraphs;
    private long[][] sectionWords;

    @Setup(Level.Trial)
    public void setup() {
        SplittableRandom rng = new SplittableRandom(20261225L);
        this.entries4 = new String[16];
        this.entries4Sparse = new String[16];
        for (int i = 0; i < 16; i++) {
            this.entries4[i] = "b4_" + i;
            if (i < 8) {
                this.entries4Sparse[i] = "b4s_" + i;
            }
        }
        this.entries6 = new String[64];
        for (int i = 0; i < 64; i++) {
            this.entries6[i] = "b6_" + i;
        }
        this.palette4 = new BenchPalette(this.entries4);
        this.palette4Sparse = new BenchPalette(this.entries4Sparse);
        this.palette6 = new BenchPalette(this.entries6);
        this.storage4 = new SimpleBitStorage(4, 4096);
        this.storage4Sparse = new SimpleBitStorage(4, 4096);
        this.storage6 = new SimpleBitStorage(6, 4096);
        for (int i = 0; i < 4096; i++) {
            this.storage4.set(i, rng.nextInt(16));
            this.storage4Sparse.set(i, rng.nextInt(8));
            this.storage6.set(i, rng.nextInt(64));
        }
        this.locator4 = wrapStorage(this.storage4, 4);
        this.locator4Sparse = wrapStorage(this.storage4Sparse, 4);
        this.locator6 = wrapStorage(this.storage6, 6);
        this.out4096 = new String[4096];

        // Realistic terrain/cave/structure 16x16x16 sections (all 256 <= filled < 4096)
        this.sodiumGraphs = new DirectionalVisGraph[VIS_POOL];
        this.sectionWords = new long[VIS_POOL][64];
        for (int s = 0; s < VIS_POOL; s++) {
            DirectionalVisGraph g = new DirectionalVisGraph();
            long[] w = this.sectionWords[s];
            int kind = s & 3;
            int height = 4 + (s % 9);
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        boolean solid = switch (kind) {
                            case 0 -> y < height || (y == height && rng.nextInt(4) == 0); // Surface terrain
                            case 1 -> rng.nextInt(100) < 75; // Cave / porous rock
                            case 2 -> (y < 4 || x == 7) && rng.nextInt(8) != 0; // Wall + floor base
                            default -> rng.nextInt(100) < 25; // Sparse forest/foliage
                        };
                        if (solid) {
                            int idx = x | (z << 4) | (y << 8);
                            w[idx >>> 6] |= 1L << (idx & 63);
                            g.setOpaque(x, y, z);
                        }
                    }
                }
            }
            this.sodiumGraphs[s] = g;
        }
    }

    @Benchmark
    public int rfc018_baseline_4bit_fullSection() {
        SimpleBitStorage st = this.storage4;
        Palette<String> pal = this.palette4;
        String[] out = this.out4096;
        for (int y = 0; y <= 15; y++) {
            int yBase = y << 8;
            for (int z = 0; z <= 15; z++) {
                int row = yBase | (z << 4);
                for (int x = 0; x <= 15; x++) {
                    int idx = row | x;
                    out[idx] = pal.valueFor(st.get(idx));
                }
            }
        }
        return out[0].length() + out[4095].length();
    }

    @Benchmark
    public int rfc018_ijwfps_4bit_fullSection() {
        PalettedSubBoxUnpacker.unpackRows16(
                this.storage4.getRaw(),
                4,
                15L,
                16,
                this.locator4,
                this.entries4,
                this.palette4,
                this.out4096,
                0,
                0,
                0,
                15,
                15,
                15);
        return this.out4096[0].length() + this.out4096[4095].length();
    }

    @Benchmark
    public int rfc018_ijwfps_4bit_sparse8_fullSection() {
        PalettedSubBoxUnpacker.unpackRows16(
                this.storage4Sparse.getRaw(),
                4,
                15L,
                16,
                this.locator4Sparse,
                this.entries4Sparse,
                this.palette4Sparse,
                this.out4096,
                0,
                0,
                0,
                15,
                15,
                15);
        return this.out4096[0].length() + this.out4096[4095].length();
    }

    @Benchmark
    public int rfc018_baseline_6bit_fullSection() {
        SimpleBitStorage st = this.storage6;
        Palette<String> pal = this.palette6;
        String[] out = this.out4096;
        for (int y = 0; y <= 15; y++) {
            int yBase = y << 8;
            for (int z = 0; z <= 15; z++) {
                int row = yBase | (z << 4);
                for (int x = 0; x <= 15; x++) {
                    int idx = row | x;
                    out[idx] = pal.valueFor(st.get(idx));
                }
            }
        }
        return out[0].length() + out[4095].length();
    }

    @Benchmark
    public int rfc018_ijwfps_6bit_fullSection() {
        PalettedSubBoxUnpacker.unpackRows16(
                this.storage6.getRaw(),
                6,
                63L,
                10,
                this.locator6,
                this.entries6,
                this.palette6,
                this.out4096,
                0,
                0,
                0,
                15,
                15,
                15);
        return this.out4096[0].length() + this.out4096[4095].length();
    }

    @Benchmark
    public int rfc020_baselineSodiumDirectionalVisGraph() {
        int acc = 0;
        for (int s = 0; s < VIS_POOL; s++) {
            VisibilitySet[] sets = this.sodiumGraphs[s].resolve();
            acc += sets.length;
        }
        return acc;
    }

    @Benchmark
    public long rfc020_ijwfpsDirectionalVisGraphSolver() {
        long acc = 0L;
        for (int s = 0; s < VIS_POOL; s++) {
            long[] w = this.sectionWords[s];
            for (int dirSet : DIRECTION_SETS) {
                acc ^= DirectionalVisGraphSolver.computeVisibilityBits(w, dirSet);
            }
        }
        return acc;
    }

    private static IjwfpsBitStorageRawAccess wrapStorage(SimpleBitStorage storage, int bits) {
        long mask = (1L << bits) - 1L;
        int vpl = 64 / bits;
        return new IjwfpsBitStorageRawAccess() {
            @Override
            public long[] ijwfps$rawData() {
                return storage.getRaw();
            }

            @Override
            public int ijwfps$bits() {
                return bits;
            }

            @Override
            public long ijwfps$mask() {
                return mask;
            }

            @Override
            public int ijwfps$valuesPerLong() {
                return vpl;
            }

            @Override
            public int ijwfps$cellIndex(int index) {
                return index / vpl;
            }
        };
    }

    private static final class BenchPalette implements Palette<String> {
        private final String[] entries;

        private BenchPalette(String[] entries) {
            this.entries = entries;
        }

        @Override
        public int idFor(String value, PaletteResize<String> resizeHandler) {
            return 0;
        }

        @Override
        public boolean maybeHas(Predicate<String> predicate) {
            return false;
        }

        @Override
        public String valueFor(int id) {
            return this.entries[id];
        }

        @Override
        public void read(FriendlyByteBuf buffer, IdMap<String> map) {}

        @Override
        public void write(FriendlyByteBuf buffer, IdMap<String> map) {}

        @Override
        public int getSerializedSize(IdMap<String> map) {
            return 0;
        }

        @Override
        public int getSize() {
            return this.entries.length;
        }

        @Override
        public Palette<String> copy() {
            return this;
        }
    }
}
