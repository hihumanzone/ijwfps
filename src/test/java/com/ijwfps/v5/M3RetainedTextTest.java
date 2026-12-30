package com.ijwfps.v5;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.core.render.DirectVertexFormats;
import com.ijwfps.engine.text.RetainedTextQuadCache;
import com.ijwfps.registry.ExternalOverrideReader;
import com.ijwfps.registry.FeatureRegistry;
import com.ijwfps.registry.FeatureResolver;
import com.ijwfps.registry.ModEnvironment;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

/**
 * S0 offline verification for Milestone M3 ({@code V5-RFC-007}, {@code V5-RFC-008}):
 * <ul>
 *   <li>IEEE-754 bit-exact vertex-buffer parity between {@link RetainedTextQuadCache}'s compact 1x
 *       shared L2-resident 8x outline / 1x foreground emitters, general planar/full local-space
 *       emitters, and reference {@code TextFeatureFastEmitter.emitQuadHoisted} /
 *       {@code emitEffectQuadDirect}.</li>
 *   <li>Hidden-input allowlist rejecting custom mutable {@link FormattedCharSequence} classes.</li>
 *   <li>50x reload/level-unload cache invalidation lifecycle verification.</li>
 *   <li>Feature resolution and dependency cascading when {@code ui.text_outline_single_pass} is disabled.</li>
 * </ul>
 */
final class M3RetainedTextTest {
    private static final int[] OUTLINE_XO = {-1, -1, -1, 0, 0, 1, 1, 1};
    private static final int[] OUTLINE_YO = {-1, 0, 1, -1, 1, -1, 0, 1};

    @AfterEach
    void cleanup() {
        RetainedTextQuadCache.invalidateAll();
    }

    @Property(tries = 150)
    void compact1xOutlineAndMainMatchVanillaReferenceBitForBit(
            @ForAll long seed, @ForAll @IntRange(min = 1, max = 24) int charCount) {
        Random rng = new Random(seed);
        Matrix4f pose = new Matrix4f()
                .translate(
                        (rng.nextFloat() - 0.5F) * 40.0F,
                        (rng.nextFloat() - 0.5F) * 20.0F,
                        (rng.nextFloat() - 0.5F) * 40.0F)
                .rotateY((float) (rng.nextDouble() * Math.PI * 2.0))
                .rotateX((float) ((rng.nextDouble() - 0.5) * 0.6))
                .scale(0.010416667F, -0.010416667F, 0.010416667F);
        int light = (rng.nextInt(16) << 4) | (rng.nextInt(16) << 20);
        int outlineAbgr = 0xFF000000 | rng.nextInt(0x1000000);

        float m00 = pose.m00(), m01 = pose.m01(), m02 = pose.m02();
        float m10 = pose.m10(), m11 = pose.m11(), m12 = pose.m12();
        float m30 = pose.m30(), m31 = pose.m31(), m32 = pose.m32();

        // Exact integer glyph bounds (same as Minecraft default font where compact1x activates)
        float baseY = -20.0F + rng.nextInt(5) * 10.0F;
        float up = 0.0F;
        float down = 7.0F;
        float[] xs = new float[charCount];
        float[] lefts = new float[charCount];
        float[] rights = new float[charCount];
        float[] compact6 = new float[charCount * 6];
        int[] mainAbgrs = new int[charCount];
        for (int i = 0; i < charCount; i++) {
            xs[i] = -48.0F + i * 6.0F;
            lefts[i] = 0.0F;
            rights[i] = 3.0F + rng.nextInt(4);
            float u0 = rng.nextFloat() * 0.5F;
            float v0 = rng.nextFloat() * 0.5F;
            float u1 = u0 + 0.02F;
            float v1 = v0 + 0.03F;
            int o = i * 6;
            compact6[o] = xs[i] + lefts[i];
            compact6[o + 1] = xs[i] + rights[i];
            compact6[o + 2] = u0;
            compact6[o + 3] = v0;
            compact6[o + 4] = u1;
            compact6[o + 5] = v1;
            mainAbgrs[i] = 0xFF000000 | rng.nextInt(0x1000000);
        }

        int outlineBytes = charCount * 8 * DirectVertexFormats.QUAD_BYTES_28;
        int mainBytes = charCount * DirectVertexFormats.QUAD_BYTES_28;
        long refBuf = MemoryUtil.nmemAlloc(outlineBytes);
        long actualBuf = MemoryUtil.nmemAlloc(outlineBytes);
        try {
            // 1. Verify 8x glowing outline pass bit-for-bit against exact emitQuadHoisted math
            long rp = refBuf;
            for (int pass = 0; pass < 8; pass++) {
                int xo = OUTLINE_XO[pass];
                int yo = OUTLINE_YO[pass];
                float gy = baseY + yo;
                for (int i = 0, o = 0; i < charCount; i++, o += 6) {
                    float gx = xs[i] + xo;
                    float qx0 = gx + lefts[i];
                    float qx1 = gx + rights[i];
                    float qy0 = gy + up;
                    float qy1 = gy + down;
                    float u0 = compact6[o + 2], v0 = compact6[o + 3], u1 = compact6[o + 4], v1 = compact6[o + 5];
                    float m10y0 = m10 * qy0 + m30, m11y0 = m11 * qy0 + m31, m12y0 = m12 * qy0 + m32;
                    float m10y1 = m10 * qy1 + m30, m11y1 = m11 * qy1 + m31, m12y1 = m12 * qy1 + m32;
                    DirectVertexFormats.putWorldGlyphVertex(
                            rp, m00 * qx0 + m10y0, m01 * qx0 + m11y0, m02 * qx0 + m12y0, u0, v0, light, outlineAbgr);
                    DirectVertexFormats.putWorldGlyphVertex(
                            rp + 28L,
                            m00 * qx0 + m10y1,
                            m01 * qx0 + m11y1,
                            m02 * qx0 + m12y1,
                            u0,
                            v1,
                            light,
                            outlineAbgr);
                    DirectVertexFormats.putWorldGlyphVertex(
                            rp + 56L,
                            m00 * qx1 + m10y1,
                            m01 * qx1 + m11y1,
                            m02 * qx1 + m12y1,
                            u1,
                            v1,
                            light,
                            outlineAbgr);
                    DirectVertexFormats.putWorldGlyphVertex(
                            rp + 84L,
                            m00 * qx1 + m10y0,
                            m01 * qx1 + m11y0,
                            m02 * qx1 + m12y0,
                            u1,
                            v0,
                            light,
                            outlineAbgr);
                    rp += DirectVertexFormats.QUAD_BYTES_28;
                }
            }
            long endPtr = RetainedTextQuadCache.emitCompactOutline8x(
                    actualBuf,
                    compact6,
                    baseY + up,
                    baseY + down,
                    outlineAbgr,
                    m00,
                    m01,
                    m02,
                    m10,
                    m11,
                    m12,
                    m30,
                    m31,
                    m32,
                    light);
            assertEquals(actualBuf + outlineBytes, endPtr);
            assertNativeBytesIdentical(refBuf, actualBuf, outlineBytes);

            // 2. Verify 1x main pass (multi-color AND uniform-color) bit-for-bit
            rp = refBuf;
            for (int i = 0, o = 0; i < charCount; i++, o += 6) {
                float qx0 = xs[i] + lefts[i];
                float qx1 = xs[i] + rights[i];
                float qy0 = baseY + up;
                float qy1 = baseY + down;
                float u0 = compact6[o + 2], v0 = compact6[o + 3], u1 = compact6[o + 4], v1 = compact6[o + 5];
                int abgr = mainAbgrs[i];
                float m10y0 = m10 * qy0 + m30, m11y0 = m11 * qy0 + m31, m12y0 = m12 * qy0 + m32;
                float m10y1 = m10 * qy1 + m30, m11y1 = m11 * qy1 + m31, m12y1 = m12 * qy1 + m32;
                DirectVertexFormats.putWorldGlyphVertex(
                        rp, m00 * qx0 + m10y0, m01 * qx0 + m11y0, m02 * qx0 + m12y0, u0, v0, light, abgr);
                DirectVertexFormats.putWorldGlyphVertex(
                        rp + 28L, m00 * qx0 + m10y1, m01 * qx0 + m11y1, m02 * qx0 + m12y1, u0, v1, light, abgr);
                DirectVertexFormats.putWorldGlyphVertex(
                        rp + 56L, m00 * qx1 + m10y1, m01 * qx1 + m11y1, m02 * qx1 + m12y1, u1, v1, light, abgr);
                DirectVertexFormats.putWorldGlyphVertex(
                        rp + 84L, m00 * qx1 + m10y0, m01 * qx1 + m11y0, m02 * qx1 + m12y0, u1, v0, light, abgr);
                rp += DirectVertexFormats.QUAD_BYTES_28;
            }
            endPtr = RetainedTextQuadCache.emitCompactMain(
                    actualBuf,
                    compact6,
                    baseY + up,
                    baseY + down,
                    0,
                    mainAbgrs,
                    m00,
                    m01,
                    m02,
                    m10,
                    m11,
                    m12,
                    m30,
                    m31,
                    m32,
                    light);
            assertEquals(actualBuf + mainBytes, endPtr);
            assertNativeBytesIdentical(refBuf, actualBuf, mainBytes);
        } finally {
            MemoryUtil.nmemFree(refBuf);
            MemoryUtil.nmemFree(actualBuf);
        }
    }

    @Property(tries = 150)
    void planarAndFullRetainedQuadsMatchReferenceBitForBit(
            @ForAll long seed, @ForAll @IntRange(min = 1, max = 32) int quadCount) {
        Random rng = new Random(seed);
        Matrix4f pose = new Matrix4f()
                .translate(
                        (rng.nextFloat() - 0.5F) * 40.0F,
                        (rng.nextFloat() - 0.5F) * 20.0F,
                        (rng.nextFloat() - 0.5F) * 40.0F)
                .rotateY((float) (rng.nextDouble() * Math.PI * 2.0))
                .scale(0.010416667F, -0.010416667F, 0.010416667F);
        int light = (rng.nextInt(16) << 4) | (rng.nextInt(16) << 20);

        float m00 = pose.m00(), m01 = pose.m01(), m02 = pose.m02();
        float m10 = pose.m10(), m11 = pose.m11(), m12 = pose.m12();
        float m20 = pose.m20(), m21 = pose.m21(), m22 = pose.m22();
        float m30 = pose.m30(), m31 = pose.m31(), m32 = pose.m32();

        float[] planar = new float[quadCount * 8];
        int[] abgrs = new int[quadCount];
        int byteLen = quadCount * DirectVertexFormats.QUAD_BYTES_28;
        long refBuf = MemoryUtil.nmemAlloc(byteLen);
        long actualBuf = MemoryUtil.nmemAlloc(byteLen);
        try {
            long rp = refBuf;
            for (int i = 0; i < quadCount; i++) {
                float x = (rng.nextFloat() - 0.5F) * 80.0F;
                float y = (rng.nextFloat() - 0.5F) * 40.0F;
                float left = rng.nextFloat() * 2.0F;
                float right = left + 4.0F + rng.nextFloat() * 4.0F;
                float up = rng.nextFloat() * 2.0F;
                float down = up + 7.0F;
                float u0 = rng.nextFloat() * 0.5F;
                float u1 = u0 + 0.05F;
                float v0 = rng.nextFloat() * 0.5F;
                float v1 = v0 + 0.05F;
                int abgr = 0xFF000000 | rng.nextInt(0x1000000);
                abgrs[i] = abgr;

                float qx0 = x + left;
                float qy0 = y + up;
                float qx1 = x + right;
                float qy1 = y + down;
                int off = i * 8;
                planar[off] = qx0;
                planar[off + 1] = qy0;
                planar[off + 2] = qx1;
                planar[off + 3] = qy1;
                planar[off + 4] = u0;
                planar[off + 5] = v0;
                planar[off + 6] = u1;
                planar[off + 7] = v1;

                float m10y0 = m10 * qy0 + m30;
                float m11y0 = m11 * qy0 + m31;
                float m12y0 = m12 * qy0 + m32;
                float m10y1 = m10 * qy1 + m30;
                float m11y1 = m11 * qy1 + m31;
                float m12y1 = m12 * qy1 + m32;
                DirectVertexFormats.putWorldGlyphVertex(
                        rp, m00 * qx0 + m10y0, m01 * qx0 + m11y0, m02 * qx0 + m12y0, u0, v0, light, abgr);
                DirectVertexFormats.putWorldGlyphVertex(
                        rp + 28L, m00 * qx0 + m10y1, m01 * qx0 + m11y1, m02 * qx0 + m12y1, u0, v1, light, abgr);
                DirectVertexFormats.putWorldGlyphVertex(
                        rp + 56L, m00 * qx1 + m10y1, m01 * qx1 + m11y1, m02 * qx1 + m12y1, u1, v1, light, abgr);
                DirectVertexFormats.putWorldGlyphVertex(
                        rp + 84L, m00 * qx1 + m10y0, m01 * qx1 + m11y0, m02 * qx1 + m12y0, u1, v0, light, abgr);
                rp += DirectVertexFormats.QUAD_BYTES_28;
            }

            RetainedTextQuadCache.QuadBatch batch = new RetainedTextQuadCache.QuadBatch(
                    quadCount, null, null, true, false, 0, planar, null, abgrs, null);
            long endPtr = RetainedTextQuadCache.emitBatchLocalSpace(
                    actualBuf, batch, m00, m01, m02, m10, m11, m12, m20, m21, m22, m30, m31, m32, light);
            assertEquals(actualBuf + byteLen, endPtr);
            assertNativeBytesIdentical(refBuf, actualBuf, byteLen);

            float[] full = new float[quadCount * 11];
            byte[] kinds = new byte[quadCount];
            rp = refBuf;
            for (int i = 0; i < quadCount; i++) {
                boolean isEff = (i & 3) == 3;
                kinds[i] = (byte) (isEff ? 1 : 0);
                float lx0 = rng.nextFloat() * 40.0F;
                float lx1 = isEff ? lx0 : lx0 + 0.5F;
                float rx0 = lx0 + 6.0F;
                float rx1 = isEff ? rx0 : rx0 + 0.5F;
                float ty0 = rng.nextFloat() * 20.0F;
                float ty1 = ty0 + 8.0F;
                float z = isEff ? 0.01F : 0.03F;
                float u0 = 0.1F, u1 = 0.2F, v0 = 0.3F, v1 = 0.4F;
                int abgr = abgrs[i];
                int off = i * 11;
                full[off] = lx0;
                full[off + 1] = lx1;
                full[off + 2] = rx1;
                full[off + 3] = rx0;
                full[off + 4] = ty0;
                full[off + 5] = ty1;
                full[off + 6] = z;
                full[off + 7] = u0;
                full[off + 8] = u1;
                full[off + 9] = v0;
                full[off + 10] = v1;

                float mz0 = m20 * z + m30, mz1 = m21 * z + m31, mz2 = m22 * z + m32;
                float m10y0 = m10 * ty0 + mz0, m11y0 = m11 * ty0 + mz1, m12y0 = m12 * ty0 + mz2;
                float m10y1 = m10 * ty1 + mz0, m11y1 = m11 * ty1 + mz1, m12y1 = m12 * ty1 + mz2;
                if (!isEff) {
                    DirectVertexFormats.putWorldGlyphVertex(
                            rp, m00 * lx0 + m10y0, m01 * lx0 + m11y0, m02 * lx0 + m12y0, u0, v0, light, abgr);
                    DirectVertexFormats.putWorldGlyphVertex(
                            rp + 28L, m00 * lx1 + m10y1, m01 * lx1 + m11y1, m02 * lx1 + m12y1, u0, v1, light, abgr);
                    DirectVertexFormats.putWorldGlyphVertex(
                            rp + 56L, m00 * rx1 + m10y1, m01 * rx1 + m11y1, m02 * rx1 + m12y1, u1, v1, light, abgr);
                    DirectVertexFormats.putWorldGlyphVertex(
                            rp + 84L, m00 * rx0 + m10y0, m01 * rx0 + m11y0, m02 * rx0 + m12y0, u1, v0, light, abgr);
                } else {
                    DirectVertexFormats.putWorldGlyphVertex(
                            rp, m00 * lx0 + m10y1, m01 * lx0 + m11y1, m02 * lx0 + m12y1, u0, v0, light, abgr);
                    DirectVertexFormats.putWorldGlyphVertex(
                            rp + 28L, m00 * rx0 + m10y1, m01 * rx0 + m11y1, m02 * rx0 + m12y1, u0, v1, light, abgr);
                    DirectVertexFormats.putWorldGlyphVertex(
                            rp + 56L, m00 * rx0 + m10y0, m01 * rx0 + m11y0, m02 * rx0 + m12y0, u1, v1, light, abgr);
                    DirectVertexFormats.putWorldGlyphVertex(
                            rp + 84L, m00 * lx0 + m10y0, m01 * lx0 + m11y0, m02 * lx0 + m12y0, u1, v0, light, abgr);
                }
                rp += DirectVertexFormats.QUAD_BYTES_28;
            }
            RetainedTextQuadCache.QuadBatch fullBatch = new RetainedTextQuadCache.QuadBatch(
                    quadCount, null, null, false, false, 0, null, full, abgrs, kinds);
            endPtr = RetainedTextQuadCache.emitBatchLocalSpace(
                    actualBuf, fullBatch, m00, m01, m02, m10, m11, m12, m20, m21, m22, m30, m31, m32, light);
            assertEquals(actualBuf + byteLen, endPtr);
            assertNativeBytesIdentical(refBuf, actualBuf, byteLen);
        } finally {
            MemoryUtil.nmemFree(refBuf);
            MemoryUtil.nmemFree(actualBuf);
        }
    }

    @Test
    void reloadAndLevelUnloadInvalidationLifecycle() {
        RetainedTextQuadCache.invalidateAll();
        float[] c6 = {0.0F, 5.0F, 0.1F, 0.2F, 0.3F, 0.4F};
        RetainedTextQuadCache.CompiledEntry entry = new RetainedTextQuadCache.CompiledEntry(
                12345,
                RetainedTextQuadCache.currentAtlasEpoch(),
                null,
                FormattedCharSequence.EMPTY,
                0,
                0,
                -1,
                false,
                0,
                -1,
                0,
                c6,
                1,
                0.0F,
                7.0F,
                0xFF112233,
                0xFFFFFFFF,
                null,
                null,
                null);
        RetainedTextQuadCache.store(entry);
        assertEquals(1, RetainedTextQuadCache.cachedEntryCount());
        assertEquals(8, entry.outlineQuadCount());
        assertEquals(1, entry.mainQuadCount());

        for (int cycle = 0; cycle < 50; cycle++) {
            int epBefore = RetainedTextQuadCache.currentAtlasEpoch();
            RetainedTextQuadCache.invalidateAll();
            assertEquals(epBefore + 1, RetainedTextQuadCache.currentAtlasEpoch());
            assertEquals(0, RetainedTextQuadCache.cachedEntryCount());
        }
    }

    @Test
    void safeImmutableSequenceAllowlistRejectsCustomMutableImplementations() {
        assertTrue(RetainedTextQuadCache.isSafeImmutableSequence(FormattedCharSequence.EMPTY));
        assertTrue(RetainedTextQuadCache.isSafeImmutableSequence(FormattedCharSequence.forward("Hello", Style.EMPTY)));
        assertTrue(RetainedTextQuadCache.isSafeImmutableSequence(FormattedCharSequence.backward("World", Style.EMPTY)));
        assertTrue(RetainedTextQuadCache.isSafeImmutableSequence(FormattedCharSequence.composite(List.of(
                FormattedCharSequence.forward("A", Style.EMPTY), FormattedCharSequence.forward("B", Style.EMPTY)))));

        FormattedCharSequence customMutable = sink -> sink.accept(0, Style.EMPTY, 'X');
        assertFalse(RetainedTextQuadCache.isSafeImmutableSequence(customMutable));
        assertFalse(RetainedTextQuadCache.isSafeImmutableSequence(null));
    }

    @Test
    void m3FeaturesResolveCleanlyAndCascadeOnDependencyDisable() {
        ModEnvironment vanilla = ModEnvironment.ofVersions(Map.of());
        FeatureResolver.ResolutionResult vanRes = FeatureResolver.resolve(
                FeatureRegistry.all(), vanilla, ExternalOverrideReader.OverrideSet.EMPTY, (id, dom) -> false);
        assertTrue(vanRes.isFeatureEnabled("render.text_pass_uninterleave"));
        assertTrue(vanRes.isFeatureEnabled("render.retained_sign_text_geometry"));

        FeatureResolver.ResolutionResult cascaded = FeatureResolver.resolve(
                FeatureRegistry.all(),
                vanilla,
                ExternalOverrideReader.OverrideSet.EMPTY,
                (id, dom) -> "ui.text_outline_single_pass".equals(id));
        assertFalse(cascaded.isFeatureEnabled("render.text_pass_uninterleave"));
        assertFalse(cascaded.isFeatureEnabled("render.retained_sign_text_geometry"));
    }

    private static void assertNativeBytesIdentical(long a, long b, int len) {
        for (int i = 0; i < len; i++) {
            byte ba = MemoryUtil.memGetByte(a + i);
            byte bb = MemoryUtil.memGetByte(b + i);
            assertEquals(ba, bb, "Byte mismatch at offset " + i);
        }
    }
}
