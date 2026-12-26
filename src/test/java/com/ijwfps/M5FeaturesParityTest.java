package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.core.assets.TextureFastOps;
import com.ijwfps.core.assets.UnihexGlyphInfoTable;
import com.ijwfps.core.worldgen.CompiledMaterialRules;
import com.ijwfps.core.worldgen.IjwfpsDensityBufferPool;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.datafixers.util.Pair;
import it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.rule.BlockRule;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import net.minecraft.world.level.levelgen.material.rule.SequenceRule;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

/**
 * Stage S0 offline differential and property tests for Milestone M5 (RFC-033..RFC-038).
 */
final class M5FeaturesParityTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    // -------------------------------------------------------------------------
    // RFC-033: Aquifer 12-cell column cache vs vanilla triple loop (incl. ties)
    // -------------------------------------------------------------------------
    @Property(tries = 1_000)
    void rfc033AquiferColumnCacheMatchesVanillaExactIncludingTies(@ForAll long seed) {
        SplittableRandom rng = new SplittableRandom(seed);
        int blockX = rng.nextInt(-256, 256);
        int blockZ = rng.nextInt(-256, 256);
        int baseY = rng.nextInt(-64, 128);
        int yAnchor = Math.floorDiv(baseY + 1, 12);

        // Pre-generate 12 cell locations in exact (x1=0..1, y1=-1..1, z1=0..1) order,
        // intentionally injecting frequent coordinate ties.
        long[] cellLocs = new long[12];
        int[] cellIdx = new int[12];
        int[] cellLocY = new int[12];
        int[] cellXz = new int[12];
        int slot = 0;
        for (int x1 = 0; x1 <= 1; x1++) {
            for (int y1 = -1; y1 <= 1; y1++) {
                for (int z1 = 0; z1 <= 1; z1++) {
                    int lx = blockX + rng.nextInt(-6, 7);
                    int ly = baseY + rng.nextInt(-10, 11);
                    int lz = blockZ + rng.nextInt(-6, 7);
                    long packed = BlockPos.asLong(lx, ly, lz);
                    cellLocs[slot] = packed;
                    cellIdx[slot] = (x1 * 17) + ((y1 + 1) * 5) + z1;
                    cellLocY[slot] = BlockPos.getY(packed);
                    int dx = BlockPos.getX(packed) - blockX;
                    int dz = BlockPos.getZ(packed) - blockZ;
                    cellXz[slot] = dx * dx + dz * dz;
                    slot++;
                }
            }
        }

        // Sweep all 12 blockY values sharing this yAnchor
        for (int offset = 0; offset < 12; offset++) {
            int blockY = yAnchor * 12 - 1 + offset;
            int vd1 = Integer.MAX_VALUE, vd2 = Integer.MAX_VALUE, vd3 = Integer.MAX_VALUE, vd4 = Integer.MAX_VALUE;
            int vi1 = 0, vi2 = 0, vi3 = 0, vi4 = 0;
            for (int i = 0; i < 12; i++) {
                long loc = cellLocs[i];
                int dx = BlockPos.getX(loc) - blockX;
                int dy = BlockPos.getY(loc) - blockY;
                int dz = BlockPos.getZ(loc) - blockZ;
                int d = dx * dx + dy * dy + dz * dz;
                int idx = cellIdx[i];
                if (vd1 >= d) {
                    vi4 = vi3;
                    vi3 = vi2;
                    vi2 = vi1;
                    vi1 = idx;
                    vd4 = vd3;
                    vd3 = vd2;
                    vd2 = vd1;
                    vd1 = d;
                } else if (vd2 >= d) {
                    vi4 = vi3;
                    vi3 = vi2;
                    vi2 = idx;
                    vd4 = vd3;
                    vd3 = vd2;
                    vd2 = d;
                } else if (vd3 >= d) {
                    vi4 = vi3;
                    vi3 = idx;
                    vd4 = vd3;
                    vd3 = d;
                } else if (vd4 >= d) {
                    vi4 = idx;
                    vd4 = d;
                }
            }

            int fd1 = Integer.MAX_VALUE, fd2 = Integer.MAX_VALUE, fd3 = Integer.MAX_VALUE, fd4 = Integer.MAX_VALUE;
            int fi1 = 0, fi2 = 0, fi3 = 0, fi4 = 0;
            for (int i = 0; i < 12; i++) {
                int dy = cellLocY[i] - blockY;
                int d = cellXz[i] + dy * dy;
                int idx = cellIdx[i];
                if (fd1 >= d) {
                    fi4 = fi3;
                    fi3 = fi2;
                    fi2 = fi1;
                    fi1 = idx;
                    fd4 = fd3;
                    fd3 = fd2;
                    fd2 = fd1;
                    fd1 = d;
                } else if (fd2 >= d) {
                    fi4 = fi3;
                    fi3 = fi2;
                    fi2 = idx;
                    fd4 = fd3;
                    fd3 = fd2;
                    fd2 = d;
                } else if (fd3 >= d) {
                    fi4 = fi3;
                    fi3 = idx;
                    fd4 = fd3;
                    fd3 = d;
                } else if (fd4 >= d) {
                    fi4 = idx;
                    fd4 = d;
                }
            }

            assertEquals(vd1, fd1);
            assertEquals(vd2, fd2);
            assertEquals(vd3, fd3);
            assertEquals(vd4, fd4);
            assertEquals(vi1, fi1);
            assertEquals(vi2, fi2);
            assertEquals(vi3, fi3);
            assertEquals(vi4, fi4);
        }
    }

    // -------------------------------------------------------------------------
    // RFC-034: Bounded worker-thread DensityBuffer pool lifecycle & slice safety
    // -------------------------------------------------------------------------
    @Test
    void rfc034DensityBufferPoolLifecycleAndBounds() {
        IjwfpsDensityBufferPool.clearCurrentThread();
        List<DensityBuffer> owned = new ArrayList<>();
        DensityBuffer b1 = IjwfpsDensityBufferPool.acquire(1024, owned);
        DensityBuffer b2 = IjwfpsDensityBufferPool.acquire(256, owned);
        assertEquals(1024, b1.size());
        assertEquals(256, b2.size());
        assertEquals(0, IjwfpsDensityBufferPool.pooledCountForCurrentThread());

        IjwfpsDensityBufferPool.releaseAll(owned);
        assertTrue(owned.isEmpty());
        assertEquals(2, IjwfpsDensityBufferPool.pooledCountForCurrentThread());

        // Exact size reuses same backing float[]
        DensityBuffer b1Again = IjwfpsDensityBufferPool.acquire(1024, owned);
        assertSame(b1.asArrayUnsafe(), b1Again.asArrayUnsafe());
        // Smaller compatible size slices cleanly without throwing
        DensityBuffer bSlice = IjwfpsDensityBufferPool.acquire(192, owned);
        assertEquals(192, bSlice.size());
        assertSame(b2.asArrayUnsafe(), bSlice.asArrayUnsafe());
        IjwfpsDensityBufferPool.releaseAll(owned);

        // Scoped borrow returns buffers automatically on exitScope
        IjwfpsDensityBufferPool.clearCurrentThread();
        IjwfpsDensityBufferPool.ScopeToken tok = IjwfpsDensityBufferPool.enterScope();
        DensityBuffer s1 = IjwfpsDensityBufferPool.acquireInActiveScopeOrUnpooled(512);
        DensityBuffer s2 = IjwfpsDensityBufferPool.acquireInActiveScopeOrUnpooled(512);
        assertNotSame(s1.asArrayUnsafe(), s2.asArrayUnsafe());
        IjwfpsDensityBufferPool.exitScope(tok);
        assertEquals(2, IjwfpsDensityBufferPool.pooledCountForCurrentThread());

        // Oversized buffer is never retained in pool
        DensityBuffer huge = IjwfpsDensityBufferPool.acquire(IjwfpsDensityBufferPool.MAX_POOLED_FLOATS + 16, owned);
        assertEquals(IjwfpsDensityBufferPool.MAX_POOLED_FLOATS + 16, huge.size());
        IjwfpsDensityBufferPool.releaseAll(owned);
        assertEquals(2, IjwfpsDensityBufferPool.pooledCountForCurrentThread());
        IjwfpsDensityBufferPool.clearCurrentThread();
    }

    // -------------------------------------------------------------------------
    // RFC-035: BiomeManager.getFiddle bitmask + Climate.RTree SoA parity
    // -------------------------------------------------------------------------
    @Property(tries = 5_000)
    void rfc035GetFiddleBitmaskMatchesFloorModExact(@ForAll long rval) {
        double vanilla = (Math.floorMod(rval >> 24, 1024) / 1024.0 - 0.5) * 0.9;
        double fast = (((double) ((rval >> 24) & 1023L) / 1024.0) - 0.5) * 0.9;
        assertEquals(Double.doubleToRawLongBits(vanilla), Double.doubleToRawLongBits(fast));
    }

    @Test
    void rfc035GetFiddleBoundaryLongs() {
        for (long rval :
                new long[] {0L, -1L, Long.MIN_VALUE, Long.MAX_VALUE, 1L << 24, -(1L << 24), 0x80000000_00000000L}) {
            double vanilla = (Math.floorMod(rval >> 24, 1024) / 1024.0 - 0.5) * 0.9;
            double fast = (((double) ((rval >> 24) & 1023L) / 1024.0) - 0.5) * 0.9;
            assertEquals(Double.doubleToRawLongBits(vanilla), Double.doubleToRawLongBits(fast));
        }
    }

    @Property(tries = 500)
    void rfc035ClimateSoADistanceAndEarlyExitMatchesVanilla(@ForAll long seed) {
        SplittableRandom rng = new SplittableRandom(seed);
        int entries = 24;
        List<Pair<Climate.ParameterPoint, Integer>> list = new ArrayList<>(entries);
        for (int i = 0; i < entries; i++) {
            list.add(Pair.of(
                    new Climate.ParameterPoint(
                            randParam(rng),
                            randParam(rng),
                            randParam(rng),
                            randParam(rng),
                            randParam(rng),
                            randParam(rng),
                            rng.nextLong(0, 5000)),
                    i));
        }

        // Build contiguous SoA bounds matching ClimateRTreeSubTreeFastMixin
        long[] bounds = new long[entries * 13];
        for (int i = 0; i < entries; i++) {
            Climate.ParameterPoint pp = list.get(i).getFirst();
            int b = i * 13;
            bounds[b] = pp.temperature().min();
            bounds[b + 1] = pp.temperature().max();
            bounds[b + 2] = pp.humidity().min();
            bounds[b + 3] = pp.humidity().max();
            bounds[b + 4] = pp.continentalness().min();
            bounds[b + 5] = pp.continentalness().max();
            bounds[b + 6] = pp.erosion().min();
            bounds[b + 7] = pp.erosion().max();
            bounds[b + 8] = pp.depth().min();
            bounds[b + 9] = pp.depth().max();
            bounds[b + 10] = pp.weirdness().min();
            bounds[b + 11] = pp.weirdness().max();
            long off = new Climate.Parameter(pp.offset(), pp.offset()).distance(0L);
            bounds[b + 12] = off * off;
        }

        Climate.ParameterList<Integer> vanillaList = new Climate.ParameterList<>(list);
        for (int q = 0; q < 20; q++) {
            long t = rng.nextLong(-15000, 15001);
            long h = rng.nextLong(-15000, 15001);
            long c = rng.nextLong(-15000, 15001);
            long e = rng.nextLong(-15000, 15001);
            long d = rng.nextLong(-15000, 15001);
            long w = rng.nextLong(-15000, 15001);
            Climate.TargetPoint tp = new Climate.TargetPoint(t, h, c, e, d, w);
            int vanillaBest = vanillaList.findValueBruteForce(tp);

            long minDist = Long.MAX_VALUE;
            int soaBest = -1;
            for (int i = 0, b = 0; i < entries; i++, b += 13) {
                long dist = bounds[b + 12];
                if (dist >= minDist) continue;
                long v;
                v = t - bounds[b + 1] + 1L;
                if (v <= 0L) {
                    v = bounds[b] - t;
                    if (v < 0L) v = 0L;
                }
                dist += v * v;
                if (dist >= minDist) continue;
                v = h - bounds[b + 3] + 1L;
                if (v <= 0L) {
                    v = bounds[b + 2] - h;
                    if (v < 0L) v = 0L;
                }
                dist += v * v;
                if (dist >= minDist) continue;
                v = c - bounds[b + 5] + 1L;
                if (v <= 0L) {
                    v = bounds[b + 4] - c;
                    if (v < 0L) v = 0L;
                }
                dist += v * v;
                if (dist >= minDist) continue;
                v = e - bounds[b + 7] + 1L;
                if (v <= 0L) {
                    v = bounds[b + 6] - e;
                    if (v < 0L) v = 0L;
                }
                dist += v * v;
                if (dist >= minDist) continue;
                v = d - bounds[b + 9] + 1L;
                if (v <= 0L) {
                    v = bounds[b + 8] - d;
                    if (v < 0L) v = 0L;
                }
                dist += v * v;
                if (dist >= minDist) continue;
                v = w - bounds[b + 11] + 1L;
                if (v <= 0L) {
                    v = bounds[b + 10] - w;
                    if (v < 0L) v = 0L;
                }
                dist += v * v;
                if (dist < minDist) {
                    minDist = dist;
                    soaBest = i;
                }
            }
            assertEquals(vanillaBest, soaBest, "SoA early-exit must select exact vanilla nearest biome");
        }
    }

    private static Climate.Parameter randParam(SplittableRandom rng) {
        long a = rng.nextLong(-10000, 10001);
        long b = rng.nextLong(-10000, 10001);
        return new Climate.Parameter(Math.min(a, b), Math.max(a, b));
    }

    // -------------------------------------------------------------------------
    // RFC-036: CompiledMaterialRules flattening, NULL stripping, and Condition fusion
    // -------------------------------------------------------------------------
    @Test
    void rfc036CompiledMaterialRulesFlattenAndFuseExact() {
        BlockState stone = Blocks.STONE.defaultBlockState();
        BlockState dirt = Blocks.DIRT.defaultBlockState();
        BlockState sand = Blocks.SAND.defaultBlockState();

        boolean[] flag = {false};
        MaterialRule nullRule = new MaterialRule() {
            @Override
            public com.mojang.serialization.MapCodec<? extends MaterialRule> codec() {
                throw new UnsupportedOperationException();
            }

            @Override
            public RuleEvaluator compile(MaterialRuleContext ctx) {
                return CompiledMaterialRules.NULL_EVALUATOR;
            }
        };
        MaterialRule condRule = new MaterialRule() {
            @Override
            public com.mojang.serialization.MapCodec<? extends MaterialRule> codec() {
                throw new UnsupportedOperationException();
            }

            @Override
            public RuleEvaluator compile(MaterialRuleContext ctx) {
                return CompiledMaterialRules.compileCondition(() -> flag[0], new BlockRule(dirt), ctx);
            }
        };

        SequenceRule nested = new SequenceRule(List.of(
                nullRule,
                new SequenceRule(List.of(nullRule, condRule)),
                new BlockRule(stone),
                new BlockRule(sand))); // unreachable after unconditional stone BlockRule

        RuleEvaluator compiled = CompiledMaterialRules.compileSequence(nested.sequence(), null);
        assertSame(stone, compiled.tryApply(0, 64, 0));
        flag[0] = true;
        assertSame(dirt, compiled.tryApply(0, 64, 0));
        flag[0] = false;
        assertSame(stone, compiled.tryApply(0, 64, 0));

        // Pure-null sequence collapses straight to NULL_EVALUATOR
        RuleEvaluator allNull = CompiledMaterialRules.compileSequence(List.of(nullRule, nullRule), null);
        assertSame(CompiledMaterialRules.NULL_EVALUATOR, allNull);
    }

    // -------------------------------------------------------------------------
    // RFC-037: UnihexGlyphInfoTable exact parity across widths 0..34
    // -------------------------------------------------------------------------
    @Test
    void rfc037UnihexGlyphInfoTableMatchesVanilla() {
        for (int w = 0; w <= 34; w++) {
            GlyphInfo info = UnihexGlyphInfoTable.forWidth(w);
            float expectedAdvance = (float) (w / 2 + 1);
            assertEquals(expectedAdvance, info.getAdvance());
            assertEquals(expectedAdvance, info.getAdvance(false));
            assertEquals(expectedAdvance + 0.5F, info.getAdvance(true));
            assertEquals(0.5F, info.getShadowOffset());
            assertEquals(0.5F, info.getBoldOffset());
            if (w <= 32) {
                assertSame(info, UnihexGlyphInfoTable.forWidth(w), "Widths 0..32 must return cached singleton");
            }
        }
    }

    // -------------------------------------------------------------------------
    // RFC-038: TextureFastOps bit-exact RGBA parity vs vanilla (alphaTest, solidify, copyRect)
    // -------------------------------------------------------------------------
    @Property(tries = 400)
    void rfc038AlphaTestCoverageMatchesVanillaBitExact(
            @ForAll long seed,
            @ForAll @IntRange(min = 2, max = 32) int width,
            @ForAll @IntRange(min = 2, max = 32) int height) {
        SplittableRandom rng = new SplittableRandom(seed);
        float alphaRef = rng.nextBoolean() ? 0.5F : 0.3F;
        float alphaScale = switch (rng.nextInt(5)) {
            case 0 -> 0.5F;
            case 1 -> 1.0F;
            case 2 -> 1.5F;
            case 3 -> 2.5F;
            default -> (float) rng.nextDouble(0.0, 4.0);
        };

        try (NativeImage img = new NativeImage(NativeImage.Format.RGBA, width, height, false)) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int a = switch (rng.nextInt(6)) {
                        case 0, 1 -> 0;
                        case 2, 3 -> 255;
                        default -> rng.nextInt(256);
                    };
                    img.setPixel(x, y, ARGB.color(a, rng.nextInt(256), rng.nextInt(256), rng.nextInt(256)));
                }
            }

            float vanilla = vanillaAlphaTestCoverage(img, alphaRef, alphaScale);
            float fast = TextureFastOps.alphaTestCoverageRgba(img.pixels, width, height, alphaRef, alphaScale);
            assertEquals(
                    Float.floatToRawIntBits(vanilla),
                    Float.floatToRawIntBits(fast),
                    "alphaTestCoverage must be 0-ULP bit-exact (ref=" + alphaRef + ", scale=" + alphaScale + ")");
        }
    }

    private static float vanillaAlphaTestCoverage(NativeImage image, float alphaRef, float alphaScale) {
        int width = image.getWidth();
        int height = image.getHeight();
        float coverage = 0.0F;
        for (int y = 0; y < height - 1; y++) {
            for (int x = 0; x < width - 1; x++) {
                float a00 = Math.clamp(ARGB.alphaFloat(image.getPixel(x, y)) * alphaScale, 0.0F, 1.0F);
                float a10 = Math.clamp(ARGB.alphaFloat(image.getPixel(x + 1, y)) * alphaScale, 0.0F, 1.0F);
                float a01 = Math.clamp(ARGB.alphaFloat(image.getPixel(x, y + 1)) * alphaScale, 0.0F, 1.0F);
                float a11 = Math.clamp(ARGB.alphaFloat(image.getPixel(x + 1, y + 1)) * alphaScale, 0.0F, 1.0F);
                float texelCoverage = 0.0F;
                for (int sy = 0; sy < 4; sy++) {
                    float fy = (sy + 0.5F) / 4.0F;
                    for (int sx = 0; sx < 4; sx++) {
                        float fx = (sx + 0.5F) / 4.0F;
                        float alpha = a00 * (1.0F - fx) * (1.0F - fy)
                                + a10 * fx * (1.0F - fy)
                                + a01 * (1.0F - fx) * fy
                                + a11 * fx * fy;
                        if (alpha > alphaRef) {
                            texelCoverage++;
                        }
                    }
                }
                coverage += texelCoverage / 16.0F;
            }
        }
        return coverage / ((width - 1) * (height - 1));
    }

    @Property(tries = 400)
    void rfc038SolidifyMatchesVanillaBitExact(
            @ForAll long seed,
            @ForAll @IntRange(min = 1, max = 32) int width,
            @ForAll @IntRange(min = 1, max = 32) int height) {
        SplittableRandom rng = new SplittableRandom(seed);
        int mode = rng.nextInt(5); // 0=all transparent, 1=all opaque, 2..4=mixed
        try (NativeImage ref = new NativeImage(NativeImage.Format.RGBA, width, height, false);
                NativeImage dut = new NativeImage(NativeImage.Format.RGBA, width, height, false)) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int a = mode == 0 ? 0 : (mode == 1 ? 255 : (rng.nextInt(4) == 0 ? rng.nextInt(1, 256) : 0));
                    int argb = ARGB.color(a, rng.nextInt(256), rng.nextInt(256), rng.nextInt(256));
                    ref.setPixel(x, y, argb);
                    dut.setPixel(x, y, argb);
                }
            }
            vanillaSolidify(ref);
            TextureFastOps.solidifyRgba(dut.pixels, width, height);
            assertArrayEquals(
                    ref.getPixelsABGR(), dut.getPixelsABGR(), "solidifyRgba must match vanilla pixel-for-pixel");
        }
    }

    private static void vanillaSolidify(NativeImage image) {
        int[][] directions = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        int width = image.getWidth();
        int height = image.getHeight();
        int[] nearestColor = new int[width * height];
        int[] distances = new int[width * height];
        Arrays.fill(distances, Integer.MAX_VALUE);
        IntArrayFIFOQueue queue = new IntArrayFIFOQueue();
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                int color = image.getPixel(x, y);
                if (ARGB.alpha(color) != 0) {
                    int p = x + y * width;
                    distances[p] = 0;
                    nearestColor[p] = color;
                    queue.enqueue(p);
                }
            }
        }
        while (!queue.isEmpty()) {
            int p = queue.dequeueInt();
            int x = p % width;
            int y = p / width;
            for (int[] d : directions) {
                int nx = x + d[0];
                int ny = y + d[1];
                int np = nx + ny * width;
                if (nx >= 0 && ny >= 0 && nx < width && ny < height && distances[np] > distances[p] + 1) {
                    distances[np] = distances[p] + 1;
                    nearestColor[np] = nearestColor[p];
                    queue.enqueue(np);
                }
            }
        }
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                int color = image.getPixel(x, y);
                if (ARGB.alpha(color) == 0) {
                    image.setPixel(x, y, ARGB.color(0, nearestColor[x + y * width]));
                }
            }
        }
    }

    @Property(tries = 200)
    void rfc038CopyRectMatchesVanillaBitExact(@ForAll long seed, @ForAll boolean swapY) {
        SplittableRandom rng = new SplittableRandom(seed);
        int sw = rng.nextInt(4, 33);
        int sh = rng.nextInt(4, 33);
        int dw = rng.nextInt(4, 33);
        int dh = rng.nextInt(4, 33);
        int sizeX = rng.nextInt(1, Math.min(sw, dw) + 1);
        int sizeY = rng.nextInt(1, Math.min(sh, dh) + 1);
        int sx = rng.nextInt(0, sw - sizeX + 1);
        int sy = rng.nextInt(0, sh - sizeY + 1);
        int tx = rng.nextInt(0, dw - sizeX + 1);
        int ty = rng.nextInt(0, dh - sizeY + 1);

        try (NativeImage src = new NativeImage(NativeImage.Format.RGBA, sw, sh, false);
                NativeImage refDst = new NativeImage(NativeImage.Format.RGBA, dw, dh, true);
                NativeImage fastDst = new NativeImage(NativeImage.Format.RGBA, dw, dh, true)) {
            for (int i = 0; i < sw * sh; i++) {
                MemoryUtil.memPutInt(src.pixels + ((long) i << 2), rng.nextInt());
            }
            src.copyRect(refDst, sx, sy, tx, ty, sizeX, sizeY, false, swapY);
            TextureFastOps.copyRectRgbaNoSwapX(src.pixels, sw, fastDst.pixels, dw, sx, sy, tx, ty, sizeX, sizeY, swapY);
            assertArrayEquals(refDst.getPixelsABGR(), fastDst.getPixelsABGR());
        }
    }
}
