package com.ijwfps.jmh;

import com.ijwfps.core.assets.TextureFastOps;
import com.mojang.blaze3d.platform.NativeImage;
import it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue;
import java.util.Arrays;
import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.ARGB;
import org.lwjgl.system.MemoryUtil;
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
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

/**
 * S0 microbenchmarks for Milestone M5 worldgen and asset-reload kernels (RFC-035, RFC-038).
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 2, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Measurement(iterations = 3, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Fork(1)
@State(Scope.Benchmark)
public class M5MicroBenchmarks {
    private long[] fiddleSeeds;
    private NativeImage alphaTex;
    private NativeImage solidifySrc;
    private NativeImage solidifyWork;
    private NativeImage copySrc;
    private NativeImage copyDst;

    @Setup(Level.Trial)
    public void setup() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();

        SplittableRandom rng = new SplittableRandom(20261225L);
        this.fiddleSeeds = new long[1024];
        for (int i = 0; i < 1024; i++) {
            this.fiddleSeeds[i] = rng.nextLong();
        }

        // Typical 16x16 foliage/cutout texture (~70% opaque, ~20% transparent, ~10% edge)
        this.alphaTex = new NativeImage(NativeImage.Format.RGBA, 16, 16, false);
        this.solidifySrc = new NativeImage(NativeImage.Format.RGBA, 16, 16, false);
        this.solidifyWork = new NativeImage(NativeImage.Format.RGBA, 16, 16, false);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                boolean edge = x == 0 || y == 0 || x == 15 || y == 15 || ((x + y) % 7 == 0);
                int a = edge ? 0 : 255;
                int argb = ARGB.color(a, 64 + x * 4, 140 + y * 3, 40);
                this.alphaTex.setPixel(x, y, argb);
                this.solidifySrc.setPixel(x, y, argb);
            }
        }

        // Panorama-scale 256x256 copyRect benchmark
        this.copySrc = new NativeImage(NativeImage.Format.RGBA, 256, 256, false);
        this.copyDst = new NativeImage(NativeImage.Format.RGBA, 256, 256, false);
        for (int i = 0; i < 256 * 256; i++) {
            MemoryUtil.memPutInt(this.copySrc.pixels + ((long) i << 2), rng.nextInt());
        }
    }

    @TearDown(Level.Trial)
    public void tearDown() {
        this.alphaTex.close();
        this.solidifySrc.close();
        this.solidifyWork.close();
        this.copySrc.close();
        this.copyDst.close();
    }

    @Benchmark
    public double rfc035_vanilla_getFiddle1024() {
        double sum = 0.0;
        for (long s : this.fiddleSeeds) {
            sum += (Math.floorMod(s >> 24, 1024) / 1024.0 - 0.5) * 0.9;
        }
        return sum;
    }

    @Benchmark
    public double rfc035_ijwfps_getFiddleBitmask1024() {
        double sum = 0.0;
        for (long s : this.fiddleSeeds) {
            sum += (((double) ((s >> 24) & 1023L) / 1024.0) - 0.5) * 0.9;
        }
        return sum;
    }

    @Benchmark
    public float rfc038_vanilla_alphaTestCoverage16() {
        NativeImage image = this.alphaTex;
        int width = image.getWidth();
        int height = image.getHeight();
        float coverage = 0.0F;
        for (int y = 0; y < height - 1; y++) {
            for (int x = 0; x < width - 1; x++) {
                float a00 = Math.clamp(ARGB.alphaFloat(image.getPixel(x, y)), 0.0F, 1.0F);
                float a10 = Math.clamp(ARGB.alphaFloat(image.getPixel(x + 1, y)), 0.0F, 1.0F);
                float a01 = Math.clamp(ARGB.alphaFloat(image.getPixel(x, y + 1)), 0.0F, 1.0F);
                float a11 = Math.clamp(ARGB.alphaFloat(image.getPixel(x + 1, y + 1)), 0.0F, 1.0F);
                float tc = 0.0F;
                for (int sy = 0; sy < 4; sy++) {
                    float fy = (sy + 0.5F) / 4.0F;
                    for (int sx = 0; sx < 4; sx++) {
                        float fx = (sx + 0.5F) / 4.0F;
                        float a = a00 * (1.0F - fx) * (1.0F - fy)
                                + a10 * fx * (1.0F - fy)
                                + a01 * (1.0F - fx) * fy
                                + a11 * fx * fy;
                        if (a > 0.5F) tc++;
                    }
                }
                coverage += tc / 16.0F;
            }
        }
        return coverage / ((width - 1) * (height - 1));
    }

    @Benchmark
    public float rfc038_ijwfps_alphaTestCoverage16() {
        return TextureFastOps.alphaTestCoverageRgba(this.alphaTex.pixels, 16, 16, 0.5F, 1.0F);
    }

    @Benchmark
    public int rfc038_vanilla_solidify16() {
        MemoryUtil.memCopy(this.solidifySrc.pixels, this.solidifyWork.pixels, 16L * 16L * 4L);
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        int[] nearest = new int[256];
        int[] dist = new int[256];
        Arrays.fill(dist, Integer.MAX_VALUE);
        IntArrayFIFOQueue q = new IntArrayFIFOQueue();
        for (int x = 0; x < 16; x++) {
            for (int y = 0; y < 16; y++) {
                int c = this.solidifyWork.getPixel(x, y);
                if (ARGB.alpha(c) != 0) {
                    int p = x + y * 16;
                    dist[p] = 0;
                    nearest[p] = c;
                    q.enqueue(p);
                }
            }
        }
        while (!q.isEmpty()) {
            int p = q.dequeueInt();
            int x = p % 16;
            int y = p / 16;
            for (int[] d : dirs) {
                int nx = x + d[0], ny = y + d[1], np = nx + ny * 16;
                if (nx >= 0 && ny >= 0 && nx < 16 && ny < 16 && dist[np] > dist[p] + 1) {
                    dist[np] = dist[p] + 1;
                    nearest[np] = nearest[p];
                    q.enqueue(np);
                }
            }
        }
        for (int x = 0; x < 16; x++) {
            for (int y = 0; y < 16; y++) {
                int c = this.solidifyWork.getPixel(x, y);
                if (ARGB.alpha(c) == 0) {
                    this.solidifyWork.setPixel(x, y, ARGB.color(0, nearest[x + y * 16]));
                }
            }
        }
        return this.solidifyWork.getPixel(0, 0);
    }

    @Benchmark
    public int rfc038_ijwfps_solidify16() {
        MemoryUtil.memCopy(this.solidifySrc.pixels, this.solidifyWork.pixels, 16L * 16L * 4L);
        TextureFastOps.solidifyRgba(this.solidifyWork.pixels, 16, 16);
        return this.solidifyWork.getPixel(0, 0);
    }

    @Benchmark
    public int rfc038_vanilla_copyRect256() {
        this.copySrc.copyRect(this.copyDst, 0, 0, 0, 0, 256, 256, false, false);
        return this.copyDst.getPixel(0, 0);
    }

    @Benchmark
    public int rfc038_ijwfps_copyRect256() {
        TextureFastOps.copyRectRgbaNoSwapX(
                this.copySrc.pixels, 256, this.copyDst.pixels, 256, 0, 0, 0, 0, 256, 256, false);
        return this.copyDst.getPixel(0, 0);
    }
}
