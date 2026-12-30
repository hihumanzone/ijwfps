package com.ijwfps.jmh;

import com.ijwfps.core.render.DirectVertexFormats;
import com.ijwfps.engine.text.RetainedTextQuadCache;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import org.joml.Matrix4f;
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
 * S0 JMH microbenchmarks for Milestone M3 ({@code V5-RFC-008}) at full {@code W4_text_f3} scale
 * (400 glowing sign lines x 16 chars = 51,200 outline quads = 5.47 MiB output, exceeding L2):
 * compares baseline per-glyph 8x outline loop against the L2-resident compact 1x interleaved
 * retained emitter ({@code 153 KiB} total input, zero off-heap slab).
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 2, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(value = 1)
public class M3TextMicroBenchmarks {

    @State(Scope.Thread)
    public static class W4SignWallState {
        static final int LINES = 400;
        static final int CHARS = 16;
        static final int OUTLINE_QUADS_PER_LINE = CHARS * 8;
        static final int TOTAL_BYTES = LINES * OUTLINE_QUADS_PER_LINE * DirectVertexFormats.QUAD_BYTES_28;
        static final int[] XO = {-1, -1, -1, 0, 0, 1, 1, 1};
        static final int[] YO = {-1, 0, 1, -1, 1, -1, 0, 1};

        float[][] xs = new float[LINES][CHARS];
        float[][] lefts = new float[LINES][CHARS];
        float[][] rights = new float[LINES][CHARS];
        float[][] ups = new float[LINES][CHARS];
        float[][] downs = new float[LINES][CHARS];
        float[][] u0s = new float[LINES][CHARS];
        float[][] u1s = new float[LINES][CHARS];
        float[][] v0s = new float[LINES][CHARS];
        float[][] v1s = new float[LINES][CHARS];
        float[][] compact6 = new float[LINES][CHARS * 6];
        Matrix4f[] poses = new Matrix4f[LINES];
        int light = 0x00F000F0;
        int abgr = 0xFF112233;
        long dstBuf;

        @Setup(Level.Trial)
        public void setup() {
            Random rng = new Random(0x516BL);
            for (int k = 0; k < LINES; k++) {
                poses[k] = new Matrix4f()
                        .translate(-10.0F + (k % 20), 221.0F + (k / 20), -65.0F)
                        .scale(0.010416667F, -0.010416667F, 0.010416667F);
                for (int i = 0; i < CHARS; i++) {
                    float x = -48.0F + i * 6.0F;
                    float u0 = 0.05F + rng.nextFloat() * 0.5F;
                    float v0 = 0.05F + rng.nextFloat() * 0.5F;
                    xs[k][i] = x;
                    lefts[k][i] = 0.0F;
                    rights[k][i] = 5.0F;
                    ups[k][i] = 0.0F;
                    downs[k][i] = 7.0F;
                    u0s[k][i] = u0;
                    u1s[k][i] = u0 + 0.02F;
                    v0s[k][i] = v0;
                    v1s[k][i] = v0 + 0.03F;
                    int o = i * 6;
                    compact6[k][o] = x;
                    compact6[k][o + 1] = x + 5.0F;
                    compact6[k][o + 2] = u0;
                    compact6[k][o + 3] = v0;
                    compact6[k][o + 4] = u0 + 0.02F;
                    compact6[k][o + 5] = v0 + 0.03F;
                }
            }
            dstBuf = MemoryUtil.nmemAlloc(TOTAL_BYTES);
        }

        @TearDown(Level.Trial)
        public void tearDown() {
            if (dstBuf != 0L) {
                MemoryUtil.nmemFree(dstBuf);
                dstBuf = 0L;
            }
        }
    }

    @Benchmark
    public long rfc008_baseline_400Lines8xOutline(W4SignWallState s) {
        long ptr = s.dstBuf;
        for (int k = 0; k < W4SignWallState.LINES; k++) {
            Matrix4f p = s.poses[k];
            float m00 = p.m00(), m01 = p.m01(), m02 = p.m02();
            float m10 = p.m10(), m11 = p.m11(), m12 = p.m12();
            float m20 = p.m20(), m21 = p.m21(), m22 = p.m22();
            float m30 = p.m30(), m31 = p.m31(), m32 = p.m32();
            float[] xs = s.xs[k], ls = s.lefts[k], rs = s.rights[k], us = s.ups[k], ds = s.downs[k];
            float[] u0s = s.u0s[k], u1s = s.u1s[k], v0s = s.v0s[k], v1s = s.v1s[k];
            for (int pass = 0; pass < 8; pass++) {
                int xo = W4SignWallState.XO[pass];
                int yo = W4SignWallState.YO[pass];
                for (int i = 0; i < W4SignWallState.CHARS; i++) {
                    float x0 = xs[i] + xo + ls[i];
                    float x1 = xs[i] + xo + rs[i];
                    float y0 = -20.0F + yo + us[i];
                    float y1 = -20.0F + yo + ds[i];
                    float mz0 = m20 * 0.0F + m30, mz1 = m21 * 0.0F + m31, mz2 = m22 * 0.0F + m32;
                    float m10y0 = m10 * y0 + mz0, m11y0 = m11 * y0 + mz1, m12y0 = m12 * y0 + mz2;
                    float m10y1 = m10 * y1 + mz0, m11y1 = m11 * y1 + mz1, m12y1 = m12 * y1 + mz2;
                    DirectVertexFormats.putWorldGlyphVertex(
                            ptr, m00 * x0 + m10y0, m01 * x0 + m11y0, m02 * x0 + m12y0, u0s[i], v0s[i], s.light, s.abgr);
                    DirectVertexFormats.putWorldGlyphVertex(
                            ptr + 28L,
                            m00 * x0 + m10y1,
                            m01 * x0 + m11y1,
                            m02 * x0 + m12y1,
                            u0s[i],
                            v1s[i],
                            s.light,
                            s.abgr);
                    DirectVertexFormats.putWorldGlyphVertex(
                            ptr + 56L,
                            m00 * x1 + m10y1,
                            m01 * x1 + m11y1,
                            m02 * x1 + m12y1,
                            u1s[i],
                            v1s[i],
                            s.light,
                            s.abgr);
                    DirectVertexFormats.putWorldGlyphVertex(
                            ptr + 84L,
                            m00 * x1 + m10y0,
                            m01 * x1 + m11y0,
                            m02 * x1 + m12y0,
                            u1s[i],
                            v0s[i],
                            s.light,
                            s.abgr);
                    ptr += DirectVertexFormats.QUAD_BYTES_28;
                }
            }
        }
        return ptr;
    }

    @Benchmark
    public long rfc008_compact1x_400Lines8xOutline(W4SignWallState s) {
        long ptr = s.dstBuf;
        for (int k = 0; k < W4SignWallState.LINES; k++) {
            Matrix4f p = s.poses[k];
            ptr = RetainedTextQuadCache.emitCompactOutline8x(
                    ptr,
                    s.compact6[k],
                    -20.0F,
                    -13.0F,
                    s.abgr,
                    p.m00(),
                    p.m01(),
                    p.m02(),
                    p.m10(),
                    p.m11(),
                    p.m12(),
                    p.m30(),
                    p.m31(),
                    p.m32(),
                    s.light);
        }
        return ptr;
    }
}
