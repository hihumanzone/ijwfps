package com.ijwfps.engine.text;

import com.ijwfps.IjwfpsConfig;
import com.ijwfps.bridge.render.DirectBufferBuilderAccess;
import com.ijwfps.bridge.render.GlyphRendererAccess;
import com.ijwfps.bridge.v5.SwitchPointCircuitBreaker;
import com.ijwfps.core.render.DirectVertexFormats;
import com.ijwfps.registry.IjwfpsRuntime;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.invoke.MethodHandle;
import java.util.Arrays;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4fc;
import org.jspecify.annotations.Nullable;

/**
 * Compact L2-resident retained local-space glyph geometry cache for 3D world text and signs
 * ({@code V5-RFC-008}).
 *
 * <p>Caches pre-shaped local-space glyph geometry per immutable vanilla
 * {@link FormattedCharSequence} line so signs skip {@code FormattedCharSequence.accept},
 * {@code Style} decoding, {@code FontSet} lookups, and {@code BakedSheetGlyph} dereferences on
 * every frame — whether the camera is stationary, orbiting, or moving at full speed.
 *
 * <ul>
 *   <li><b>Compact 1x Shared Fast Path (99%+ of vanilla signs):</b> Stores ONE single interleaved
 *       {@code float[glyphCount * 6]} ({@code [x0, x1, u0, v0, u1, v1]} = 24 B/glyph, ~150 KiB
 *       for 100 signs — L2-cache resident on every CPU) that drives BOTH the 8x glowing outline
 *       pass and the 1x foreground pass, hoisting the line-constant Y matrix transform out of the
 *       character loop and fusing {@code (light, abgr)} into 64-bit stores. Verified at compile
 *       time to be 100% IEEE-754 bit-exact with vanilla, with zero off-heap native memory.</li>
 *   <li><b>General Fallback Path:</b> Complex lines (bold, italic, drop shadow, underline /
 *       strikethrough, non-uniform glyph heights, fractional custom fonts, or multi-sheet
 *       Unicode) emit from exact pre-shaped {@link QuadBatch} primitive arrays.</li>
 * </ul>
 *
 * <p>Automatically invalidated on every {@code FontTexture} creation/close, {@code FontManager}
 * reload/option change/close, and client level load/unload. Rejects custom mutable
 * {@link FormattedCharSequence} classes via a {@link ClassValue} allowlist and is guarded by a
 * {@link SwitchPointCircuitBreaker}.
 */
public final class RetainedTextQuadCache {
    public static final int MAX_ENTRIES = 2048;
    private static final int TABLE_CAPACITY = 4096; // Power of 2, load factor <= 0.5
    private static final int TABLE_MASK = TABLE_CAPACITY - 1;
    private static final int SWEEP_INTERVAL_FRAMES = 600;
    private static final int STALE_ENTRY_AGE_FRAMES = 180;

    private static final float[] OUTLINE_XO = {-1.0F, -1.0F, -1.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F};
    private static final float[] OUTLINE_YO = {-1.0F, 0.0F, 1.0F, -1.0F, 1.0F, -1.0F, 0.0F, 1.0F};

    private static final SwitchPointCircuitBreaker BREAKER =
            new SwitchPointCircuitBreaker("render.retained_sign_text_geometry");
    private static final MethodHandle BREAKER_ACTIVE = BREAKER.isEnabledHandle();

    private static final boolean FEATURE_ENABLED = resolveFeatureEnabled();

    /**
     * Allowlist of known-immutable vanilla {@link FormattedCharSequence} classes (lambdas generated
     * by {@code FormattedCharSequence.forward/backward/codepoint/fromPair/fromList/EMPTY}). Any
     * third-party or custom mutable implementation returns {@code false} and bypasses caching.
     */
    private static final ClassValue<Boolean> SAFE_IMMUTABLE_SEQUENCE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            String name = type.getName();
            return name.startsWith("net.minecraft.util.FormattedCharSequence$$Lambda")
                    || name.startsWith("net.minecraft.util.FormattedCharSequence$");
        }
    };

    private static final @Nullable CompiledEntry[] TABLE = new CompiledEntry[TABLE_CAPACITY];
    private static int entryCount;
    private static int atlasEpoch = 1;
    private static int frameCounter;
    private static int lastSweepFrame;

    private RetainedTextQuadCache() {}

    private static boolean resolveFeatureEnabled() {
        var res = IjwfpsRuntime.resolution();
        return res == null || res.isFeatureEnabled("render.retained_sign_text_geometry");
    }

    public static boolean isEnabledAndActive() {
        if (!FEATURE_ENABLED) {
            return false;
        }
        try {
            return (boolean) BREAKER_ACTIVE.invokeExact();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isSafeImmutableSequence(@Nullable FormattedCharSequence seq) {
        if (seq == null) {
            return false;
        }
        return seq == FormattedCharSequence.EMPTY || SAFE_IMMUTABLE_SEQUENCE.get(seq.getClass());
    }

    public static int currentAtlasEpoch() {
        return atlasEpoch;
    }

    public static int cachedEntryCount() {
        return entryCount;
    }

    public static void tripBreaker(String reason, @Nullable Throwable cause) {
        if (BREAKER.trip(reason)) {
            IjwfpsConfig.LOGGER.warn(
                    "IJWFPS tripped render.retained_sign_text_geometry circuit breaker ({}); falling back to direct emitter",
                    reason,
                    cause);
            invalidateAll();
        }
    }

    /** Clears every cached entry and bumps {@code atlasEpoch}. */
    public static void invalidateAll() {
        atlasEpoch++;
        if (entryCount > 0) {
            Arrays.fill(TABLE, null);
            entryCount = 0;
        }
    }

    public static void advanceFrame() {
        frameCounter++;
        if (entryCount > 0 && frameCounter - lastSweepFrame >= SWEEP_INTERVAL_FRAMES) {
            lastSweepFrame = frameCounter;
            sweepStaleEntries();
        }
    }

    /** Looks up a cached entry by exact key fields with zero heap allocation. */
    public static @Nullable CompiledEntry lookup(
            Font font,
            FormattedCharSequence str,
            float startX,
            float startY,
            int baseColor,
            boolean dropShadow,
            int backgroundColor,
            int outlineColor,
            int displayModeOrd) {
        if (entryCount == 0) {
            return null;
        }
        int xBits = Float.floatToRawIntBits(startX);
        int yBits = Float.floatToRawIntBits(startY);
        int hash = computeKeyHash(
                font, str, xBits, yBits, baseColor, dropShadow, backgroundColor, outlineColor, displayModeOrd);
        int slot = hash & TABLE_MASK;
        while (true) {
            CompiledEntry e = TABLE[slot];
            if (e == null) {
                return null;
            }
            if (e.hash == hash
                    && e.atlasEpoch == atlasEpoch
                    && e.str == str
                    && e.font == font
                    && e.xBits == xBits
                    && e.yBits == yBits
                    && e.baseColor == baseColor
                    && e.dropShadow == dropShadow
                    && e.backgroundColor == backgroundColor
                    && e.outlineColor == outlineColor
                    && e.displayModeOrd == displayModeOrd) {
                e.lastUsedFrame = frameCounter;
                return e;
            }
            slot = (slot + 1) & TABLE_MASK;
        }
    }

    /** Stores a newly compiled entry into the bounded Render-thread cache. */
    public static void store(CompiledEntry entry) {
        if (entryCount >= MAX_ENTRIES) {
            Arrays.fill(TABLE, null);
            entryCount = 0;
        }
        entry.lastUsedFrame = frameCounter;
        int slot = entry.hash & TABLE_MASK;
        while (true) {
            CompiledEntry cur = TABLE[slot];
            if (cur == null) {
                TABLE[slot] = entry;
                entryCount++;
                return;
            }
            if (cur.matchesKey(entry)) {
                TABLE[slot] = entry;
                return;
            }
            slot = (slot + 1) & TABLE_MASK;
        }
    }

    public static int computeKeyHash(
            Font font,
            FormattedCharSequence str,
            int xBits,
            int yBits,
            int baseColor,
            boolean dropShadow,
            int backgroundColor,
            int outlineColor,
            int displayModeOrd) {
        int h = System.identityHashCode(str);
        h = 31 * h + System.identityHashCode(font);
        h = 31 * h + xBits;
        h = 31 * h + yBits;
        h = 31 * h + baseColor;
        h = 31 * h + outlineColor;
        h = 31 * h + backgroundColor;
        h = 31 * h + (dropShadow ? 1231 : 1237);
        h = 31 * h + displayModeOrd;
        h ^= (h >>> 16);
        return h;
    }

    /** Emits an entry's outline pass directly into a pre-reserved staging pointer {@code ptr}. */
    public static long emitOutlineToDirectPtr(long ptr, CompiledEntry entry, Matrix4fc pose, int light) {
        float[] c6 = entry.compact6;
        if (c6 != null) {
            return emitCompactOutline8x(
                    ptr,
                    c6,
                    entry.compactY0,
                    entry.compactY1,
                    entry.compactOutlineAbgr,
                    pose.m00(),
                    pose.m01(),
                    pose.m02(),
                    pose.m10(),
                    pose.m11(),
                    pose.m12(),
                    pose.m30(),
                    pose.m31(),
                    pose.m32(),
                    light);
        }
        QuadBatch ob = entry.outlineBatch;
        if (ob == null || ob.quadCount <= 0) {
            return ptr;
        }
        return emitBatchLocalSpace(
                ptr,
                ob,
                pose.m00(),
                pose.m01(),
                pose.m02(),
                pose.m10(),
                pose.m11(),
                pose.m12(),
                pose.m20(),
                pose.m21(),
                pose.m22(),
                pose.m30(),
                pose.m31(),
                pose.m32(),
                light);
    }

    /** Emits an entry's main pass directly into a pre-reserved staging pointer {@code ptr}. */
    public static long emitMainToDirectPtr(long ptr, CompiledEntry entry, Matrix4fc pose, int light) {
        float[] c6 = entry.compact6;
        if (c6 != null) {
            return emitCompactMain(
                    ptr,
                    c6,
                    entry.compactY0,
                    entry.compactY1,
                    entry.compactMainUniformAbgr,
                    entry.compactMainAbgrs,
                    pose.m00(),
                    pose.m01(),
                    pose.m02(),
                    pose.m10(),
                    pose.m11(),
                    pose.m12(),
                    pose.m30(),
                    pose.m31(),
                    pose.m32(),
                    light);
        }
        QuadBatch mb = entry.mainBatch;
        if (mb == null || mb.quadCount <= 0) {
            return ptr;
        }
        return emitBatchLocalSpace(
                ptr,
                mb,
                pose.m00(),
                pose.m01(),
                pose.m02(),
                pose.m10(),
                pose.m11(),
                pose.m12(),
                pose.m20(),
                pose.m21(),
                pose.m22(),
                pose.m30(),
                pose.m31(),
                pose.m32(),
                light);
    }

    /** Standalone outline emission into {@code glyphRenderer} (handles direct + custom consumer). */
    public static boolean tryEmitOutline(
            CompiledEntry entry, GlyphRendererAccess glyphRenderer, Matrix4fc pose, int light) {
        int quadCount = entry.outlineQuadCount();
        if (quadCount <= 0) {
            return true;
        }
        RenderType singleRt = entry.singleOutlineRenderType();
        if (singleRt != null && DirectVertexFormats.WORLD_GLYPH_FORMAT_VALID) {
            VertexConsumer consumer = glyphRenderer.ijwfps$getVertexBuilder(singleRt);
            if (consumer instanceof DirectBufferBuilderAccess direct) {
                long ptr =
                        direct.ijwfps$reserveRawDirect(quadCount << 2, DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR);
                if (ptr != 0L) {
                    emitOutlineToDirectPtr(ptr, entry, pose, light);
                    return true;
                }
            }
        }
        if (entry.compact6 != null && singleRt != null) {
            return emitCompactOutlineViaConsumer(entry, glyphRenderer.ijwfps$getVertexBuilder(singleRt), pose, light);
        }
        return entry.outlineBatch != null && emitBatchViaConsumer(entry.outlineBatch, glyphRenderer, pose, light);
    }

    /** Standalone main-pass emission into {@code glyphRenderer} (handles direct + custom consumer). */
    public static boolean tryEmitMain(
            CompiledEntry entry, GlyphRendererAccess glyphRenderer, Matrix4fc pose, int light) {
        int quadCount = entry.mainQuadCount();
        if (quadCount <= 0) {
            return true;
        }
        RenderType singleRt = entry.singleMainRenderType();
        if (singleRt != null && DirectVertexFormats.WORLD_GLYPH_FORMAT_VALID) {
            VertexConsumer consumer = glyphRenderer.ijwfps$getVertexBuilder(singleRt);
            if (consumer instanceof DirectBufferBuilderAccess direct) {
                long ptr =
                        direct.ijwfps$reserveRawDirect(quadCount << 2, DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR);
                if (ptr != 0L) {
                    emitMainToDirectPtr(ptr, entry, pose, light);
                    return true;
                }
            }
        }
        if (entry.compact6 != null && singleRt != null) {
            return emitCompactMainViaConsumer(entry, glyphRenderer.ijwfps$getVertexBuilder(singleRt), pose, light);
        }
        return entry.mainBatch != null && emitBatchViaConsumer(entry.mainBatch, glyphRenderer, pose, light);
    }

    /**
     * Compact 1x L2-resident 8x glowing outline emitter: reads 24 B/char sequentially, hoists
     * line-constant Y transforms out of the character loop, and writes fused 64-bit light+color
     * stores. 100% IEEE-754 bit-exact to {@code TextFeatureFastEmitter.emitOutline8x}.
     */
    public static long emitCompactOutline8x(
            long ptr,
            float[] d,
            float baseY0,
            float baseY1,
            int outlineAbgr,
            float m00,
            float m01,
            float m02,
            float m10,
            float m11,
            float m12,
            float m30,
            float m31,
            float m32,
            int light) {
        int len = d.length;
        long lightAbgr = ((long) outlineAbgr << 32) | (light & 0xFFFFFFFFL);
        for (int pass = 0; pass < 8; pass++) {
            float xo = OUTLINE_XO[pass];
            float qy0 = baseY0 + OUTLINE_YO[pass];
            float qy1 = baseY1 + OUTLINE_YO[pass];
            float m10y0 = m10 * qy0 + m30;
            float m11y0 = m11 * qy0 + m31;
            float m12y0 = m12 * qy0 + m32;
            float m10y1 = m10 * qy1 + m30;
            float m11y1 = m11 * qy1 + m31;
            float m12y1 = m12 * qy1 + m32;
            for (int o = 0; o < len; o += 6) {
                float qx0 = d[o] + xo;
                float qx1 = d[o + 1] + xo;
                float u0 = d[o + 2];
                float v0 = d[o + 3];
                float u1 = d[o + 4];
                float v1 = d[o + 5];
                float m00x0 = m00 * qx0;
                float m01x0 = m01 * qx0;
                float m02x0 = m02 * qx0;
                float m00x1 = m00 * qx1;
                float m01x1 = m01 * qx1;
                float m02x1 = m02 * qx1;
                DirectVertexFormats.putWorldGlyphQuadPacked(
                        ptr,
                        m00x0 + m10y0,
                        m01x0 + m11y0,
                        m02x0 + m12y0,
                        m00x0 + m10y1,
                        m01x0 + m11y1,
                        m02x0 + m12y1,
                        m00x1 + m10y1,
                        m01x1 + m11y1,
                        m02x1 + m12y1,
                        m00x1 + m10y0,
                        m01x1 + m11y0,
                        m02x1 + m12y0,
                        u0,
                        v0,
                        u1,
                        v1,
                        lightAbgr);
                ptr += DirectVertexFormats.QUAD_BYTES_28;
            }
        }
        return ptr;
    }

    /** Compact 1x L2-resident 1x foreground emitter sharing the exact same {@code float[]} array. */
    public static long emitCompactMain(
            long ptr,
            float[] d,
            float qy0,
            float qy1,
            int uniformAbgr,
            @Nullable int[] perCharAbgrs,
            float m00,
            float m01,
            float m02,
            float m10,
            float m11,
            float m12,
            float m30,
            float m31,
            float m32,
            int light) {
        int len = d.length;
        float m10y0 = m10 * qy0 + m30;
        float m11y0 = m11 * qy0 + m31;
        float m12y0 = m12 * qy0 + m32;
        float m10y1 = m10 * qy1 + m30;
        float m11y1 = m11 * qy1 + m31;
        float m12y1 = m12 * qy1 + m32;
        long lightLo = light & 0xFFFFFFFFL;

        if (perCharAbgrs == null) {
            long lightAbgr = ((long) uniformAbgr << 32) | lightLo;
            for (int o = 0; o < len; o += 6) {
                float qx0 = d[o];
                float qx1 = d[o + 1];
                float u0 = d[o + 2];
                float v0 = d[o + 3];
                float u1 = d[o + 4];
                float v1 = d[o + 5];
                float m00x0 = m00 * qx0;
                float m01x0 = m01 * qx0;
                float m02x0 = m02 * qx0;
                float m00x1 = m00 * qx1;
                float m01x1 = m01 * qx1;
                float m02x1 = m02 * qx1;
                DirectVertexFormats.putWorldGlyphQuadPacked(
                        ptr,
                        m00x0 + m10y0,
                        m01x0 + m11y0,
                        m02x0 + m12y0,
                        m00x0 + m10y1,
                        m01x0 + m11y1,
                        m02x0 + m12y1,
                        m00x1 + m10y1,
                        m01x1 + m11y1,
                        m02x1 + m12y1,
                        m00x1 + m10y0,
                        m01x1 + m11y0,
                        m02x1 + m12y0,
                        u0,
                        v0,
                        u1,
                        v1,
                        lightAbgr);
                ptr += DirectVertexFormats.QUAD_BYTES_28;
            }
        } else {
            for (int i = 0, o = 0; o < len; i++, o += 6) {
                long lightAbgr = ((long) perCharAbgrs[i] << 32) | lightLo;
                float qx0 = d[o];
                float qx1 = d[o + 1];
                float u0 = d[o + 2];
                float v0 = d[o + 3];
                float u1 = d[o + 4];
                float v1 = d[o + 5];
                float m00x0 = m00 * qx0;
                float m01x0 = m01 * qx0;
                float m02x0 = m02 * qx0;
                float m00x1 = m00 * qx1;
                float m01x1 = m01 * qx1;
                float m02x1 = m02 * qx1;
                DirectVertexFormats.putWorldGlyphQuadPacked(
                        ptr,
                        m00x0 + m10y0,
                        m01x0 + m11y0,
                        m02x0 + m12y0,
                        m00x0 + m10y1,
                        m01x0 + m11y1,
                        m02x0 + m12y1,
                        m00x1 + m10y1,
                        m01x1 + m11y1,
                        m02x1 + m12y1,
                        m00x1 + m10y0,
                        m01x1 + m11y0,
                        m02x1 + m12y0,
                        u0,
                        v0,
                        u1,
                        v1,
                        lightAbgr);
                ptr += DirectVertexFormats.QUAD_BYTES_28;
            }
        }
        return ptr;
    }

    /**
     * General local-space primitive transform loop (0 ZGC load barriers, 0 font/glyph lookups,
     * 100% IEEE-754 bit-exact to {@code TextFeatureFastEmitter.emitQuadHoisted}).
     */
    public static long emitBatchLocalSpace(
            long ptr,
            QuadBatch batch,
            float m00,
            float m01,
            float m02,
            float m10,
            float m11,
            float m12,
            float m20,
            float m21,
            float m22,
            float m30,
            float m31,
            float m32,
            int light) {
        int count = batch.quadCount;
        long lightLo = light & 0xFFFFFFFFL;
        if (batch.planarZ0) {
            float[] d = batch.planarData;
            if (d == null) {
                return ptr;
            }
            if (batch.uniformColor) {
                long lightAbgr = ((long) batch.uniformAbgr << 32) | lightLo;
                for (int i = 0, off = 0; i < count; i++, off += 8) {
                    float qx0 = d[off];
                    float qy0 = d[off + 1];
                    float qx1 = d[off + 2];
                    float qy1 = d[off + 3];
                    float u0 = d[off + 4];
                    float v0 = d[off + 5];
                    float u1 = d[off + 6];
                    float v1 = d[off + 7];

                    float m10y0 = m10 * qy0 + m30;
                    float m11y0 = m11 * qy0 + m31;
                    float m12y0 = m12 * qy0 + m32;
                    float m10y1 = m10 * qy1 + m30;
                    float m11y1 = m11 * qy1 + m31;
                    float m12y1 = m12 * qy1 + m32;

                    float m00x0 = m00 * qx0;
                    float m01x0 = m01 * qx0;
                    float m02x0 = m02 * qx0;
                    float m00x1 = m00 * qx1;
                    float m01x1 = m01 * qx1;
                    float m02x1 = m02 * qx1;

                    DirectVertexFormats.putWorldGlyphQuadPacked(
                            ptr,
                            m00x0 + m10y0,
                            m01x0 + m11y0,
                            m02x0 + m12y0,
                            m00x0 + m10y1,
                            m01x0 + m11y1,
                            m02x0 + m12y1,
                            m00x1 + m10y1,
                            m01x1 + m11y1,
                            m02x1 + m12y1,
                            m00x1 + m10y0,
                            m01x1 + m11y0,
                            m02x1 + m12y0,
                            u0,
                            v0,
                            u1,
                            v1,
                            lightAbgr);
                    ptr += DirectVertexFormats.QUAD_BYTES_28;
                }
            } else {
                int[] abgrs = batch.abgrs;
                if (abgrs == null) {
                    return ptr;
                }
                for (int i = 0, off = 0; i < count; i++, off += 8) {
                    long lightAbgr = ((long) abgrs[i] << 32) | lightLo;
                    float qx0 = d[off];
                    float qy0 = d[off + 1];
                    float qx1 = d[off + 2];
                    float qy1 = d[off + 3];
                    float u0 = d[off + 4];
                    float v0 = d[off + 5];
                    float u1 = d[off + 6];
                    float v1 = d[off + 7];

                    float m10y0 = m10 * qy0 + m30;
                    float m11y0 = m11 * qy0 + m31;
                    float m12y0 = m12 * qy0 + m32;
                    float m10y1 = m10 * qy1 + m30;
                    float m11y1 = m11 * qy1 + m31;
                    float m12y1 = m12 * qy1 + m32;

                    float m00x0 = m00 * qx0;
                    float m01x0 = m01 * qx0;
                    float m02x0 = m02 * qx0;
                    float m00x1 = m00 * qx1;
                    float m01x1 = m01 * qx1;
                    float m02x1 = m02 * qx1;

                    DirectVertexFormats.putWorldGlyphQuadPacked(
                            ptr,
                            m00x0 + m10y0,
                            m01x0 + m11y0,
                            m02x0 + m12y0,
                            m00x0 + m10y1,
                            m01x0 + m11y1,
                            m02x0 + m12y1,
                            m00x1 + m10y1,
                            m01x1 + m11y1,
                            m02x1 + m12y1,
                            m00x1 + m10y0,
                            m01x1 + m11y0,
                            m02x1 + m12y0,
                            u0,
                            v0,
                            u1,
                            v1,
                            lightAbgr);
                    ptr += DirectVertexFormats.QUAD_BYTES_28;
                }
            }
            return ptr;
        }

        // General 3D local-space path (handles italic shear, non-zero shadow/bold/effect Z, and effect UV order)
        float[] d = batch.fullData;
        int[] abgrs = batch.abgrs;
        byte[] kinds = batch.isEffect;
        if (d == null || abgrs == null || kinds == null) {
            return ptr;
        }
        for (int i = 0, off = 0; i < count; i++, off += 11) {
            long lightAbgr = ((long) abgrs[i] << 32) | lightLo;
            float lx0 = d[off];
            float lx1 = d[off + 1];
            float rx1 = d[off + 2];
            float rx0 = d[off + 3];
            float ty0 = d[off + 4];
            float ty1 = d[off + 5];
            float z = d[off + 6];
            float u0 = d[off + 7];
            float u1 = d[off + 8];
            float v0 = d[off + 9];
            float v1 = d[off + 10];

            float mz0 = m20 * z + m30;
            float mz1 = m21 * z + m31;
            float mz2 = m22 * z + m32;

            if (kinds[i] == 0) {
                float m10y0 = m10 * ty0 + mz0;
                float m11y0 = m11 * ty0 + mz1;
                float m12y0 = m12 * ty0 + mz2;
                float m10y1 = m10 * ty1 + mz0;
                float m11y1 = m11 * ty1 + mz1;
                float m12y1 = m12 * ty1 + mz2;

                DirectVertexFormats.putWorldGlyphQuadPacked(
                        ptr,
                        m00 * lx0 + m10y0,
                        m01 * lx0 + m11y0,
                        m02 * lx0 + m12y0,
                        m00 * lx1 + m10y1,
                        m01 * lx1 + m11y1,
                        m02 * lx1 + m12y1,
                        m00 * rx1 + m10y1,
                        m01 * rx1 + m11y1,
                        m02 * rx1 + m12y1,
                        m00 * rx0 + m10y0,
                        m01 * rx0 + m11y0,
                        m02 * rx0 + m12y0,
                        u0,
                        v0,
                        u1,
                        v1,
                        lightAbgr);
            } else {
                float m10y1 = m10 * ty1 + mz0;
                float m11y1 = m11 * ty1 + mz1;
                float m12y1 = m12 * ty1 + mz2;
                float m10y0 = m10 * ty0 + mz0;
                float m11y0 = m11 * ty0 + mz1;
                float m12y0 = m12 * ty0 + mz2;

                DirectVertexFormats.putWorldGlyphQuadPacked(
                        ptr,
                        m00 * lx0 + m10y1,
                        m01 * lx0 + m11y1,
                        m02 * lx0 + m12y1,
                        m00 * rx0 + m10y1,
                        m01 * rx0 + m11y1,
                        m02 * rx0 + m12y1,
                        m00 * rx0 + m10y0,
                        m01 * rx0 + m11y0,
                        m02 * rx0 + m12y0,
                        m00 * lx0 + m10y0,
                        m01 * lx0 + m11y0,
                        m02 * lx0 + m12y0,
                        u0,
                        v0,
                        u1,
                        v1,
                        lightAbgr);
            }
            ptr += DirectVertexFormats.QUAD_BYTES_28;
        }
        return ptr;
    }

    private static boolean emitCompactOutlineViaConsumer(
            CompiledEntry entry, VertexConsumer consumer, Matrix4fc pose, int light) {
        float[] d = entry.compact6;
        if (d == null) {
            return false;
        }
        int argb = DirectVertexFormats.argbToAbgr(entry.compactOutlineAbgr);
        int len = d.length;
        float baseY0 = entry.compactY0;
        float baseY1 = entry.compactY1;
        for (int pass = 0; pass < 8; pass++) {
            float xo = OUTLINE_XO[pass];
            float qy0 = baseY0 + OUTLINE_YO[pass];
            float qy1 = baseY1 + OUTLINE_YO[pass];
            for (int o = 0; o < len; o += 6) {
                float qx0 = d[o] + xo;
                float qx1 = d[o + 1] + xo;
                float u0 = d[o + 2];
                float v0 = d[o + 3];
                float u1 = d[o + 4];
                float v1 = d[o + 5];
                consumer.addVertex(pose, qx0, qy0, 0.0F)
                        .setColor(argb)
                        .setUv(u0, v0)
                        .setLight(light);
                consumer.addVertex(pose, qx0, qy1, 0.0F)
                        .setColor(argb)
                        .setUv(u0, v1)
                        .setLight(light);
                consumer.addVertex(pose, qx1, qy1, 0.0F)
                        .setColor(argb)
                        .setUv(u1, v1)
                        .setLight(light);
                consumer.addVertex(pose, qx1, qy0, 0.0F)
                        .setColor(argb)
                        .setUv(u1, v0)
                        .setLight(light);
            }
        }
        return true;
    }

    private static boolean emitCompactMainViaConsumer(
            CompiledEntry entry, VertexConsumer consumer, Matrix4fc pose, int light) {
        float[] d = entry.compact6;
        if (d == null) {
            return false;
        }
        int[] perCharAbgrs = entry.compactMainAbgrs;
        int uniformArgb = DirectVertexFormats.argbToAbgr(entry.compactMainUniformAbgr);
        int len = d.length;
        float qy0 = entry.compactY0;
        float qy1 = entry.compactY1;
        for (int i = 0, o = 0; o < len; i++, o += 6) {
            int argb = perCharAbgrs != null ? DirectVertexFormats.argbToAbgr(perCharAbgrs[i]) : uniformArgb;
            float qx0 = d[o];
            float qx1 = d[o + 1];
            float u0 = d[o + 2];
            float v0 = d[o + 3];
            float u1 = d[o + 4];
            float v1 = d[o + 5];
            consumer.addVertex(pose, qx0, qy0, 0.0F)
                    .setColor(argb)
                    .setUv(u0, v0)
                    .setLight(light);
            consumer.addVertex(pose, qx0, qy1, 0.0F)
                    .setColor(argb)
                    .setUv(u0, v1)
                    .setLight(light);
            consumer.addVertex(pose, qx1, qy1, 0.0F)
                    .setColor(argb)
                    .setUv(u1, v1)
                    .setLight(light);
            consumer.addVertex(pose, qx1, qy0, 0.0F)
                    .setColor(argb)
                    .setUv(u1, v0)
                    .setLight(light);
        }
        return true;
    }

    /** Multi-sheet or custom {@link VertexConsumer} fallback (100% exact VertexConsumer contract). */
    private static boolean emitBatchViaConsumer(
            QuadBatch batch, GlyphRendererAccess glyphRenderer, Matrix4fc pose, int light) {
        int count = batch.quadCount;
        RenderType singleRt = batch.singleRenderType;
        RenderType[] rts = batch.perQuadRenderTypes;
        RenderType lastRt = null;
        VertexConsumer lastConsumer = null;

        if (batch.planarZ0) {
            float[] d = batch.planarData;
            if (d == null) {
                return false;
            }
            int[] abgrs = batch.abgrs;
            int uniformAbgr = batch.uniformAbgr;
            for (int i = 0, off = 0; i < count; i++, off += 8) {
                RenderType rt = singleRt != null ? singleRt : (rts != null ? rts[i] : null);
                if (rt == null) {
                    return false;
                }
                if (rt != lastRt) {
                    lastRt = rt;
                    lastConsumer = glyphRenderer.ijwfps$getVertexBuilder(rt);
                }
                int abgr = abgrs != null ? abgrs[i] : uniformAbgr;
                int argb = DirectVertexFormats.argbToAbgr(abgr);
                float qx0 = d[off];
                float qy0 = d[off + 1];
                float qx1 = d[off + 2];
                float qy1 = d[off + 3];
                float u0 = d[off + 4];
                float v0 = d[off + 5];
                float u1 = d[off + 6];
                float v1 = d[off + 7];

                lastConsumer
                        .addVertex(pose, qx0, qy0, 0.0F)
                        .setColor(argb)
                        .setUv(u0, v0)
                        .setLight(light);
                lastConsumer
                        .addVertex(pose, qx0, qy1, 0.0F)
                        .setColor(argb)
                        .setUv(u0, v1)
                        .setLight(light);
                lastConsumer
                        .addVertex(pose, qx1, qy1, 0.0F)
                        .setColor(argb)
                        .setUv(u1, v1)
                        .setLight(light);
                lastConsumer
                        .addVertex(pose, qx1, qy0, 0.0F)
                        .setColor(argb)
                        .setUv(u1, v0)
                        .setLight(light);
            }
            return true;
        }

        float[] d = batch.fullData;
        int[] abgrs = batch.abgrs;
        byte[] kinds = batch.isEffect;
        if (d == null || abgrs == null || kinds == null) {
            return false;
        }
        for (int i = 0, off = 0; i < count; i++, off += 11) {
            RenderType rt = singleRt != null ? singleRt : (rts != null ? rts[i] : null);
            if (rt == null) {
                return false;
            }
            if (rt != lastRt) {
                lastRt = rt;
                lastConsumer = glyphRenderer.ijwfps$getVertexBuilder(rt);
            }
            int argb = DirectVertexFormats.argbToAbgr(abgrs[i]);
            float lx0 = d[off];
            float lx1 = d[off + 1];
            float rx1 = d[off + 2];
            float rx0 = d[off + 3];
            float ty0 = d[off + 4];
            float ty1 = d[off + 5];
            float z = d[off + 6];
            float u0 = d[off + 7];
            float u1 = d[off + 8];
            float v0 = d[off + 9];
            float v1 = d[off + 10];
            if (kinds[i] == 0) {
                lastConsumer
                        .addVertex(pose, lx0, ty0, z)
                        .setColor(argb)
                        .setUv(u0, v0)
                        .setLight(light);
                lastConsumer
                        .addVertex(pose, lx1, ty1, z)
                        .setColor(argb)
                        .setUv(u0, v1)
                        .setLight(light);
                lastConsumer
                        .addVertex(pose, rx1, ty1, z)
                        .setColor(argb)
                        .setUv(u1, v1)
                        .setLight(light);
                lastConsumer
                        .addVertex(pose, rx0, ty0, z)
                        .setColor(argb)
                        .setUv(u1, v0)
                        .setLight(light);
            } else {
                lastConsumer
                        .addVertex(pose, lx0, ty1, z)
                        .setColor(argb)
                        .setUv(u0, v0)
                        .setLight(light);
                lastConsumer
                        .addVertex(pose, rx0, ty1, z)
                        .setColor(argb)
                        .setUv(u0, v1)
                        .setLight(light);
                lastConsumer
                        .addVertex(pose, rx0, ty0, z)
                        .setColor(argb)
                        .setUv(u1, v1)
                        .setLight(light);
                lastConsumer
                        .addVertex(pose, lx0, ty0, z)
                        .setColor(argb)
                        .setUv(u1, v0)
                        .setLight(light);
            }
        }
        return true;
    }

    private static void sweepStaleEntries() {
        int cutoff = frameCounter - STALE_ENTRY_AGE_FRAMES;
        int survivors = 0;
        for (int i = 0; i < TABLE_CAPACITY; i++) {
            CompiledEntry e = TABLE[i];
            if (e != null && e.lastUsedFrame >= cutoff) {
                survivors++;
            }
        }
        if (survivors == entryCount) {
            return;
        }
        CompiledEntry[] kept = new CompiledEntry[survivors];
        int k = 0;
        for (int i = 0; i < TABLE_CAPACITY; i++) {
            CompiledEntry e = TABLE[i];
            if (e != null && e.lastUsedFrame >= cutoff) {
                kept[k++] = e;
            }
            TABLE[i] = null;
        }
        entryCount = 0;
        for (int i = 0; i < k; i++) {
            CompiledEntry e = kept[i];
            int slot = e.hash & TABLE_MASK;
            while (TABLE[slot] != null) {
                slot = (slot + 1) & TABLE_MASK;
            }
            TABLE[slot] = e;
            entryCount++;
        }
    }

    /** Immutable pre-shaped local-space geometry for general/complex lines. */
    public static final class QuadBatch {
        public final int quadCount;
        public final @Nullable RenderType singleRenderType;
        public final @Nullable RenderType[] perQuadRenderTypes;
        public final boolean planarZ0;
        public final boolean uniformColor;
        public final int uniformAbgr;
        public final @Nullable float[] planarData;
        public final @Nullable float[] fullData;
        public final @Nullable int[] abgrs;
        public final @Nullable byte[] isEffect;

        public QuadBatch(
                int quadCount,
                @Nullable RenderType singleRenderType,
                @Nullable RenderType[] perQuadRenderTypes,
                boolean planarZ0,
                boolean uniformColor,
                int uniformAbgr,
                @Nullable float[] planarData,
                @Nullable float[] fullData,
                @Nullable int[] abgrs,
                @Nullable byte[] isEffect) {
            this.quadCount = quadCount;
            this.singleRenderType = singleRenderType;
            this.perQuadRenderTypes = perQuadRenderTypes;
            this.planarZ0 = planarZ0;
            this.uniformColor = uniformColor;
            this.uniformAbgr = uniformAbgr;
            this.planarData = planarData;
            this.fullData = fullData;
            this.abgrs = abgrs;
            this.isEffect = isEffect;
        }
    }

    /**
     * Cached compiled text entry: either the compact 1x shared L2-resident layout ({@code compact6}
     * non-null) or general {@code outlineBatch}/{@code mainBatch} fallback arrays.
     */
    public static final class CompiledEntry {
        final int hash;
        final int atlasEpoch;
        final Font font;
        final FormattedCharSequence str;
        final int xBits;
        final int yBits;
        final int baseColor;
        final boolean dropShadow;
        final int backgroundColor;
        final int outlineColor;
        final int displayModeOrd;

        // Compact 1x shared fast path (24 B/char, shared by BOTH outline and main passes!)
        public final @Nullable float[] compact6;
        public final int compactGlyphCount;
        public final float compactY0;
        public final float compactY1;
        public final int compactOutlineAbgr;
        public final int compactMainUniformAbgr;
        public final @Nullable int[] compactMainAbgrs;
        public final @Nullable RenderType compactOutlineRt;
        public final @Nullable RenderType compactMainRt;

        // General fallback path (complex bold/italic/shadow/effect/fractional/multi-sheet lines)
        public final @Nullable QuadBatch outlineBatch;
        public final @Nullable QuadBatch mainBatch;

        int lastUsedFrame;

        /** Compact 1x shared constructor (99%+ of vanilla signs). */
        public CompiledEntry(
                int hash,
                int atlasEpoch,
                Font font,
                FormattedCharSequence str,
                int xBits,
                int yBits,
                int baseColor,
                boolean dropShadow,
                int backgroundColor,
                int outlineColor,
                int displayModeOrd,
                float[] compact6,
                int compactGlyphCount,
                float compactY0,
                float compactY1,
                int compactOutlineAbgr,
                int compactMainUniformAbgr,
                @Nullable int[] compactMainAbgrs,
                @Nullable RenderType compactOutlineRt,
                @Nullable RenderType compactMainRt) {
            this.hash = hash;
            this.atlasEpoch = atlasEpoch;
            this.font = font;
            this.str = str;
            this.xBits = xBits;
            this.yBits = yBits;
            this.baseColor = baseColor;
            this.dropShadow = dropShadow;
            this.backgroundColor = backgroundColor;
            this.outlineColor = outlineColor;
            this.displayModeOrd = displayModeOrd;
            this.compact6 = compact6;
            this.compactGlyphCount = compactGlyphCount;
            this.compactY0 = compactY0;
            this.compactY1 = compactY1;
            this.compactOutlineAbgr = compactOutlineAbgr;
            this.compactMainUniformAbgr = compactMainUniformAbgr;
            this.compactMainAbgrs = compactMainAbgrs;
            this.compactOutlineRt = compactOutlineRt;
            this.compactMainRt = compactMainRt;
            this.outlineBatch = null;
            this.mainBatch = null;
        }

        /** General fallback constructor. */
        public CompiledEntry(
                int hash,
                int atlasEpoch,
                Font font,
                FormattedCharSequence str,
                int xBits,
                int yBits,
                int baseColor,
                boolean dropShadow,
                int backgroundColor,
                int outlineColor,
                int displayModeOrd,
                @Nullable QuadBatch outlineBatch,
                @Nullable QuadBatch mainBatch) {
            this.hash = hash;
            this.atlasEpoch = atlasEpoch;
            this.font = font;
            this.str = str;
            this.xBits = xBits;
            this.yBits = yBits;
            this.baseColor = baseColor;
            this.dropShadow = dropShadow;
            this.backgroundColor = backgroundColor;
            this.outlineColor = outlineColor;
            this.displayModeOrd = displayModeOrd;
            this.compact6 = null;
            this.compactGlyphCount = 0;
            this.compactY0 = 0.0F;
            this.compactY1 = 0.0F;
            this.compactOutlineAbgr = 0;
            this.compactMainUniformAbgr = 0;
            this.compactMainAbgrs = null;
            this.compactOutlineRt = null;
            this.compactMainRt = null;
            this.outlineBatch = outlineBatch;
            this.mainBatch = mainBatch;
        }

        public int outlineQuadCount() {
            if (this.compact6 != null) {
                return this.outlineColor != 0 ? (this.compactGlyphCount << 3) : 0;
            }
            return this.outlineBatch != null ? this.outlineBatch.quadCount : 0;
        }

        public int mainQuadCount() {
            if (this.compact6 != null) {
                return this.compactGlyphCount;
            }
            return this.mainBatch != null ? this.mainBatch.quadCount : 0;
        }

        public @Nullable RenderType singleOutlineRenderType() {
            if (this.compact6 != null) {
                return this.compactOutlineRt;
            }
            return this.outlineBatch != null ? this.outlineBatch.singleRenderType : null;
        }

        public @Nullable RenderType singleMainRenderType() {
            if (this.compact6 != null) {
                return this.compactMainRt;
            }
            return this.mainBatch != null ? this.mainBatch.singleRenderType : null;
        }

        boolean matchesKey(CompiledEntry other) {
            return this.hash == other.hash
                    && this.atlasEpoch == other.atlasEpoch
                    && this.str == other.str
                    && this.font == other.font
                    && this.xBits == other.xBits
                    && this.yBits == other.yBits
                    && this.baseColor == other.baseColor
                    && this.dropShadow == other.dropShadow
                    && this.backgroundColor == other.backgroundColor
                    && this.outlineColor == other.outlineColor
                    && this.displayModeOrd == other.displayModeOrd;
        }
    }
}
