package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.core.io.DirectChunkSectionNbt;
import com.ijwfps.core.server.EntityDistanceSort;
import com.ijwfps.core.server.PathTypeBitmask;
import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Strategy;
import net.minecraft.world.level.pathfinder.AmphibiousNodeEvaluator;
import net.minecraft.world.level.pathfinder.FlyNodeEvaluator;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * S0 offline differential and property tests for Milestone M4 (RFC-022..RFC-031).
 */
final class M4FeaturesParityTest {
    private static final PathType[] ALL_PATH_TYPES = PathType.values();

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    // -------------------------------------------------------------------------
    // RFC-022: NearestItemSensor O(N) min-scan exact parity (including ties & NaN)
    // -------------------------------------------------------------------------
    @Property(tries = 1_000)
    void rfc022SinglePassMinScanMatchesVanillaTimSortFindFirst(
            @ForAll long seed, @ForAll @IntRange(min = 0, max = 64) int count) {
        SplittableRandom rng = new SplittableRandom(seed);
        record FakeItem(int id, double distSq, boolean wanted, boolean los) {}

        List<FakeItem> items = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            // Note: real Entity.distanceToSqr = dx*dx + dy*dy + dz*dz is always >= +0.0 (never -0.0) or NaN.
            double d = switch (rng.nextInt(11)) {
                case 0 -> 1024.0; // exact boundary (must be rejected: closerThan is strict <)
                case 1 -> 1023.999999;
                case 2 -> 1024.000001;
                case 3 -> 0.0;
                case 4 -> 25.0; // deliberate tie bucket
                case 5 -> 100.0; // deliberate tie bucket
                case 6 -> Double.NaN;
                default -> {
                    double dx = rng.nextDouble(-36.0, 36.0);
                    double dy = rng.nextDouble(-18.0, 18.0);
                    double dz = rng.nextDouble(-36.0, 36.0);
                    yield dx * dx + dy * dy + dz * dz;
                }
            };
            items.add(new FakeItem(i, d, rng.nextInt(3) == 0, rng.nextInt(2) == 0));
        }

        // Vanilla reference: stable TimSort + filter(wanted) + filter(closerThan 32) + filter(los) + findFirst
        List<FakeItem> sorted = new ArrayList<>(items);
        sorted.sort(Comparator.comparingDouble(FakeItem::distSq));
        Optional<FakeItem> vanilla = sorted.stream()
                .filter(FakeItem::wanted)
                .filter(it -> it.distSq < 1024.0)
                .filter(FakeItem::los)
                .findFirst();

        // IJWFPS single-pass O(N) scan
        FakeItem best = null;
        double bestDistSq = 32.0 * 32.0;
        for (int i = 0; i < items.size(); i++) {
            FakeItem it = items.get(i);
            double distSq = it.distSq;
            if (!(distSq < bestDistSq)) {
                continue;
            }
            if (it.wanted && it.los) {
                best = it;
                bestDistSq = distSq;
            }
        }

        assertEquals(vanilla.orElse(null), best, "Single-pass min scan must match vanilla TimSort+findFirst");
    }

    // -------------------------------------------------------------------------
    // RFC-024: Entity.isOnFire() truth-table equivalence
    // -------------------------------------------------------------------------
    @Test
    void rfc024IsOnFireTruthTableMatchesVanilla() {
        int[] ticks = {-1, 0, 1, 20};
        for (int t : ticks) {
            for (boolean client : new boolean[] {false, true}) {
                for (boolean sharedFlag0 : new boolean[] {false, true}) {
                    for (boolean immune : new boolean[] {false, true}) {
                        boolean vanilla = !immune && (t > 0 || (client && sharedFlag0));
                        boolean fast = !(t <= 0 && (!client || !sharedFlag0)) && !immune;
                        assertEquals(vanilla, fast);
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // RFC-025: PathTypeBitmask exact parity vs vanilla EnumSet + subclass guard
    // -------------------------------------------------------------------------
    private static final class CustomMobBBWalkEvaluator extends WalkNodeEvaluator {
        @Override
        public Set<PathType> getPathTypeWithinMobBB(PathfindingContext ctx, int x, int y, int z) {
            return EnumSet.of(PathType.OPEN);
        }
    }

    @Test
    void rfc025PathTypeBitmaskMetadataAndSubclassGuards() {
        assertTrue(PathTypeBitmask.FITS_32, "MC 26.4 PathType count must fit in 32-bit int mask");
        assertTrue(PathTypeBitmask.usesVanillaMobBB(WalkNodeEvaluator.class));
        assertTrue(PathTypeBitmask.usesVanillaMobBB(AmphibiousNodeEvaluator.class));
        assertTrue(PathTypeBitmask.usesVanillaMobBB(FlyNodeEvaluator.class));
        assertFalse(PathTypeBitmask.usesVanillaMobBB(CustomMobBBWalkEvaluator.class));
    }

    @Property(tries = 1_000)
    void rfc025PathTypeBitmaskMatchesVanillaEnumSet(
            @ForAll long seed, @ForAll @IntRange(min = 1, max = 3) int entityWidth) {
        SplittableRandom rng = new SplittableRandom(seed);
        float[] malusTable = new float[ALL_PATH_TYPES.length];
        for (int i = 0; i < malusTable.length; i++) {
            malusTable[i] = switch (rng.nextInt(8)) {
                case 0 -> -1.0F;
                case 1 -> 0.0F;
                case 2 -> 4.0F;
                case 3 -> 8.0F;
                case 4 -> 16.0F;
                default -> ALL_PATH_TYPES[i].getMalus();
            };
        }

        EnumSet<PathType> set = EnumSet.noneOf(PathType.class);
        int mask = 0;
        int samples = 1 + rng.nextInt(8);
        for (int i = 0; i < samples; i++) {
            PathType pt = ALL_PATH_TYPES[rng.nextInt(ALL_PATH_TYPES.length)];
            set.add(pt);
            mask |= (1 << pt.ordinal());
        }
        PathType rawOrigin = ALL_PATH_TYPES[rng.nextInt(ALL_PATH_TYPES.length)];

        // Vanilla getPathTypeOfMob logic
        PathType vanilla;
        if (set.size() == 1) {
            vanilla = set.iterator().next();
        } else if (set.contains(PathType.FENCE)) {
            vanilla = PathType.FENCE;
        } else if (set.contains(PathType.UNPASSABLE_RAIL)) {
            vanilla = PathType.UNPASSABLE_RAIL;
        } else {
            PathType best = PathType.BLOCKED;
            float bestMalus = malusTable[best.ordinal()];
            PathType earlyNeg = null;
            for (PathType pt : set) {
                float m = malusTable[pt.ordinal()];
                if (m < 0.0F) {
                    earlyNeg = pt;
                    break;
                }
                if (m >= bestMalus) {
                    bestMalus = m;
                    best = pt;
                }
            }
            if (earlyNeg != null) {
                vanilla = earlyNeg;
            } else if (entityWidth > 1) {
                boolean originBetter = malusTable[rawOrigin.ordinal()] < bestMalus;
                boolean dangerBetter = malusTable[PathType.BIG_MOBS_CLOSE_TO_DANGER.ordinal()] < bestMalus;
                vanilla = (originBetter && dangerBetter) ? PathType.BIG_MOBS_CLOSE_TO_DANGER : best;
            } else if (rawOrigin == PathType.OPEN && best != PathType.OPEN && bestMalus == 0.0F) {
                vanilla = PathType.OPEN;
            } else {
                vanilla = best;
            }
        }

        PathType fast = PathTypeBitmask.resolveFromTable(mask, malusTable, rawOrigin, entityWidth);
        assertEquals(vanilla, fast);
    }

    // -------------------------------------------------------------------------
    // RFC-026: EntityDistanceSort stability and order equivalence vs TimSort
    // -------------------------------------------------------------------------
    @Property(tries = 500)
    void rfc026EntityDistanceSortMatchesStableTimSort(
            @ForAll long seed, @ForAll @IntRange(min = 0, max = 256) int count) {
        SplittableRandom rng = new SplittableRandom(seed);
        record Tagged(int index, double key) {}

        List<Tagged> vanilla = new ArrayList<>(count);
        List<Tagged> fast = new ArrayList<>(count);
        double[] keys = new double[count];
        for (int i = 0; i < count; i++) {
            double k = switch (rng.nextInt(10)) {
                case 0 -> 0.0;
                case 1 -> -0.0;
                case 2 -> 42.0; // tie bucket
                case 3 -> 100.0; // tie bucket
                case 4 -> Double.NaN;
                default -> rng.nextDouble(0.0, 500.0);
            };
            Tagged item = new Tagged(i, k);
            vanilla.add(item);
            fast.add(item);
            keys[i] = k;
        }

        vanilla.sort(Comparator.comparingDouble(Tagged::key));
        EntityDistanceSort.sortByPrecomputedKeys(fast, keys);
        assertEquals(vanilla, fast, "Schwartzian sort must preserve exact TimSort order including ties and NaN");
    }

    // -------------------------------------------------------------------------
    // RFC-028: Interior & border sectionsAffectedByLightUpdates parity
    // -------------------------------------------------------------------------
    @Property(tries = 1_000)
    void rfc028BorderAffectedSectionsMatchAroundAndAtBlockPos(
            @ForAll @IntRange(min = -1024, max = 1024) int bx,
            @ForAll @IntRange(min = -64, max = 319) int by,
            @ForAll @IntRange(min = -1024, max = 1024) int bz) {
        long blockPos = BlockPos.asLong(bx, by, bz);
        LongOpenHashSet vanilla = new LongOpenHashSet();
        SectionPos.aroundAndAtBlockPos(blockPos, vanilla::add);

        long sectionPos = SectionPos.blockToSection(blockPos);
        int lx = SectionPos.sectionRelative(bx);
        int ly = SectionPos.sectionRelative(by);
        int lz = SectionPos.sectionRelative(bz);
        LongOpenHashSet fast = new LongOpenHashSet();
        if (lx > 0 && lx < 15 && ly > 0 && ly < 15 && lz > 0 && lz < 15) {
            fast.add(sectionPos);
        } else {
            int sx = SectionPos.x(sectionPos);
            int sy = SectionPos.y(sectionPos);
            int sz = SectionPos.z(sectionPos);
            for (int dy = (ly == 0 ? -1 : 0); dy <= (ly == 15 ? 1 : 0); dy++) {
                for (int dz = (lz == 0 ? -1 : 0); dz <= (lz == 15 ? 1 : 0); dz++) {
                    for (int dx = (lx == 0 ? -1 : 0); dx <= (lx == 15 ? 1 : 0); dx++) {
                        fast.add(SectionPos.asLong(sx + dx, sy + dy, sz + dz));
                    }
                }
            }
        }
        assertEquals(vanilla, fast);
    }

    // -------------------------------------------------------------------------
    // RFC-031: DirectChunkSectionNbt byte-for-byte parity vs vanilla DFU Codec
    // -------------------------------------------------------------------------
    @Test
    void rfc031DirectBlockStateNbtMatchesVanillaCodecByteForByte() throws IOException {
        Strategy<BlockState> strategy = Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY);
        Codec<PalettedContainer<BlockState>> vanillaCodec =
                PalettedContainer.codecRW(BlockState.CODEC, strategy, Blocks.AIR.defaultBlockState());

        // 1. Exhaustively verify EVERY registered vanilla BlockState tag
        int totalStates = Block.BLOCK_STATE_REGISTRY.size();
        assertTrue(totalStates > 10_000, "Expected full vanilla BlockState registry");
        for (int id = 0; id < totalStates; id++) {
            BlockState state = Block.BLOCK_STATE_REGISTRY.byId(id);
            assertNotNull(state);
            Tag vanillaTag =
                    BlockState.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow();
            Tag directTag = DirectChunkSectionNbt.getBlockStateTag(state);
            assertEquals(vanillaTag, directTag, "Tag mismatch for state id=" + id + " " + state);
            // Second lookup hits cache with exact identity
            assertSame(directTag, DirectChunkSectionNbt.getBlockStateTag(state));
        }

        // 2. Single-value uniform section (no "data" LongArrayTag)
        PalettedContainer<BlockState> uniform = new PalettedContainer<>(Blocks.STONE.defaultBlockState(), strategy);
        assertByteIdenticalNbt(
                (CompoundTag) vanillaCodec.encodeStart(NbtOps.INSTANCE, uniform).getOrThrow(),
                DirectChunkSectionNbt.encodeBlockStates(uniform, strategy),
                "uniform block section");

        // 3. Mixed 4-bit linear section containing BOTH default (StringTag) and non-default (CompoundTag) states
        PalettedContainer<BlockState> mixedLinear = new PalettedContainer<>(Blocks.AIR.defaultBlockState(), strategy);
        BlockState stairsNorth = Blocks.OAK_STAIRS
                .defaultBlockState()
                .setValue(StairBlock.FACING, Direction.NORTH)
                .setValue(StairBlock.WATERLOGGED, true);
        BlockState stairsEast = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST);
        mixedLinear.set(0, 0, 0, Blocks.STONE.defaultBlockState());
        mixedLinear.set(1, 0, 0, Blocks.DIRT.defaultBlockState());
        mixedLinear.set(2, 0, 0, stairsNorth);
        mixedLinear.set(3, 0, 0, stairsEast);
        mixedLinear.set(4, 1, 2, Blocks.WATER.defaultBlockState());
        assertByteIdenticalNbt(
                (CompoundTag)
                        vanillaCodec.encodeStart(NbtOps.INSTANCE, mixedLinear).getOrThrow(),
                DirectChunkSectionNbt.encodeBlockStates(mixedLinear, strategy),
                "mixed heterogeneous linear section");

        // 4. 5-bit HashMap section (>16 distinct states)
        PalettedContainer<BlockState> dense = new PalettedContainer<>(Blocks.AIR.defaultBlockState(), strategy);
        for (int i = 0; i < 32; i++) {
            BlockState st = Block.BLOCK_STATE_REGISTRY.byId(Math.min(i * 100, totalStates - 1));
            assertNotNull(st);
            dense.set(i & 15, (i >> 4) & 15, 0, st);
        }
        assertByteIdenticalNbt(
                (CompoundTag) vanillaCodec.encodeStart(NbtOps.INSTANCE, dense).getOrThrow(),
                DirectChunkSectionNbt.encodeBlockStates(dense, strategy),
                "5-bit hashmap block section");
    }

    @Test
    void rfc031DirectBiomeTagCachingMatchesResourceKeyIdentifier() {
        Holder<Biome> direct = Holder.direct(null);
        assertEquals(
                null, DirectChunkSectionNbt.getBiomeTag(direct), "Direct/unregistered biome must trigger fallback");

        ResourceKey<Biome> plainsKey = Biomes.PLAINS;
        Holder<Biome> ref = Holder.Reference.createStandAlone(null, plainsKey);
        var tag = DirectChunkSectionNbt.getBiomeTag(ref);
        assertNotNull(tag);
        assertEquals("minecraft:plains", tag.asString().orElseThrow());
        assertSame(tag, DirectChunkSectionNbt.getBiomeTag(ref));

        ResourceKey<Biome> customKey = ResourceKey.create(Registries.BIOME, Identifier.parse("testmod:crystal_caves"));
        Holder<Biome> customRef = Holder.Reference.createStandAlone(null, customKey);
        assertEquals(
                "testmod:crystal_caves",
                DirectChunkSectionNbt.getBiomeTag(customRef).asString().orElseThrow());
    }

    private static void assertByteIdenticalNbt(CompoundTag expected, CompoundTag actual, String label)
            throws IOException {
        assertNotNull(actual, label + " direct NBT returned null");
        assertEquals(expected, actual, label + " CompoundTag equals mismatch");
        byte[] expectedBytes = serializeTag(expected);
        byte[] actualBytes = serializeTag(actual);
        assertArrayEquals(expectedBytes, actualBytes, label + " NbtIo serialized bytes mismatch");
    }

    private static byte[] serializeTag(CompoundTag tag) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (DataOutputStream dos = new DataOutputStream(baos)) {
            NbtIo.write(tag, dos);
        }
        return baos.toByteArray();
    }
}
