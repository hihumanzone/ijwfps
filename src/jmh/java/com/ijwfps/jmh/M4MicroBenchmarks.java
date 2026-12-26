package com.ijwfps.jmh;

import com.ijwfps.core.io.DirectChunkSectionNbt;
import com.ijwfps.core.server.EntityDistanceSort;
import com.ijwfps.core.server.PathTypeBitmask;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Strategy;
import net.minecraft.world.level.pathfinder.PathType;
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
 * S0 microbenchmarks for Milestone M4 server, AI, lighting, and chunk-serialization optimizations:
 * <ul>
 *   <li>RFC-022: {@code NearestItemSensor} TimSort+Stream vs single-pass O(N) min scan
 *   <li>RFC-025: {@link PathTypeBitmask} vs vanilla {@link EnumSet} resolution
 *   <li>RFC-026: {@link EntityDistanceSort} Schwartzian sort vs {@code TimSort}
 *   <li>RFC-031: {@link DirectChunkSectionNbt} vs vanilla DFU {@code Codec} section encode
 * </ul>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 2, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Measurement(iterations = 3, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Fork(1)
@State(Scope.Benchmark)
public class M4MicroBenchmarks {
    private record BenchItem(double x, double y, double z, boolean wanted, boolean los) {
        double distSq(double ox, double oy, double oz) {
            double dx = this.x - ox;
            double dy = this.y - oy;
            double dz = this.z - oz;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    // RFC-022
    private List<BenchItem> rfc022Source;
    private List<BenchItem> rfc022Scratch;

    // RFC-025
    private float[] malusTable;
    private PathType[][] mobCellTypes;

    // RFC-026
    private List<BenchItem> rfc026Source;
    private List<BenchItem> rfc026Scratch;
    private double[] rfc026Keys;

    // RFC-031
    private Strategy<BlockState> blockStrategy;
    private Codec<PalettedContainer<BlockState>> vanillaSectionCodec;
    private PalettedContainer<BlockState> sampleSection;
    private PalettedContainer<BlockState> uniformSection;

    @Setup(Level.Trial)
    public void setup() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();

        SplittableRandom rng = new SplittableRandom(20261225L);

        // RFC-022: 64 dropped items around a villager
        this.rfc022Source = new ArrayList<>(64);
        for (int i = 0; i < 64; i++) {
            this.rfc022Source.add(new BenchItem(
                    rng.nextDouble(-32.0, 32.0),
                    rng.nextDouble(-16.0, 16.0),
                    rng.nextDouble(-32.0, 32.0),
                    rng.nextInt(4) == 0,
                    rng.nextInt(3) != 0));
        }
        this.rfc022Scratch = new ArrayList<>(this.rfc022Source);

        // RFC-025: 32 sample 1x2x1 and 2x2x2 mob cell sets
        PathType[] all = PathType.values();
        this.malusTable = new float[all.length];
        for (int i = 0; i < all.length; i++) {
            this.malusTable[i] = all[i].getMalus();
        }
        this.mobCellTypes = new PathType[32][];
        for (int i = 0; i < 32; i++) {
            this.mobCellTypes[i] = (i & 3) == 0
                    ? new PathType[] {PathType.WALKABLE, PathType.OPEN, PathType.WATER, PathType.WALKABLE}
                    : new PathType[] {PathType.WALKABLE, PathType.OPEN};
        }

        // RFC-026: 48 nearby living entities
        this.rfc026Source = new ArrayList<>(48);
        this.rfc026Keys = new double[48];
        for (int i = 0; i < 48; i++) {
            BenchItem it = new BenchItem(
                    rng.nextDouble(-24.0, 24.0), rng.nextDouble(-8.0, 8.0), rng.nextDouble(-24.0, 24.0), true, true);
            this.rfc026Source.add(it);
            this.rfc026Keys[i] = it.distSq(0.0, 0.0, 0.0);
        }
        this.rfc026Scratch = new ArrayList<>(this.rfc026Source);

        // RFC-031: realistic 20-state section (mixed default StringTag + non-default CompoundTag)
        this.blockStrategy = Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY);
        this.vanillaSectionCodec =
                PalettedContainer.codecRW(BlockState.CODEC, this.blockStrategy, Blocks.AIR.defaultBlockState());
        this.sampleSection = new PalettedContainer<>(Blocks.AIR.defaultBlockState(), this.blockStrategy);
        BlockState[] paletteStates = {
            Blocks.AIR.defaultBlockState(),
            Blocks.STONE.defaultBlockState(),
            Blocks.DIRT.defaultBlockState(),
            Blocks.GRASS_BLOCK.defaultBlockState(),
            Blocks.OAK_LOG.defaultBlockState(),
            Blocks.OAK_PLANKS.defaultBlockState(),
            Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH),
            Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH),
            Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST),
            Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST),
            Blocks.COBBLESTONE.defaultBlockState(),
            Blocks.DEEPSLATE.defaultBlockState(),
            Blocks.COAL_ORE.defaultBlockState(),
            Blocks.IRON_ORE.defaultBlockState(),
            Blocks.TORCH.defaultBlockState(),
            Blocks.WATER.defaultBlockState(),
            Blocks.SAND.defaultBlockState(),
            Blocks.GRAVEL.defaultBlockState(),
            Blocks.GLASS.defaultBlockState(),
            Blocks.OAK_LEAVES.defaultBlockState()
        };
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    this.sampleSection.set(x, y, z, paletteStates[(x + y * 3 + z * 7) % paletteStates.length]);
                }
            }
        }
        this.uniformSection = new PalettedContainer<>(Blocks.STONE.defaultBlockState(), this.blockStrategy);
        // Warm cache once (mirrors steady-state autosave)
        DirectChunkSectionNbt.encodeBlockStates(this.sampleSection, this.blockStrategy);
        DirectChunkSectionNbt.encodeBlockStates(this.uniformSection, this.blockStrategy);
    }

    @Benchmark
    public BenchItem rfc022_vanilla_timSortStream() {
        List<BenchItem> list = this.rfc022Scratch;
        for (int i = 0; i < 64; i++) {
            list.set(i, this.rfc022Source.get(i));
        }
        list.sort(Comparator.comparingDouble(it -> it.distSq(0.0, 0.0, 0.0)));
        return list.stream()
                .filter(BenchItem::wanted)
                .filter(it -> it.distSq(0.0, 0.0, 0.0) < 1024.0)
                .filter(BenchItem::los)
                .findFirst()
                .orElse(null);
    }

    @Benchmark
    public BenchItem rfc022_ijwfps_singlePassMinScan() {
        List<BenchItem> list = this.rfc022Source;
        BenchItem best = null;
        double bestDistSq = 1024.0;
        for (int i = 0; i < 64; i++) {
            BenchItem it = list.get(i);
            double d = it.distSq(0.0, 0.0, 0.0);
            if (!(d < bestDistSq)) {
                continue;
            }
            if (it.wanted && it.los) {
                best = it;
                bestDistSq = d;
            }
        }
        return best;
    }

    @Benchmark
    public int rfc025_vanilla_enumSetMobBB() {
        int acc = 0;
        for (int s = 0; s < 32; s++) {
            PathType[] cells = this.mobCellTypes[s];
            EnumSet<PathType> set = EnumSet.noneOf(PathType.class);
            for (PathType pt : cells) {
                set.add(pt);
            }
            PathType best = PathType.BLOCKED;
            float bestMalus = this.malusTable[best.ordinal()];
            for (PathType pt : set) {
                float m = this.malusTable[pt.ordinal()];
                if (m < 0.0F) {
                    best = pt;
                    break;
                }
                if (m >= bestMalus) {
                    bestMalus = m;
                    best = pt;
                }
            }
            acc += best.ordinal();
        }
        return acc;
    }

    @Benchmark
    public int rfc025_ijwfps_bitmaskMobBB() {
        int acc = 0;
        for (int s = 0; s < 32; s++) {
            PathType[] cells = this.mobCellTypes[s];
            int mask = 0;
            for (PathType pt : cells) {
                mask |= (1 << pt.ordinal());
            }
            acc += PathTypeBitmask.resolveFromTable(mask, this.malusTable, cells[0], 1)
                    .ordinal();
        }
        return acc;
    }

    @Benchmark
    public BenchItem rfc026_vanilla_timSort48() {
        List<BenchItem> list = this.rfc026Scratch;
        for (int i = 0; i < 48; i++) {
            list.set(i, this.rfc026Source.get(i));
        }
        list.sort(Comparator.comparingDouble(it -> it.distSq(0.0, 0.0, 0.0)));
        return list.get(0);
    }

    @Benchmark
    public BenchItem rfc026_ijwfps_schwartzianSort48() {
        List<BenchItem> list = this.rfc026Scratch;
        double[] keys = this.rfc026Keys;
        for (int i = 0; i < 48; i++) {
            BenchItem it = this.rfc026Source.get(i);
            list.set(i, it);
            keys[i] = it.distSq(0.0, 0.0, 0.0);
        }
        EntityDistanceSort.sortByPrecomputedKeys(list, keys);
        return list.get(0);
    }

    @Benchmark
    public CompoundTag rfc031_vanilla_uniformSectionWrite() {
        return (CompoundTag) this.vanillaSectionCodec
                .encodeStart(NbtOps.INSTANCE, this.uniformSection)
                .getOrThrow();
    }

    @Benchmark
    public CompoundTag rfc031_ijwfps_uniformSectionWrite() {
        return DirectChunkSectionNbt.encodeBlockStates(this.uniformSection, this.blockStrategy);
    }

    @Benchmark
    public CompoundTag rfc031_vanilla_codecSectionWrite() {
        return (CompoundTag) this.vanillaSectionCodec
                .encodeStart(NbtOps.INSTANCE, this.sampleSection)
                .getOrThrow();
    }

    @Benchmark
    public CompoundTag rfc031_ijwfps_directSectionWrite() {
        return DirectChunkSectionNbt.encodeBlockStates(this.sampleSection, this.blockStrategy);
    }
}
