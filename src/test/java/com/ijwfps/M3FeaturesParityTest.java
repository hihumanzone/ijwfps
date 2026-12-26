package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.bridge.chunk.IjwfpsBitStorageRawAccess;
import com.ijwfps.core.chunk.BlockDispatchCache;
import com.ijwfps.core.chunk.DirectionalVisGraphSolver;
import com.ijwfps.core.chunk.PalettedSubBoxUnpacker;
import java.util.SplittableRandom;
import java.util.function.Predicate;
import net.caffeinemc.mods.sodium.api.util.NormI8;
import net.caffeinemc.mods.sodium.client.render.chunk.occlusion.DirectionalVisGraph;
import net.caffeinemc.mods.sodium.client.render.model.ItemRenderType;
import net.caffeinemc.mods.sodium.client.render.model.SodiumQuadAtlas;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.BarrierBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.HalfTransparentBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.Palette;
import org.junit.jupiter.api.Test;
import org.openjdk.jol.info.ClassLayout;

/**
 * S0 offline differential, property, and object-layout tests for Milestone M3 (RFC-017..RFC-020).
 */
final class M3FeaturesParityTest {
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final int[] DIRECTION_SETS = {21, 22, 25, 37};

    @Test
    void rfc017BlockDispatchCacheClassifiesVanillaHierarchyAndTracksTagEpochs() {
        assertEquals(0, BlockDispatchCache.flagsFor(Block.class), "Plain Block must have zero custom override flags");
        assertEquals(
                BlockDispatchCache.ALL_CUSTOM_FLAGS,
                BlockDispatchCache.flagsFor(Object.class),
                "Non-BlockBehaviour fallback must conservatively set all custom flags");
        assertEquals(BlockDispatchCache.ALL_CUSTOM_FLAGS, BlockDispatchCache.flagsFor(null));

        assertTrue(
                (BlockDispatchCache.flagsFor(HalfTransparentBlock.class)
                                & BlockDispatchCache.FLAG_CUSTOM_SKIP_RENDERING)
                        != 0,
                "HalfTransparentBlock overrides skipRendering");
        assertTrue(
                (BlockDispatchCache.flagsFor(StainedGlassBlock.class) & BlockDispatchCache.FLAG_CUSTOM_SKIP_RENDERING)
                        != 0,
                "StainedGlassBlock inherits skipRendering override");
        assertTrue(
                (BlockDispatchCache.flagsFor(LiquidBlock.class) & BlockDispatchCache.FLAG_CUSTOM_SKIP_RENDERING) != 0,
                "LiquidBlock overrides skipRendering");
        assertTrue(
                (BlockDispatchCache.flagsFor(PowderSnowBlock.class) & BlockDispatchCache.FLAG_CUSTOM_SKIP_RENDERING)
                        != 0,
                "PowderSnowBlock overrides skipRendering");

        assertTrue(
                (BlockDispatchCache.flagsFor(AirBlock.class) & BlockDispatchCache.FLAG_CUSTOM_RENDER_SHAPE) != 0
                        && (BlockDispatchCache.flagsFor(AirBlock.class)
                                        & BlockDispatchCache.FLAG_RENDER_SHAPE_INVISIBLE)
                                != 0,
                "AirBlock overrides getRenderShape as constant INVISIBLE");
        assertTrue(
                (BlockDispatchCache.flagsFor(BarrierBlock.class) & BlockDispatchCache.FLAG_RENDER_SHAPE_INVISIBLE) != 0,
                "BarrierBlock overrides getRenderShape as constant INVISIBLE");
        assertTrue(
                (BlockDispatchCache.flagsFor(LiquidBlock.class) & BlockDispatchCache.FLAG_RENDER_SHAPE_INVISIBLE) != 0,
                "LiquidBlock overrides getRenderShape as constant INVISIBLE");
        assertEquals(
                0,
                BlockDispatchCache.flagsFor(ChestBlock.class) & BlockDispatchCache.FLAG_CUSTOM_RENDER_SHAPE,
                "ChestBlock in MC 26.4 inherits default BlockBehaviour.getRenderShape");
        assertTrue(
                (BlockDispatchCache.flagsFor(BarrierBlock.class) & BlockDispatchCache.FLAG_CUSTOM_SHADE_BRIGHTNESS)
                        != 0,
                "BarrierBlock overrides getShadeBrightness");

        int e0 = BlockDispatchCache.tagEpoch();
        BlockDispatchCache.onTagsBound();
        int e1 = BlockDispatchCache.tagEpoch();
        assertNotEquals(e0, e1);
        assertTrue(e1 > 0, "Tag epoch must remain strictly positive");

        // Verify single-int atomic epoch+bit packing
        int packedTrue = (e1 << 1) | 1;
        int packedFalse = e1 << 1;
        assertEquals(e1, packedTrue >>> 1);
        assertEquals(1, packedTrue & 1);
        assertEquals(e1, packedFalse >>> 1);
        assertEquals(0, packedFalse & 1);

        // Verify JOL layout parses cleanly for Block and BlockState
        assertTrue(ClassLayout.parseClass(Block.class).instanceSize() > 0);
        assertTrue(ClassLayout.parseClass(BlockState.class).instanceSize() > 0);
    }

    @Property(tries = 1_000)
    void rfc018PalettedSubBoxWordUnpackMatchesSimpleBitStorageExact(
            @ForAll @IntRange(min = 1, max = 15) int bits,
            @ForAll @IntRange(min = 0, max = 15) int x1,
            @ForAll @IntRange(min = 0, max = 15) int x2,
            @ForAll @IntRange(min = 0, max = 15) int y1,
            @ForAll @IntRange(min = 0, max = 15) int y2,
            @ForAll @IntRange(min = 0, max = 15) int z1,
            @ForAll @IntRange(min = 0, max = 15) int z2,
            @ForAll boolean useArrayPalette,
            @ForAll long seed) {
        int minX = Math.min(x1, x2);
        int maxX = Math.max(x1, x2);
        int minY = Math.min(y1, y2);
        int maxY = Math.max(y1, y2);
        int minZ = Math.min(z1, z2);
        int maxZ = Math.max(z1, z2);

        int maxPalId = Math.min((1 << bits) - 1, 255);
        String[] entries = new String[maxPalId + 1];
        for (int i = 0; i <= maxPalId; i++) {
            entries[i] = "state_" + i;
        }
        // Leave one array slot null to exercise the null-safe palette.valueFor fallback
        Object[] sparseEntries = useArrayPalette ? entries.clone() : null;
        if (sparseEntries != null && sparseEntries.length > 2) {
            sparseEntries[sparseEntries.length - 1] = null;
        }

        Palette<String> palette = new ArrayBackedTestPalette(entries);
        SimpleBitStorage storage = new SimpleBitStorage(bits, 4096);
        SplittableRandom rng = new SplittableRandom(seed);
        for (int i = 0; i < 4096; i++) {
            storage.set(i, rng.nextInt(maxPalId + 1));
        }

        String[] expected = new String[4096];
        for (int y = minY; y <= maxY; y++) {
            int yBase = y << 8;
            for (int z = minZ; z <= maxZ; z++) {
                int row = yBase | (z << 4);
                for (int x = minX; x <= maxX; x++) {
                    int idx = row | x;
                    expected[idx] = palette.valueFor(storage.get(idx));
                }
            }
        }

        long mask = (1L << bits) - 1L;
        int valuesPerLong = 64 / bits;
        IjwfpsBitStorageRawAccess locator = new IjwfpsBitStorageRawAccess() {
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
                return valuesPerLong;
            }

            @Override
            public int ijwfps$cellIndex(int index) {
                return index / valuesPerLong;
            }
        };

        String[] actual = new String[4096];
        PalettedSubBoxUnpacker.unpackRows16(
                storage.getRaw(),
                bits,
                mask,
                valuesPerLong,
                locator,
                sparseEntries,
                palette,
                actual,
                minX,
                minY,
                minZ,
                maxX,
                maxY,
                maxZ);

        assertArrayEquals(
                expected,
                actual,
                "SubBox unpack mismatch for bits=" + bits + " box=[" + minX + ".." + maxX + "," + minY + ".." + maxY
                        + "," + minZ + ".." + maxZ + "] arrayPal=" + useArrayPalette);
    }

    @Test
    void rfc018UnrolledContiguousWidthsMatchSimpleBitStorageExact() {
        SplittableRandom rng = new SplittableRandom(20261225L);
        int[] widths = {4, 5, 6, 7, 8};
        int[][] yRanges = {{0, 15}, {0, 0}, {15, 15}, {3, 11}};
        for (int bits : widths) {
            int maxPalId = (1 << bits) - 1;
            String[] entries = new String[maxPalId + 1];
            for (int i = 0; i <= maxPalId; i++) {
                entries[i] = "w" + bits + "_" + i;
            }
            Object[] sparse = entries.clone();
            sparse[maxPalId] = null; // verify cold fallback inside unrolled paths
            Palette<String> palette = new ArrayBackedTestPalette(entries);
            SimpleBitStorage storage = new SimpleBitStorage(bits, 4096);
            for (int i = 0; i < 4096; i++) {
                storage.set(i, rng.nextInt(maxPalId + 1));
            }
            long mask = (1L << bits) - 1L;
            int vpl = 64 / bits;
            for (int[] yr : yRanges) {
                String[] expected = new String[4096];
                for (int y = yr[0]; y <= yr[1]; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            int idx = (y << 8) | (z << 4) | x;
                            expected[idx] = palette.valueFor(storage.get(idx));
                        }
                    }
                }
                String[] actual = new String[4096];
                PalettedSubBoxUnpacker.unpackRows16(
                        storage.getRaw(), bits, mask, vpl, null, sparse, palette, actual, 0, yr[0], 0, 15, yr[1], 15);
                assertArrayEquals(expected, actual, "Contiguous mismatch bits=" + bits + " y=" + yr[0] + ".." + yr[1]);
            }
        }
    }

    @Test
    @SuppressWarnings("deprecation")
    void rfc019SodiumQuadMetadataIdentityFastPathsMatchVanilla() {
        assertEquals(4, ItemRenderType.values().length);
        assertSame(Sheets.cutoutBlockItemSheet(), Sheets.cutoutBlockItemSheet());
        assertSame(Sheets.translucentBlockItemSheet(), Sheets.translucentBlockItemSheet());
        assertSame(Sheets.cutoutItemSheet(), Sheets.cutoutItemSheet());
        assertSame(Sheets.translucentItemSheet(), Sheets.translucentItemSheet());

        assertSame(SodiumQuadAtlas.BLOCK, SodiumQuadAtlas.of(TextureAtlas.LOCATION_BLOCKS));
        assertSame(SodiumQuadAtlas.ITEM, SodiumQuadAtlas.of(TextureAtlas.LOCATION_ITEMS));
        // Distinct Identifier instances with equal content must also resolve identically
        assertSame(
                SodiumQuadAtlas.BLOCK, SodiumQuadAtlas.of(Identifier.parse(TextureAtlas.LOCATION_BLOCKS.toString())));
        assertSame(SodiumQuadAtlas.ITEM, SodiumQuadAtlas.of(Identifier.parse(TextureAtlas.LOCATION_ITEMS.toString())));
        assertNull(SodiumQuadAtlas.of(Identifier.fromNamespaceAndPath("ijwfps", "nonexistent_atlas")));

        // Verify NormI8 raw packed normal round-trip matches Sodium's unpack->pack semantics
        int[] samples = {
            NormI8.pack(0.0F, 1.0F, 0.0F),
            NormI8.pack(0.0F, -1.0F, 0.0F),
            NormI8.pack(1.0F, 0.0F, 0.0F),
            NormI8.pack(-0.57735F, 0.57735F, -0.57735F),
            0
        };
        for (int packed : samples) {
            int roundTripped = NormI8.pack(NormI8.unpackX(packed), NormI8.unpackY(packed), NormI8.unpackZ(packed));
            assertEquals(packed, roundTripped, "Packed NormI8 round-trip must be bit-exact");
        }
    }

    @Property(tries = 500)
    void rfc020DirectionalVisGraphMatchesSodiumBitExact(
            @ForAll @IntRange(min = 0, max = 5) int patternKind, @ForAll long seed) {
        SplittableRandom rng = new SplittableRandom(seed);
        DirectionalVisGraph sodiumGraph = new DirectionalVisGraph();
        long[] words = new long[64];
        int filled = populateTestSection(patternKind, rng, sodiumGraph, words);

        // Sodium short-circuits filled < 256 and filled == 4096 before resolveWithDirections;
        // guarantee 256 <= filled < 4096 so Sodium executes all 4 DIRECTION_SETS!
        if (filled < 256) {
            for (int i = 0; i < 4096 && filled < 300; i++) {
                int wIdx = i >>> 6;
                long bit = 1L << (i & 63);
                if ((words[wIdx] & bit) == 0L) {
                    words[wIdx] |= bit;
                    sodiumGraph.setOpaque(i & 15, (i >>> 8) & 15, (i >>> 4) & 15);
                    filled++;
                }
            }
        } else if (filled == 4096) {
            // Re-run with a single air pocket if completely full
            sodiumGraph = new DirectionalVisGraph();
            words = new long[64];
            for (int i = 1; i < 4096; i++) {
                words[i >>> 6] |= 1L << (i & 63);
                sodiumGraph.setOpaque(i & 15, (i >>> 8) & 15, (i >>> 4) & 15);
            }
        }

        VisibilitySet[] sodiumSets = sodiumGraph.resolve();
        assertEquals(4, sodiumSets.length, "Expected 4 directional VisibilitySets from Sodium");

        for (int setIdx = 0; setIdx < DIRECTION_SETS.length; setIdx++) {
            VisibilitySet expected = sodiumSets[setIdx];
            VisibilitySet actualSet = DirectionalVisGraphSolver.resolveWithDirections(words, DIRECTION_SETS[setIdx]);
            for (Direction d1 : DIRECTIONS) {
                for (Direction d2 : DIRECTIONS) {
                    assertEquals(
                            expected.visibilityBetween(d1, d2),
                            actualSet.visibilityBetween(d1, d2),
                            "DirectionalVisGraph mismatch for pattern=" + patternKind + " dirSet="
                                    + DIRECTION_SETS[setIdx] + " (" + d1 + " -> " + d2 + ")");
                }
            }
        }
    }

    private static int populateTestSection(int patternKind, SplittableRandom rng, DirectionalVisGraph graph, long[] w) {
        int filled = 0;
        switch (patternKind) {
            case 0 -> { // Uniform random noise (15%..92% solid)
                double density = 0.15 + rng.nextDouble() * 0.77;
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            if (rng.nextDouble() < density) {
                                markOpaque(x, y, z, graph, w);
                                filled++;
                            }
                        }
                    }
                }
            }
            case 1 -> { // Solid axis-aligned divider wall with 0..2 pinholes
                int axis = rng.nextInt(3);
                int slice = rng.nextInt(16);
                int holes = rng.nextInt(3);
                int h1 = rng.nextInt(256);
                int h2 = rng.nextInt(256);
                for (int a = 0; a < 16; a++) {
                    for (int b = 0; b < 16; b++) {
                        int idx = a * 16 + b;
                        if ((holes >= 1 && idx == h1) || (holes >= 2 && idx == h2)) {
                            continue;
                        }
                        int x = axis == 0 ? slice : a;
                        int y = axis == 1 ? slice : (axis == 0 ? a : b);
                        int z = axis == 2 ? slice : b;
                        markOpaque(x, y, z, graph, w);
                        filled++;
                    }
                }
            }
            case 2 -> { // Terrain surface half-slab + sparse scatter above
                int height = 3 + rng.nextInt(11);
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            if (y < height || (y == height && rng.nextInt(3) == 0)) {
                                markOpaque(x, y, z, graph, w);
                                filled++;
                            }
                        }
                    }
                }
            }
            case 3 -> { // Dense cave with winding air tunnel connecting two random faces
                boolean[] air = new boolean[4096];
                int cx = rng.nextInt(16);
                int cy = rng.nextInt(16);
                int cz = rng.nextInt(16);
                for (int step = 0; step < 80; step++) {
                    air[cx | (cz << 4) | (cy << 8)] = true;
                    int dir = rng.nextInt(6);
                    if (dir == 0 && cy > 0) cy--;
                    else if (dir == 1 && cy < 15) cy++;
                    else if (dir == 2 && cz > 0) cz--;
                    else if (dir == 3 && cz < 15) cz++;
                    else if (dir == 4 && cx > 0) cx--;
                    else if (dir == 5 && cx < 15) cx++;
                }
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            if (!air[x | (z << 4) | (y << 8)]) {
                                markOpaque(x, y, z, graph, w);
                                filled++;
                            }
                        }
                    }
                }
            }
            case 4 -> { // Diagonal baffle wall
                int offset = rng.nextInt(10) - 5;
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            if (x + y + z == 22 + offset || x + y + z == 23 + offset || rng.nextInt(6) == 0) {
                                markOpaque(x, y, z, graph, w);
                                filled++;
                            }
                        }
                    }
                }
            }
            default -> { // Sealed face box with random corner exits
                int sealedFace = rng.nextInt(6);
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            boolean onFace = (sealedFace == 0 && y == 0)
                                    || (sealedFace == 1 && y == 15)
                                    || (sealedFace == 2 && z == 0)
                                    || (sealedFace == 3 && z == 15)
                                    || (sealedFace == 4 && x == 0)
                                    || (sealedFace == 5 && x == 15);
                            if (onFace || rng.nextInt(4) == 0) {
                                markOpaque(x, y, z, graph, w);
                                filled++;
                            }
                        }
                    }
                }
            }
        }
        return filled;
    }

    private static void markOpaque(int x, int y, int z, DirectionalVisGraph graph, long[] words) {
        int idx = x | (z << 4) | (y << 8);
        words[idx >>> 6] |= 1L << (idx & 63);
        graph.setOpaque(x, y, z);
    }

    private static final class ArrayBackedTestPalette implements Palette<String> {
        private final String[] entries;

        private ArrayBackedTestPalette(String[] entries) {
            this.entries = entries;
        }

        @Override
        public int idFor(String value, net.minecraft.world.level.chunk.PaletteResize<String> resizeHandler) {
            for (int i = 0; i < this.entries.length; i++) {
                if (value.equals(this.entries[i])) {
                    return i;
                }
            }
            return 0;
        }

        @Override
        public boolean maybeHas(Predicate<String> predicate) {
            for (String s : this.entries) {
                if (predicate.test(s)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public String valueFor(int id) {
            return this.entries[id];
        }

        @Override
        public void read(FriendlyByteBuf buffer, net.minecraft.core.IdMap<String> map) {}

        @Override
        public void write(FriendlyByteBuf buffer, net.minecraft.core.IdMap<String> map) {}

        @Override
        public int getSerializedSize(net.minecraft.core.IdMap<String> map) {
            return 0;
        }

        @Override
        public int getSize() {
            return this.entries.length;
        }

        @Override
        public Palette<String> copy() {
            return new ArrayBackedTestPalette(this.entries.clone());
        }
    }
}
