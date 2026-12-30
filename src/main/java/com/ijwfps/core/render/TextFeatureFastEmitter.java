package com.ijwfps.core.render;

import com.ijwfps.bridge.render.BakedSheetGlyphFastAccess;
import com.ijwfps.bridge.render.DirectBufferBuilderAccess;
import com.ijwfps.bridge.render.FontFastAccess;
import com.ijwfps.bridge.render.FontSetAsciiCache;
import com.ijwfps.bridge.render.GlyphRendererAccess;
import com.ijwfps.engine.text.RetainedTextQuadCache;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.font.glyphs.BakedSheetGlyph;
import net.minecraft.client.gui.font.glyphs.EffectGlyph;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

/**
 * Single-pass direct text and 8x-outline emitter for {@code TextFeatureRenderer.renderText}.
 *
 * <p>Decodes a {@link FormattedCharSequence} once into a Render-thread primitive scratch buffer,
 * eliminates {@code Style.withColor}/{@code TextColor.fromRgb}/{@code GlyphInstance}/{@code ArrayList}
 * allocations, hoists the 4x4 pose matrix once per string, and reserves direct vertex memory per
 * contiguous {@link RenderType} batch.
 *
 * <p>Falls back cleanly to vanilla on obfuscated text ({@code §k}), custom non-sheet
 * {@link BakedGlyph} implementations, off-thread callers, or recursive re-entrancy.
 */
public final class TextFeatureFastEmitter {
    private static final byte FLAG_BOLD = 1;
    private static final byte FLAG_ITALIC = 2;
    private static final int INITIAL_GLYPH_CAP = 128;
    private static final int INITIAL_EFFECT_CAP = 16;

    private static final int[] OUTLINE_XO = {-1, -1, -1, 0, 0, 1, 1, 1};
    private static final int[] OUTLINE_YO = {-1, 0, 1, -1, 1, -1, 0, 1};

    private static final Scratch RENDER_SCRATCH = new Scratch();

    private TextFeatureFastEmitter() {}

    /**
     * Attempts to render {@code str} directly in a single decode pass.
     *
     * @return {@code true} if fully rendered, or {@code false} to let vanilla execute unchanged.
     */
    public static boolean tryRenderText(
            Font font,
            GlyphRendererAccess glyphRenderer,
            FormattedCharSequence str,
            float startX,
            float startY,
            int baseColor,
            boolean dropShadow,
            int backgroundColor,
            int outlineColor) {
        if (!RenderThreadStack.isRenderThreadFast() || !(font instanceof FontFastAccess fontAccess)) {
            return false;
        }
        if (RetainedTextQuadCache.isEnabledAndActive() && RetainedTextQuadCache.isSafeImmutableSequence(str)) {
            try {
                Font.DisplayMode dm =
                        outlineColor != 0 ? Font.DisplayMode.POLYGON_OFFSET : glyphRenderer.ijwfps$displayMode();
                RetainedTextQuadCache.CompiledEntry entry = getOrCompileRetained(
                        font,
                        fontAccess,
                        str,
                        startX,
                        startY,
                        baseColor,
                        dropShadow,
                        backgroundColor,
                        outlineColor,
                        dm);
                if (entry != null) {
                    Matrix4f pose = glyphRenderer.ijwfps$pose();
                    int light = glyphRenderer.ijwfps$lightCoords();
                    if (outlineColor != 0) {
                        glyphRenderer.ijwfps$setDisplayMode(Font.DisplayMode.NORMAL);
                        if (!RetainedTextQuadCache.tryEmitOutline(entry, glyphRenderer, pose, light)) {
                            return false;
                        }
                        glyphRenderer.ijwfps$setDisplayMode(Font.DisplayMode.POLYGON_OFFSET);
                        return RetainedTextQuadCache.tryEmitMain(entry, glyphRenderer, pose, light);
                    }
                    return RetainedTextQuadCache.tryEmitMain(entry, glyphRenderer, pose, light);
                }
            } catch (Throwable t) {
                RetainedTextQuadCache.tripBreaker("runtime exception in tryRenderText", t);
            }
        }
        Scratch scratch = RENDER_SCRATCH;
        if (scratch.inUse) {
            return false;
        }
        scratch.inUse = true;
        try {
            boolean hasOutline = outlineColor != 0;
            boolean effectiveDropShadow = !hasOutline && dropShadow;
            int effectiveBg = hasOutline ? 0 : backgroundColor;

            if (!scratch.decode(
                    fontAccess, str, startX, startY, baseColor, effectiveDropShadow, effectiveBg, outlineColor)) {
                return false;
            }

            Matrix4f pose = glyphRenderer.ijwfps$pose();
            int light = glyphRenderer.ijwfps$lightCoords();
            float m00 = pose.m00();
            float m01 = pose.m01();
            float m02 = pose.m02();
            float m10 = pose.m10();
            float m11 = pose.m11();
            float m12 = pose.m12();
            float m20 = pose.m20();
            float m21 = pose.m21();
            float m22 = pose.m22();
            float m30 = pose.m30();
            float m31 = pose.m31();
            float m32 = pose.m32();

            if (hasOutline) {
                glyphRenderer.ijwfps$setDisplayMode(Font.DisplayMode.NORMAL);
                if (scratch.glyphCount > 0) {
                    emitOutline8x(
                            scratch,
                            glyphRenderer,
                            pose,
                            m00,
                            m01,
                            m02,
                            m10,
                            m11,
                            m12,
                            m20,
                            m21,
                            m22,
                            m30,
                            m31,
                            m32,
                            startY,
                            outlineColor,
                            light);
                }

                glyphRenderer.ijwfps$setDisplayMode(Font.DisplayMode.POLYGON_OFFSET);
                if (scratch.glyphCount > 0) {
                    emitMainPass(
                            scratch,
                            glyphRenderer,
                            Font.DisplayMode.POLYGON_OFFSET,
                            pose,
                            m00,
                            m01,
                            m02,
                            m10,
                            m11,
                            m12,
                            m20,
                            m21,
                            m22,
                            m30,
                            m31,
                            m32,
                            startY,
                            light);
                }
                if (scratch.effectCount > 0) {
                    emitEffects(
                            scratch,
                            fontAccess.ijwfps$getWhiteEffect(),
                            glyphRenderer,
                            Font.DisplayMode.POLYGON_OFFSET,
                            pose,
                            m00,
                            m01,
                            m02,
                            m10,
                            m11,
                            m12,
                            m20,
                            m21,
                            m22,
                            m30,
                            m31,
                            m32,
                            light);
                }
            } else {
                Font.DisplayMode displayMode = glyphRenderer.ijwfps$displayMode();
                if (scratch.hasBackground) {
                    emitSingleEffect(
                            fontAccess.ijwfps$getWhiteEffect(),
                            glyphRenderer,
                            displayMode,
                            pose,
                            m00,
                            m01,
                            m02,
                            m10,
                            m11,
                            m12,
                            m20,
                            m21,
                            m22,
                            m30,
                            m31,
                            m32,
                            scratch.bgLeft,
                            scratch.bgTop,
                            scratch.bgRight,
                            scratch.bgBottom,
                            -0.01F,
                            effectiveBg,
                            0,
                            0.0F,
                            light);
                }
                if (scratch.glyphCount > 0) {
                    emitMainPass(
                            scratch,
                            glyphRenderer,
                            displayMode,
                            pose,
                            m00,
                            m01,
                            m02,
                            m10,
                            m11,
                            m12,
                            m20,
                            m21,
                            m22,
                            m30,
                            m31,
                            m32,
                            startY,
                            light);
                }
                if (scratch.effectCount > 0) {
                    emitEffects(
                            scratch,
                            fontAccess.ijwfps$getWhiteEffect(),
                            glyphRenderer,
                            displayMode,
                            pose,
                            m00,
                            m01,
                            m02,
                            m10,
                            m11,
                            m12,
                            m20,
                            m21,
                            m22,
                            m30,
                            m31,
                            m32,
                            light);
                }
            }
            return true;
        } finally {
            scratch.clearRefs();
            scratch.inUse = false;
        }
    }

    /**
     * Emits ONLY the {@code NORMAL} 8x outline pass of a glowing text submit ({@code V5-RFC-007}
     * solo mode when {@code V5-RFC-008} retained caching is disabled).
     */
    public static boolean tryRenderOutlineOnly(
            Font font,
            GlyphRendererAccess glyphRenderer,
            FormattedCharSequence str,
            float startX,
            float startY,
            int baseColor,
            int outlineColor) {
        if (!RenderThreadStack.isRenderThreadFast() || !(font instanceof FontFastAccess fontAccess)) {
            return false;
        }
        Scratch scratch = RENDER_SCRATCH;
        if (scratch.inUse) {
            return false;
        }
        scratch.inUse = true;
        try {
            if (!scratch.decode(fontAccess, str, startX, startY, baseColor, false, 0, outlineColor)) {
                return false;
            }
            glyphRenderer.ijwfps$setDisplayMode(Font.DisplayMode.NORMAL);
            if (scratch.glyphCount > 0) {
                Matrix4f pose = glyphRenderer.ijwfps$pose();
                emitOutline8x(
                        scratch,
                        glyphRenderer,
                        pose,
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
                        startY,
                        outlineColor,
                        glyphRenderer.ijwfps$lightCoords());
            }
            return true;
        } finally {
            scratch.clearRefs();
            scratch.inUse = false;
        }
    }

    /**
     * Emits ONLY the {@code POLYGON_OFFSET} foreground + effects pass of a glowing text submit
     * ({@code V5-RFC-007} solo mode when {@code V5-RFC-008} retained caching is disabled).
     */
    public static boolean tryRenderMainOnly(
            Font font,
            GlyphRendererAccess glyphRenderer,
            FormattedCharSequence str,
            float startX,
            float startY,
            int baseColor,
            int outlineColor) {
        if (!RenderThreadStack.isRenderThreadFast() || !(font instanceof FontFastAccess fontAccess)) {
            return false;
        }
        Scratch scratch = RENDER_SCRATCH;
        if (scratch.inUse) {
            return false;
        }
        scratch.inUse = true;
        try {
            if (!scratch.decode(fontAccess, str, startX, startY, baseColor, false, 0, outlineColor)) {
                return false;
            }
            glyphRenderer.ijwfps$setDisplayMode(Font.DisplayMode.POLYGON_OFFSET);
            Matrix4f pose = glyphRenderer.ijwfps$pose();
            int light = glyphRenderer.ijwfps$lightCoords();
            float m00 = pose.m00(), m01 = pose.m01(), m02 = pose.m02();
            float m10 = pose.m10(), m11 = pose.m11(), m12 = pose.m12();
            float m20 = pose.m20(), m21 = pose.m21(), m22 = pose.m22();
            float m30 = pose.m30(), m31 = pose.m31(), m32 = pose.m32();
            if (scratch.glyphCount > 0) {
                emitMainPass(
                        scratch,
                        glyphRenderer,
                        Font.DisplayMode.POLYGON_OFFSET,
                        pose,
                        m00,
                        m01,
                        m02,
                        m10,
                        m11,
                        m12,
                        m20,
                        m21,
                        m22,
                        m30,
                        m31,
                        m32,
                        startY,
                        light);
            }
            if (scratch.effectCount > 0) {
                emitEffects(
                        scratch,
                        fontAccess.ijwfps$getWhiteEffect(),
                        glyphRenderer,
                        Font.DisplayMode.POLYGON_OFFSET,
                        pose,
                        m00,
                        m01,
                        m02,
                        m10,
                        m11,
                        m12,
                        m20,
                        m21,
                        m22,
                        m30,
                        m31,
                        m32,
                        light);
            }
            return true;
        } finally {
            scratch.clearRefs();
            scratch.inUse = false;
        }
    }

    /**
     * Looks up or compiles an immutable local-space {@link RetainedTextQuadCache.CompiledEntry}
     * for {@code str} ({@code V5-RFC-008}). Returns {@code null} if {@code str} cannot be cached
     * (obfuscated {@code §k}, custom glyph, custom effect, mutable sequence, or re-entrant call).
     */
    public static RetainedTextQuadCache.@Nullable CompiledEntry getOrCompileRetained(
            Font font,
            FontFastAccess fontAccess,
            FormattedCharSequence str,
            float startX,
            float startY,
            int baseColor,
            boolean dropShadow,
            int backgroundColor,
            int outlineColor,
            Font.DisplayMode displayMode) {
        if (!RetainedTextQuadCache.isSafeImmutableSequence(str)) {
            return null;
        }
        boolean hasOutline = outlineColor != 0;
        boolean effectiveDropShadow = !hasOutline && dropShadow;
        int effectiveBg = hasOutline ? 0 : backgroundColor;
        int dmOrd = hasOutline ? Font.DisplayMode.POLYGON_OFFSET.ordinal() : displayMode.ordinal();

        RetainedTextQuadCache.CompiledEntry cached = RetainedTextQuadCache.lookup(
                font, str, startX, startY, baseColor, effectiveDropShadow, effectiveBg, outlineColor, dmOrd);
        if (cached != null) {
            return cached;
        }

        Scratch scratch = RENDER_SCRATCH;
        if (scratch.inUse) {
            return null;
        }
        scratch.inUse = true;
        try {
            if (!scratch.decode(
                    fontAccess, str, startX, startY, baseColor, effectiveDropShadow, effectiveBg, outlineColor)) {
                return null;
            }
            EffectGlyph whiteEffect = fontAccess.ijwfps$getWhiteEffect();
            BakedSheetGlyphFastAccess whiteSheet = whiteEffect instanceof BakedSheetGlyphFastAccess g ? g : null;
            if ((scratch.hasBackground || scratch.effectCount > 0) && whiteSheet == null) {
                return null;
            }

            int xBits = Float.floatToRawIntBits(startX);
            int yBits = Float.floatToRawIntBits(startY);
            int hash = RetainedTextQuadCache.computeKeyHash(
                    font, str, xBits, yBits, baseColor, effectiveDropShadow, effectiveBg, outlineColor, dmOrd);
            Font.DisplayMode mainMode = hasOutline ? Font.DisplayMode.POLYGON_OFFSET : displayMode;

            // Compact 1x shared fast path (24 B/char, L2-resident, verified 100% IEEE-754 bit-exact)
            RetainedTextQuadCache.CompiledEntry compiled = tryBuildCompactEntry(
                    scratch,
                    hash,
                    RetainedTextQuadCache.currentAtlasEpoch(),
                    font,
                    str,
                    xBits,
                    yBits,
                    startY,
                    baseColor,
                    effectiveDropShadow,
                    effectiveBg,
                    outlineColor,
                    dmOrd,
                    mainMode);
            if (compiled == null) {
                RetainedTextQuadCache.QuadBatch outlineBatch =
                        hasOutline && scratch.glyphCount > 0 ? buildOutlineBatch(scratch, startY, outlineColor) : null;
                RetainedTextQuadCache.QuadBatch mainBatch =
                        buildMainBatch(scratch, whiteSheet, mainMode, startY, effectiveBg);
                compiled = new RetainedTextQuadCache.CompiledEntry(
                        hash,
                        RetainedTextQuadCache.currentAtlasEpoch(),
                        font,
                        str,
                        xBits,
                        yBits,
                        baseColor,
                        effectiveDropShadow,
                        effectiveBg,
                        outlineColor,
                        dmOrd,
                        outlineBatch,
                        mainBatch);
            }
            RetainedTextQuadCache.store(compiled);
            return compiled;
        } finally {
            scratch.clearRefs();
            scratch.inUse = false;
        }
    }

    /**
     * Builds the compact 1x shared L2-resident entry when every glyph in {@code s} is plain planar
     * {@code z = 0} with identical {@code (up, down)}, single sheet, and compile-time verified
     * IEEE-754 associative offset addition ({@code (x + xo) + bound == (x + bound) + xo}).
     */
    private static RetainedTextQuadCache.@Nullable CompiledEntry tryBuildCompactEntry(
            Scratch s,
            int hash,
            int atlasEpoch,
            Font font,
            FormattedCharSequence str,
            int xBits,
            int yBits,
            float baseY,
            int baseColor,
            boolean effectiveDropShadow,
            int effectiveBg,
            int outlineColor,
            int dmOrd,
            Font.DisplayMode mainMode) {
        int count = s.glyphCount;
        if (count <= 0 || s.hasBackground || s.effectCount > 0) {
            return null;
        }
        boolean hasOutline = outlineColor != 0;
        BakedSheetGlyph[] glyphs = s.glyphs;
        float[] xs = s.xs;
        int[] mainColors = s.mainColors;
        int[] mainShadows = s.mainShadowColors;
        int[] outlineShadows = s.outlineShadowColors;
        float[] shadowOffsets = s.shadowOffsets;
        byte[] flags = s.styleFlags;

        BakedSheetGlyphFastAccess first = (BakedSheetGlyphFastAccess) glyphs[0];
        float refUp = first.ijwfps$up();
        float refDown = first.ijwfps$down();
        int refUpBits = Float.floatToRawIntBits(refUp);
        int refDownBits = Float.floatToRawIntBits(refDown);
        float baseY0 = baseY + refUp;
        float baseY1 = baseY + refDown;
        if (hasOutline) {
            // Verify exact IEEE-754 invariance for yo in {-1, 0, +1} (including signed zero!)
            for (int yo = -1; yo <= 1; yo++) {
                float fyo = yo;
                if (Float.floatToRawIntBits((baseY + fyo) + refUp) != Float.floatToRawIntBits(baseY0 + fyo)
                        || Float.floatToRawIntBits((baseY + fyo) + refDown) != Float.floatToRawIntBits(baseY1 + fyo)) {
                    return null;
                }
            }
        } else {
            if (Float.floatToRawIntBits(baseY0 + 0.0F) != Float.floatToRawIntBits(baseY0)
                    || Float.floatToRawIntBits(baseY1 + 0.0F) != Float.floatToRawIntBits(baseY1)) {
                return null;
            }
        }

        RenderType outlineRt = hasOutline ? first.ijwfps$selectRenderType(Font.DisplayMode.NORMAL) : null;
        RenderType mainRt = first.ijwfps$selectRenderType(mainMode);
        int firstMainAbgr = DirectVertexFormats.argbToAbgr(mainColors[0]);
        boolean uniformMainColor = true;

        for (int i = 0; i < count; i++) {
            if (flags[i] != 0 || mainShadows[i] != 0 || (hasOutline && outlineShadows[i] != 0)) {
                return null;
            }
            BakedSheetGlyphFastAccess g = (BakedSheetGlyphFastAccess) glyphs[i];
            if (Float.floatToRawIntBits(g.ijwfps$up()) != refUpBits
                    || Float.floatToRawIntBits(g.ijwfps$down()) != refDownBits) {
                return null;
            }
            if (hasOutline) {
                if (shadowOffsets[i] != 1.0F || g.ijwfps$selectRenderType(Font.DisplayMode.NORMAL) != outlineRt) {
                    return null;
                }
            }
            if (g.ijwfps$selectRenderType(mainMode) != mainRt) {
                return null;
            }
            float x = xs[i];
            float left = g.ijwfps$left();
            float right = g.ijwfps$right();
            float x0 = x + left;
            float x1 = x + right;
            if (hasOutline) {
                for (int xo = -1; xo <= 1; xo++) {
                    float fxo = xo;
                    if (Float.floatToRawIntBits((x + fxo) + left) != Float.floatToRawIntBits(x0 + fxo)
                            || Float.floatToRawIntBits((x + fxo) + right) != Float.floatToRawIntBits(x1 + fxo)) {
                        return null;
                    }
                }
            } else {
                if (Float.floatToRawIntBits(x0 + 0.0F) != Float.floatToRawIntBits(x0)
                        || Float.floatToRawIntBits(x1 + 0.0F) != Float.floatToRawIntBits(x1)) {
                    return null;
                }
            }
            if (DirectVertexFormats.argbToAbgr(mainColors[i]) != firstMainAbgr) {
                uniformMainColor = false;
            }
        }

        float[] compact6 = new float[count * 6];
        int[] mainAbgrs = uniformMainColor ? null : new int[count];
        for (int i = 0, o = 0; i < count; i++, o += 6) {
            BakedSheetGlyphFastAccess g = (BakedSheetGlyphFastAccess) glyphs[i];
            float x = xs[i];
            compact6[o] = x + g.ijwfps$left();
            compact6[o + 1] = x + g.ijwfps$right();
            compact6[o + 2] = g.ijwfps$u0();
            compact6[o + 3] = g.ijwfps$v0();
            compact6[o + 4] = g.ijwfps$u1();
            compact6[o + 5] = g.ijwfps$v1();
            if (mainAbgrs != null) {
                mainAbgrs[i] = DirectVertexFormats.argbToAbgr(mainColors[i]);
            }
        }

        return new RetainedTextQuadCache.CompiledEntry(
                hash,
                atlasEpoch,
                font,
                str,
                xBits,
                yBits,
                baseColor,
                effectiveDropShadow,
                effectiveBg,
                outlineColor,
                dmOrd,
                compact6,
                count,
                baseY0,
                baseY1,
                hasOutline ? DirectVertexFormats.argbToAbgr(outlineColor) : 0,
                firstMainAbgr,
                mainAbgrs,
                outlineRt,
                mainRt);
    }

    private static RetainedTextQuadCache.QuadBatch buildOutlineBatch(Scratch s, float baseY, int outlineColor) {
        int count = s.glyphCount;
        BakedSheetGlyph[] glyphs = s.glyphs;
        float[] xs = s.xs;
        int[] outlineShadows = s.outlineShadowColors;
        float[] boldOffsets = s.boldOffsets;
        float[] shadowOffsets = s.shadowOffsets;
        byte[] flags = s.styleFlags;
        int outlineAbgr = DirectVertexFormats.argbToAbgr(outlineColor);

        RenderType firstRt = ((BakedSheetGlyphFastAccess) glyphs[0]).ijwfps$selectRenderType(Font.DisplayMode.NORMAL);
        boolean singleSheet = true;
        boolean allPlanarZ0 = true;
        boolean uniformColor = true;
        int quadsPerPass = 0;

        for (int i = 0; i < count; i++) {
            BakedSheetGlyphFastAccess g = (BakedSheetGlyphFastAccess) glyphs[i];
            if (g.ijwfps$selectRenderType(Font.DisplayMode.NORMAL) != firstRt) {
                singleSheet = false;
            }
            byte f = flags[i];
            boolean bold = (f & FLAG_BOLD) != 0;
            boolean italic = (f & FLAG_ITALIC) != 0;
            boolean hasShadow = outlineShadows[i] != 0;
            if (bold || italic || hasShadow) {
                allPlanarZ0 = false;
            }
            if (hasShadow) {
                uniformColor = false;
            }
            quadsPerPass += hasShadow ? (bold ? 4 : 2) : (bold ? 2 : 1);
        }

        int totalQuads = quadsPerPass * 8;
        RenderType[] perQuadRts = singleSheet ? null : new RenderType[totalQuads];
        if (allPlanarZ0) {
            float[] planar = new float[totalQuads * 8];
            int q = 0;
            int out = 0;
            for (int pass = 0; pass < 8; pass++) {
                int xo = OUTLINE_XO[pass];
                int yo = OUTLINE_YO[pass];
                for (int i = 0; i < count; i++) {
                    BakedSheetGlyphFastAccess g = (BakedSheetGlyphFastAccess) glyphs[i];
                    float sOff = shadowOffsets[i];
                    float gx = xs[i] + xo * sOff;
                    float gy = baseY + yo * sOff;
                    planar[out++] = gx + g.ijwfps$left();
                    planar[out++] = gy + g.ijwfps$up();
                    planar[out++] = gx + g.ijwfps$right();
                    planar[out++] = gy + g.ijwfps$down();
                    planar[out++] = g.ijwfps$u0();
                    planar[out++] = g.ijwfps$v0();
                    planar[out++] = g.ijwfps$u1();
                    planar[out++] = g.ijwfps$v1();
                    if (perQuadRts != null) {
                        perQuadRts[q] = g.ijwfps$selectRenderType(Font.DisplayMode.NORMAL);
                    }
                    q++;
                }
            }
            return new RetainedTextQuadCache.QuadBatch(
                    totalQuads,
                    singleSheet ? firstRt : null,
                    perQuadRts,
                    true,
                    uniformColor,
                    outlineAbgr,
                    planar,
                    null,
                    null,
                    null);
        }

        float[] full = new float[totalQuads * 11];
        int[] abgrs = new int[totalQuads];
        byte[] kinds = new byte[totalQuads];
        int q = 0;
        for (int pass = 0; pass < 8; pass++) {
            int xo = OUTLINE_XO[pass];
            int yo = OUTLINE_YO[pass];
            for (int i = 0; i < count; i++) {
                BakedSheetGlyphFastAccess g = (BakedSheetGlyphFastAccess) glyphs[i];
                RenderType rt = perQuadRts != null ? g.ijwfps$selectRenderType(Font.DisplayMode.NORMAL) : null;
                float sOff = shadowOffsets[i];
                byte f = flags[i];
                q = appendCharToFullBatch(
                        full,
                        abgrs,
                        kinds,
                        perQuadRts,
                        q,
                        rt,
                        g,
                        xs[i] + xo * sOff,
                        baseY + yo * sOff,
                        outlineAbgr,
                        outlineShadows[i],
                        (f & FLAG_BOLD) != 0,
                        (f & FLAG_ITALIC) != 0,
                        boldOffsets[i],
                        sOff);
            }
        }
        return new RetainedTextQuadCache.QuadBatch(
                totalQuads, singleSheet ? firstRt : null, perQuadRts, false, false, 0, null, full, abgrs, kinds);
    }

    private static RetainedTextQuadCache.@Nullable QuadBatch buildMainBatch(
            Scratch s,
            @Nullable BakedSheetGlyphFastAccess whiteSheet,
            Font.DisplayMode displayMode,
            float baseY,
            int effectiveBg) {
        int glyphCount = s.glyphCount;
        int effectCount = s.effectCount;
        boolean hasBg = s.hasBackground;
        if (glyphCount == 0 && effectCount == 0 && !hasBg) {
            return null;
        }

        BakedSheetGlyph[] glyphs = s.glyphs;
        float[] xs = s.xs;
        int[] mainColors = s.mainColors;
        int[] mainShadows = s.mainShadowColors;
        float[] boldOffsets = s.boldOffsets;
        float[] shadowOffsets = s.shadowOffsets;
        byte[] flags = s.styleFlags;

        int totalQuads = hasBg ? 1 : 0;
        boolean allPlanarZ0 = !hasBg && effectCount == 0;
        RenderType firstRt = null;
        boolean singleSheet = true;
        boolean uniformColor = !hasBg && effectCount == 0;
        int firstAbgr = 0;

        if (hasBg && whiteSheet != null) {
            firstRt = whiteSheet.ijwfps$selectRenderType(displayMode);
        }
        for (int i = 0; i < glyphCount; i++) {
            BakedSheetGlyphFastAccess g = (BakedSheetGlyphFastAccess) glyphs[i];
            RenderType rt = g.ijwfps$selectRenderType(displayMode);
            if (firstRt == null) {
                firstRt = rt;
            } else if (rt != firstRt) {
                singleSheet = false;
            }
            byte f = flags[i];
            boolean bold = (f & FLAG_BOLD) != 0;
            boolean italic = (f & FLAG_ITALIC) != 0;
            boolean hasShadow = mainShadows[i] != 0;
            if (bold || italic || hasShadow) {
                allPlanarZ0 = false;
            }
            int abgr = DirectVertexFormats.argbToAbgr(mainColors[i]);
            if (i == 0) {
                firstAbgr = abgr;
            } else if (abgr != firstAbgr) {
                uniformColor = false;
            }
            if (hasShadow) {
                uniformColor = false;
            }
            totalQuads += hasShadow ? (bold ? 4 : 2) : (bold ? 2 : 1);
        }
        if (effectCount > 0 && whiteSheet != null) {
            RenderType effRt = whiteSheet.ijwfps$selectRenderType(displayMode);
            if (firstRt == null) {
                firstRt = effRt;
            } else if (effRt != firstRt) {
                singleSheet = false;
            }
            for (int i = 0; i < effectCount; i++) {
                totalQuads += s.effectShadowColors[i] != 0 ? 2 : 1;
            }
        }

        RenderType[] perQuadRts = singleSheet ? null : new RenderType[totalQuads];
        if (allPlanarZ0) {
            float[] planar = new float[totalQuads * 8];
            int[] abgrs = uniformColor ? null : new int[totalQuads];
            int out = 0;
            for (int i = 0; i < glyphCount; i++) {
                BakedSheetGlyphFastAccess g = (BakedSheetGlyphFastAccess) glyphs[i];
                float gx = xs[i];
                planar[out++] = gx + g.ijwfps$left();
                planar[out++] = baseY + g.ijwfps$up();
                planar[out++] = gx + g.ijwfps$right();
                planar[out++] = baseY + g.ijwfps$down();
                planar[out++] = g.ijwfps$u0();
                planar[out++] = g.ijwfps$v0();
                planar[out++] = g.ijwfps$u1();
                planar[out++] = g.ijwfps$v1();
                if (abgrs != null) {
                    abgrs[i] = DirectVertexFormats.argbToAbgr(mainColors[i]);
                }
                if (perQuadRts != null) {
                    perQuadRts[i] = g.ijwfps$selectRenderType(displayMode);
                }
            }
            return new RetainedTextQuadCache.QuadBatch(
                    totalQuads,
                    singleSheet ? firstRt : null,
                    perQuadRts,
                    true,
                    uniformColor,
                    firstAbgr,
                    planar,
                    null,
                    abgrs,
                    null);
        }

        float[] full = new float[totalQuads * 11];
        int[] abgrs = new int[totalQuads];
        byte[] kinds = new byte[totalQuads];
        int q = 0;
        if (hasBg && whiteSheet != null) {
            RenderType bgRt = perQuadRts != null ? whiteSheet.ijwfps$selectRenderType(displayMode) : null;
            q = appendEffectToFullBatch(
                    full,
                    abgrs,
                    kinds,
                    perQuadRts,
                    q,
                    bgRt,
                    whiteSheet,
                    s.bgLeft,
                    s.bgTop,
                    s.bgRight,
                    s.bgBottom,
                    0.0F,
                    -0.01F,
                    DirectVertexFormats.argbToAbgr(effectiveBg));
        }
        for (int i = 0; i < glyphCount; i++) {
            BakedSheetGlyphFastAccess g = (BakedSheetGlyphFastAccess) glyphs[i];
            RenderType rt = perQuadRts != null ? g.ijwfps$selectRenderType(displayMode) : null;
            byte f = flags[i];
            q = appendCharToFullBatch(
                    full,
                    abgrs,
                    kinds,
                    perQuadRts,
                    q,
                    rt,
                    g,
                    xs[i],
                    baseY,
                    DirectVertexFormats.argbToAbgr(mainColors[i]),
                    mainShadows[i],
                    (f & FLAG_BOLD) != 0,
                    (f & FLAG_ITALIC) != 0,
                    boldOffsets[i],
                    shadowOffsets[i]);
        }
        if (effectCount > 0 && whiteSheet != null) {
            RenderType effRt = perQuadRts != null ? whiteSheet.ijwfps$selectRenderType(displayMode) : null;
            for (int i = 0; i < effectCount; i++) {
                float curDepth = 0.01F;
                if (s.effectShadowColors[i] != 0) {
                    q = appendEffectToFullBatch(
                            full,
                            abgrs,
                            kinds,
                            perQuadRts,
                            q,
                            effRt,
                            whiteSheet,
                            s.effectX0[i],
                            s.effectY0[i],
                            s.effectX1[i],
                            s.effectY1[i],
                            s.effectShadowOffsets[i],
                            curDepth,
                            DirectVertexFormats.argbToAbgr(s.effectShadowColors[i]));
                    curDepth += 0.03F;
                }
                q = appendEffectToFullBatch(
                        full,
                        abgrs,
                        kinds,
                        perQuadRts,
                        q,
                        effRt,
                        whiteSheet,
                        s.effectX0[i],
                        s.effectY0[i],
                        s.effectX1[i],
                        s.effectY1[i],
                        0.0F,
                        curDepth,
                        DirectVertexFormats.argbToAbgr(s.effectColors[i]));
            }
        }
        return new RetainedTextQuadCache.QuadBatch(
                totalQuads, singleSheet ? firstRt : null, perQuadRts, false, false, 0, null, full, abgrs, kinds);
    }

    private static int appendCharToFullBatch(
            float[] full,
            int[] abgrs,
            byte[] kinds,
            @Nullable RenderType[] perQuadRts,
            int q,
            @Nullable RenderType rt,
            BakedSheetGlyphFastAccess g,
            float x,
            float y,
            int mainAbgr,
            int shadowColor,
            boolean bold,
            boolean italic,
            float boldOffset,
            float shadowOffset) {
        float shearY0 = italic ? g.ijwfps$shearTop() : 0.0F;
        float shearY1 = italic ? g.ijwfps$shearBottom() : 0.0F;
        float thick = bold ? 0.1F : 0.0F;
        float left = g.ijwfps$left();
        float right = g.ijwfps$right();
        float up = g.ijwfps$up();
        float down = g.ijwfps$down();
        float u0 = g.ijwfps$u0();
        float u1 = g.ijwfps$u1();
        float v0 = g.ijwfps$v0();
        float v1 = g.ijwfps$v1();
        float depth = 0.0F;

        if (shadowColor != 0) {
            int shadowAbgr = DirectVertexFormats.argbToAbgr(shadowColor);
            q = appendGlyphQuadToFull(
                    full,
                    abgrs,
                    kinds,
                    perQuadRts,
                    q,
                    rt,
                    x + shadowOffset,
                    y + shadowOffset,
                    0.0F,
                    left,
                    right,
                    up,
                    down,
                    u0,
                    u1,
                    v0,
                    v1,
                    shearY0,
                    shearY1,
                    thick,
                    shadowAbgr);
            if (bold) {
                q = appendGlyphQuadToFull(
                        full,
                        abgrs,
                        kinds,
                        perQuadRts,
                        q,
                        rt,
                        x + boldOffset + shadowOffset,
                        y + shadowOffset,
                        0.001F,
                        left,
                        right,
                        up,
                        down,
                        u0,
                        u1,
                        v0,
                        v1,
                        shearY0,
                        shearY1,
                        0.1F,
                        shadowAbgr);
            }
            depth = 0.03F;
        }
        q = appendGlyphQuadToFull(
                full,
                abgrs,
                kinds,
                perQuadRts,
                q,
                rt,
                x,
                y,
                depth,
                left,
                right,
                up,
                down,
                u0,
                u1,
                v0,
                v1,
                shearY0,
                shearY1,
                thick,
                mainAbgr);
        if (bold) {
            q = appendGlyphQuadToFull(
                    full,
                    abgrs,
                    kinds,
                    perQuadRts,
                    q,
                    rt,
                    x + boldOffset,
                    y,
                    depth + 0.001F,
                    left,
                    right,
                    up,
                    down,
                    u0,
                    u1,
                    v0,
                    v1,
                    shearY0,
                    shearY1,
                    0.1F,
                    mainAbgr);
        }
        return q;
    }

    private static int appendGlyphQuadToFull(
            float[] full,
            int[] abgrs,
            byte[] kinds,
            @Nullable RenderType[] perQuadRts,
            int q,
            @Nullable RenderType rt,
            float x,
            float y,
            float z,
            float left,
            float right,
            float up,
            float down,
            float u0,
            float u1,
            float v0,
            float v1,
            float shearY0,
            float shearY1,
            float thick,
            int abgr) {
        float x0 = x + left;
        float x1 = x + right;
        int off = q * 11;
        full[off] = x0 + shearY0 - thick;
        full[off + 1] = x0 + shearY1 - thick;
        full[off + 2] = x1 + shearY1 + thick;
        full[off + 3] = x1 + shearY0 + thick;
        full[off + 4] = y + up - thick;
        full[off + 5] = y + down + thick;
        full[off + 6] = z;
        full[off + 7] = u0;
        full[off + 8] = u1;
        full[off + 9] = v0;
        full[off + 10] = v1;
        abgrs[q] = abgr;
        kinds[q] = 0;
        if (perQuadRts != null) {
            perQuadRts[q] = rt;
        }
        return q + 1;
    }

    private static int appendEffectToFullBatch(
            float[] full,
            int[] abgrs,
            byte[] kinds,
            @Nullable RenderType[] perQuadRts,
            int q,
            @Nullable RenderType rt,
            BakedSheetGlyphFastAccess g,
            float x0,
            float y0,
            float x1,
            float y1,
            float offset,
            float z,
            int abgr) {
        int off = q * 11;
        full[off] = x0 + offset;
        full[off + 1] = x0 + offset;
        full[off + 2] = x1 + offset;
        full[off + 3] = x1 + offset;
        full[off + 4] = y0 + offset;
        full[off + 5] = y1 + offset;
        full[off + 6] = z;
        full[off + 7] = g.ijwfps$u0();
        full[off + 8] = g.ijwfps$u1();
        full[off + 9] = g.ijwfps$v0();
        full[off + 10] = g.ijwfps$v1();
        abgrs[q] = abgr;
        kinds[q] = 1;
        if (perQuadRts != null) {
            perQuadRts[q] = rt;
        }
        return q + 1;
    }

    public static int computeTextColor(int baseColor, TextColor styleColor) {
        if (styleColor != null) {
            return ARGB.color(ARGB.alpha(baseColor), styleColor.getValue());
        }
        return baseColor;
    }

    public static int computeShadowColor(Style style, int textColor, boolean drawShadow) {
        Integer shadow = style.getShadowColor();
        if (shadow != null) {
            float textAlpha = ARGB.alphaFloat(textColor);
            float shadowAlpha = ARGB.alphaFloat(shadow);
            return textAlpha != 1.0F ? ARGB.color(ARGB.as8BitChannel(textAlpha * shadowAlpha), shadow) : shadow;
        }
        return drawShadow ? ARGB.scaleRGB(textColor, 0.25F) : 0;
    }

    private static void emitOutline8x(
            Scratch s,
            GlyphRendererAccess glyphRenderer,
            Matrix4f pose,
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
            float baseY,
            int outlineColor,
            int light) {
        int count = s.glyphCount;
        BakedSheetGlyph[] glyphs = s.glyphs;
        float[] xs = s.xs;
        int[] outlineShadows = s.outlineShadowColors;
        float[] boldOffsets = s.boldOffsets;
        float[] shadowOffsets = s.shadowOffsets;
        byte[] flags = s.styleFlags;
        int outlineAbgr = DirectVertexFormats.argbToAbgr(outlineColor);

        // Fast path: check if all glyphs share one RenderType (true for >99% of ASCII signs)
        RenderType firstRt = ((BakedSheetGlyphFastAccess) glyphs[0]).ijwfps$selectRenderType(Font.DisplayMode.NORMAL);
        boolean singleSheet = true;
        int quadsPerPass = 0;
        for (int i = 0; i < count; i++) {
            BakedSheetGlyphFastAccess g = (BakedSheetGlyphFastAccess) glyphs[i];
            if (g.ijwfps$selectRenderType(Font.DisplayMode.NORMAL) != firstRt) {
                singleSheet = false;
                break;
            }
            boolean bold = (flags[i] & FLAG_BOLD) != 0;
            boolean hasShadow = outlineShadows[i] != 0;
            quadsPerPass += hasShadow ? (bold ? 4 : 2) : (bold ? 2 : 1);
        }

        if (singleSheet && DirectVertexFormats.WORLD_GLYPH_FORMAT_VALID) {
            VertexConsumer consumer = glyphRenderer.ijwfps$getVertexBuilder(firstRt);
            if (consumer instanceof DirectBufferBuilderAccess direct) {
                long ptr = direct.ijwfps$reserveRawDirect(
                        (quadsPerPass * 8) << 2, DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR);
                if (ptr != 0L) {
                    for (int pass = 0; pass < 8; pass++) {
                        int xo = OUTLINE_XO[pass];
                        int yo = OUTLINE_YO[pass];
                        for (int i = 0; i < count; i++) {
                            BakedSheetGlyphFastAccess g = (BakedSheetGlyphFastAccess) glyphs[i];
                            float sOff = shadowOffsets[i];
                            float gx = xs[i] + xo * sOff;
                            float gy = baseY + yo * sOff;
                            byte f = flags[i];
                            ptr = emitCharQuadsDirect(
                                    ptr,
                                    g,
                                    m00,
                                    m01,
                                    m02,
                                    m10,
                                    m11,
                                    m12,
                                    m20,
                                    m21,
                                    m22,
                                    m30,
                                    m31,
                                    m32,
                                    gx,
                                    gy,
                                    outlineAbgr,
                                    outlineShadows[i],
                                    (f & FLAG_BOLD) != 0,
                                    (f & FLAG_ITALIC) != 0,
                                    boldOffsets[i],
                                    sOff,
                                    light);
                        }
                    }
                    return;
                }
            }
        }

        // General multi-sheet or custom VertexConsumer path (exact vanilla loop order!)
        RenderType lastRt = null;
        VertexConsumer lastConsumer = null;
        for (int pass = 0; pass < 8; pass++) {
            int xo = OUTLINE_XO[pass];
            int yo = OUTLINE_YO[pass];
            for (int i = 0; i < count; i++) {
                BakedSheetGlyphFastAccess g = (BakedSheetGlyphFastAccess) glyphs[i];
                RenderType rt = g.ijwfps$selectRenderType(Font.DisplayMode.NORMAL);
                if (rt != lastRt) {
                    lastRt = rt;
                    lastConsumer = glyphRenderer.ijwfps$getVertexBuilder(rt);
                }
                float sOff = shadowOffsets[i];
                float gx = xs[i] + xo * sOff;
                float gy = baseY + yo * sOff;
                byte f = flags[i];
                emitCharFallback(
                        lastConsumer,
                        g,
                        pose,
                        m00,
                        m01,
                        m02,
                        m10,
                        m11,
                        m12,
                        m20,
                        m21,
                        m22,
                        m30,
                        m31,
                        m32,
                        gx,
                        gy,
                        outlineColor,
                        outlineAbgr,
                        outlineShadows[i],
                        (f & FLAG_BOLD) != 0,
                        (f & FLAG_ITALIC) != 0,
                        boldOffsets[i],
                        sOff,
                        light);
            }
        }
    }

    private static void emitMainPass(
            Scratch s,
            GlyphRendererAccess glyphRenderer,
            Font.DisplayMode displayMode,
            Matrix4f pose,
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
            float baseY,
            int light) {
        int count = s.glyphCount;
        BakedSheetGlyph[] glyphs = s.glyphs;
        float[] xs = s.xs;
        int[] mainColors = s.mainColors;
        int[] mainShadows = s.mainShadowColors;
        float[] boldOffsets = s.boldOffsets;
        float[] shadowOffsets = s.shadowOffsets;
        byte[] flags = s.styleFlags;

        RenderType firstRt = ((BakedSheetGlyphFastAccess) glyphs[0]).ijwfps$selectRenderType(displayMode);
        boolean singleSheet = true;
        int totalQuads = 0;
        for (int i = 0; i < count; i++) {
            BakedSheetGlyphFastAccess g = (BakedSheetGlyphFastAccess) glyphs[i];
            if (g.ijwfps$selectRenderType(displayMode) != firstRt) {
                singleSheet = false;
                break;
            }
            boolean bold = (flags[i] & FLAG_BOLD) != 0;
            boolean hasShadow = mainShadows[i] != 0;
            totalQuads += hasShadow ? (bold ? 4 : 2) : (bold ? 2 : 1);
        }

        if (singleSheet && DirectVertexFormats.WORLD_GLYPH_FORMAT_VALID) {
            VertexConsumer consumer = glyphRenderer.ijwfps$getVertexBuilder(firstRt);
            if (consumer instanceof DirectBufferBuilderAccess direct) {
                long ptr = direct.ijwfps$reserveRawDirect(
                        totalQuads << 2, DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR);
                if (ptr != 0L) {
                    for (int i = 0; i < count; i++) {
                        BakedSheetGlyphFastAccess g = (BakedSheetGlyphFastAccess) glyphs[i];
                        byte f = flags[i];
                        int mainAbgr = DirectVertexFormats.argbToAbgr(mainColors[i]);
                        ptr = emitCharQuadsDirect(
                                ptr,
                                g,
                                m00,
                                m01,
                                m02,
                                m10,
                                m11,
                                m12,
                                m20,
                                m21,
                                m22,
                                m30,
                                m31,
                                m32,
                                xs[i],
                                baseY,
                                mainAbgr,
                                mainShadows[i],
                                (f & FLAG_BOLD) != 0,
                                (f & FLAG_ITALIC) != 0,
                                boldOffsets[i],
                                shadowOffsets[i],
                                light);
                    }
                    return;
                }
            }
        }

        RenderType lastRt = null;
        VertexConsumer lastConsumer = null;
        for (int i = 0; i < count; i++) {
            BakedSheetGlyphFastAccess g = (BakedSheetGlyphFastAccess) glyphs[i];
            RenderType rt = g.ijwfps$selectRenderType(displayMode);
            if (rt != lastRt) {
                lastRt = rt;
                lastConsumer = glyphRenderer.ijwfps$getVertexBuilder(rt);
            }
            byte f = flags[i];
            int mainColor = mainColors[i];
            emitCharFallback(
                    lastConsumer,
                    g,
                    pose,
                    m00,
                    m01,
                    m02,
                    m10,
                    m11,
                    m12,
                    m20,
                    m21,
                    m22,
                    m30,
                    m31,
                    m32,
                    xs[i],
                    baseY,
                    mainColor,
                    DirectVertexFormats.argbToAbgr(mainColor),
                    mainShadows[i],
                    (f & FLAG_BOLD) != 0,
                    (f & FLAG_ITALIC) != 0,
                    boldOffsets[i],
                    shadowOffsets[i],
                    light);
        }
    }

    private static void emitEffects(
            Scratch s,
            EffectGlyph whiteEffect,
            GlyphRendererAccess glyphRenderer,
            Font.DisplayMode displayMode,
            Matrix4f pose,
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
        int count = s.effectCount;
        for (int i = 0; i < count; i++) {
            emitSingleEffect(
                    whiteEffect,
                    glyphRenderer,
                    displayMode,
                    pose,
                    m00,
                    m01,
                    m02,
                    m10,
                    m11,
                    m12,
                    m20,
                    m21,
                    m22,
                    m30,
                    m31,
                    m32,
                    s.effectX0[i],
                    s.effectY0[i],
                    s.effectX1[i],
                    s.effectY1[i],
                    0.01F,
                    s.effectColors[i],
                    s.effectShadowColors[i],
                    s.effectShadowOffsets[i],
                    light);
        }
    }

    private static void emitSingleEffect(
            EffectGlyph whiteEffect,
            GlyphRendererAccess glyphRenderer,
            Font.DisplayMode displayMode,
            Matrix4f pose,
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
            float x0,
            float y0,
            float x1,
            float y1,
            float depth,
            int color,
            int shadowColor,
            float shadowOffset,
            int light) {
        if (!(whiteEffect instanceof BakedSheetGlyphFastAccess g)) {
            var renderable = whiteEffect.createEffect(x0, y0, x1, y1, depth, color, shadowColor, shadowOffset);
            VertexConsumer consumer = glyphRenderer.ijwfps$getVertexBuilder(renderable.renderType(displayMode));
            renderable.render(pose, consumer, light, false);
            return;
        }
        RenderType rt = g.ijwfps$selectRenderType(displayMode);
        VertexConsumer consumer = glyphRenderer.ijwfps$getVertexBuilder(rt);
        boolean hasShadow = shadowColor != 0;
        if (DirectVertexFormats.WORLD_GLYPH_FORMAT_VALID && consumer instanceof DirectBufferBuilderAccess direct) {
            int quadCount = hasShadow ? 2 : 1;
            long ptr = direct.ijwfps$reserveRawDirect(quadCount << 2, DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR);
            if (ptr != 0L) {
                float curDepth = depth;
                if (hasShadow) {
                    emitEffectQuadDirect(
                            ptr,
                            g,
                            m00,
                            m01,
                            m02,
                            m10,
                            m11,
                            m12,
                            m20,
                            m21,
                            m22,
                            m30,
                            m31,
                            m32,
                            x0,
                            y0,
                            x1,
                            y1,
                            shadowOffset,
                            curDepth,
                            DirectVertexFormats.argbToAbgr(shadowColor),
                            light);
                    ptr += DirectVertexFormats.QUAD_BYTES_28;
                    curDepth += 0.03F;
                }
                emitEffectQuadDirect(
                        ptr,
                        g,
                        m00,
                        m01,
                        m02,
                        m10,
                        m11,
                        m12,
                        m20,
                        m21,
                        m22,
                        m30,
                        m31,
                        m32,
                        x0,
                        y0,
                        x1,
                        y1,
                        0.0F,
                        curDepth,
                        DirectVertexFormats.argbToAbgr(color),
                        light);
                return;
            }
        }
        float curDepth = depth;
        if (hasShadow) {
            g.ijwfps$addPlainEffect(consumer, pose, x0, y0, x1, y1, shadowOffset, curDepth, shadowColor, light);
            curDepth += 0.03F;
        }
        g.ijwfps$addPlainEffect(consumer, pose, x0, y0, x1, y1, 0.0F, curDepth, color, light);
    }

    private static void emitCharFallback(
            VertexConsumer consumer,
            BakedSheetGlyphFastAccess g,
            Matrix4f pose,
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
            float x,
            float y,
            int color,
            int mainAbgr,
            int shadowColor,
            boolean bold,
            boolean italic,
            float boldOffset,
            float shadowOffset,
            int light) {
        boolean hasShadow = shadowColor != 0;
        if (DirectVertexFormats.WORLD_GLYPH_FORMAT_VALID && consumer instanceof DirectBufferBuilderAccess direct) {
            int quadCount = hasShadow ? (bold ? 4 : 2) : (bold ? 2 : 1);
            long ptr = direct.ijwfps$reserveRawDirect(quadCount << 2, DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR);
            if (ptr != 0L) {
                emitCharQuadsDirect(
                        ptr,
                        g,
                        m00,
                        m01,
                        m02,
                        m10,
                        m11,
                        m12,
                        m20,
                        m21,
                        m22,
                        m30,
                        m31,
                        m32,
                        x,
                        y,
                        mainAbgr,
                        shadowColor,
                        bold,
                        italic,
                        boldOffset,
                        shadowOffset,
                        light);
                return;
            }
        }
        float shearY0 = italic ? g.ijwfps$shearTop() : 0.0F;
        float shearY1 = italic ? g.ijwfps$shearBottom() : 0.0F;
        float thick = bold ? 0.1F : 0.0F;
        float depth = 0.0F;
        if (hasShadow) {
            g.ijwfps$addPlainGlyph(
                    consumer,
                    pose,
                    x + shadowOffset,
                    y + shadowOffset,
                    0.0F,
                    shearY0,
                    shearY1,
                    thick,
                    shadowColor,
                    light);
            if (bold) {
                g.ijwfps$addPlainGlyph(
                        consumer,
                        pose,
                        x + boldOffset + shadowOffset,
                        y + shadowOffset,
                        0.001F,
                        shearY0,
                        shearY1,
                        0.1F,
                        shadowColor,
                        light);
            }
            depth = 0.03F;
        }
        g.ijwfps$addPlainGlyph(consumer, pose, x, y, depth, shearY0, shearY1, thick, color, light);
        if (bold) {
            g.ijwfps$addPlainGlyph(
                    consumer, pose, x + boldOffset, y, depth + 0.001F, shearY0, shearY1, 0.1F, color, light);
        }
    }

    private static long emitCharQuadsDirect(
            long ptr,
            BakedSheetGlyphFastAccess g,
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
            float x,
            float y,
            int mainAbgr,
            int shadowColor,
            boolean bold,
            boolean italic,
            float boldOffset,
            float shadowOffset,
            int light) {
        float shearY0 = italic ? g.ijwfps$shearTop() : 0.0F;
        float shearY1 = italic ? g.ijwfps$shearBottom() : 0.0F;
        float thick = bold ? 0.1F : 0.0F;
        float left = g.ijwfps$left();
        float right = g.ijwfps$right();
        float up = g.ijwfps$up();
        float down = g.ijwfps$down();
        float u0 = g.ijwfps$u0();
        float u1 = g.ijwfps$u1();
        float v0 = g.ijwfps$v0();
        float v1 = g.ijwfps$v1();

        float depth = 0.0F;
        if (shadowColor != 0) {
            int shadowAbgr = DirectVertexFormats.argbToAbgr(shadowColor);
            emitQuadHoisted(
                    ptr,
                    m00,
                    m01,
                    m02,
                    m10,
                    m11,
                    m12,
                    m20,
                    m21,
                    m22,
                    m30,
                    m31,
                    m32,
                    x + shadowOffset,
                    y + shadowOffset,
                    0.0F,
                    left,
                    right,
                    up,
                    down,
                    u0,
                    u1,
                    v0,
                    v1,
                    shearY0,
                    shearY1,
                    thick,
                    shadowAbgr,
                    light);
            ptr += DirectVertexFormats.QUAD_BYTES_28;
            if (bold) {
                emitQuadHoisted(
                        ptr,
                        m00,
                        m01,
                        m02,
                        m10,
                        m11,
                        m12,
                        m20,
                        m21,
                        m22,
                        m30,
                        m31,
                        m32,
                        x + boldOffset + shadowOffset,
                        y + shadowOffset,
                        0.001F,
                        left,
                        right,
                        up,
                        down,
                        u0,
                        u1,
                        v0,
                        v1,
                        shearY0,
                        shearY1,
                        0.1F,
                        shadowAbgr,
                        light);
                ptr += DirectVertexFormats.QUAD_BYTES_28;
            }
            depth = 0.03F;
        }
        emitQuadHoisted(
                ptr, m00, m01, m02, m10, m11, m12, m20, m21, m22, m30, m31, m32, x, y, depth, left, right, up, down, u0,
                u1, v0, v1, shearY0, shearY1, thick, mainAbgr, light);
        ptr += DirectVertexFormats.QUAD_BYTES_28;
        if (bold) {
            emitQuadHoisted(
                    ptr,
                    m00,
                    m01,
                    m02,
                    m10,
                    m11,
                    m12,
                    m20,
                    m21,
                    m22,
                    m30,
                    m31,
                    m32,
                    x + boldOffset,
                    y,
                    depth + 0.001F,
                    left,
                    right,
                    up,
                    down,
                    u0,
                    u1,
                    v0,
                    v1,
                    shearY0,
                    shearY1,
                    0.1F,
                    mainAbgr,
                    light);
            ptr += DirectVertexFormats.QUAD_BYTES_28;
        }
        return ptr;
    }

    private static void emitQuadHoisted(
            long ptr,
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
            float x,
            float y,
            float z,
            float left,
            float right,
            float up,
            float down,
            float u0,
            float u1,
            float v0,
            float v1,
            float shearY0,
            float shearY1,
            float thick,
            int abgr,
            int light) {
        float x0 = x + left;
        float x1 = x + right;
        float ty0 = y + up - thick;
        float ty1 = y + down + thick;
        float lx0 = x0 + shearY0 - thick;
        float lx1 = x0 + shearY1 - thick;
        float rx1 = x1 + shearY1 + thick;
        float rx0 = x1 + shearY0 + thick;

        float mz0 = m20 * z + m30;
        float mz1 = m21 * z + m31;
        float mz2 = m22 * z + m32;

        float m10y0 = m10 * ty0 + mz0;
        float m11y0 = m11 * ty0 + mz1;
        float m12y0 = m12 * ty0 + mz2;
        float m10y1 = m10 * ty1 + mz0;
        float m11y1 = m11 * ty1 + mz1;
        float m12y1 = m12 * ty1 + mz2;

        DirectVertexFormats.putWorldGlyphVertex(
                ptr, m00 * lx0 + m10y0, m01 * lx0 + m11y0, m02 * lx0 + m12y0, u0, v0, light, abgr);
        DirectVertexFormats.putWorldGlyphVertex(
                ptr + 28L, m00 * lx1 + m10y1, m01 * lx1 + m11y1, m02 * lx1 + m12y1, u0, v1, light, abgr);
        DirectVertexFormats.putWorldGlyphVertex(
                ptr + 56L, m00 * rx1 + m10y1, m01 * rx1 + m11y1, m02 * rx1 + m12y1, u1, v1, light, abgr);
        DirectVertexFormats.putWorldGlyphVertex(
                ptr + 84L, m00 * rx0 + m10y0, m01 * rx0 + m11y0, m02 * rx0 + m12y0, u1, v0, light, abgr);
    }

    private static void emitEffectQuadDirect(
            long ptr,
            BakedSheetGlyphFastAccess g,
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
            float x0,
            float y0,
            float x1,
            float y1,
            float offset,
            float z,
            int abgr,
            int light) {
        float lx = x0 + offset;
        float rx = x1 + offset;
        float h1 = y1 + offset;
        float h2 = y0 + offset;
        float u0 = g.ijwfps$u0();
        float u1 = g.ijwfps$u1();
        float v0 = g.ijwfps$v0();
        float v1 = g.ijwfps$v1();
        float mz0 = m20 * z + m30;
        float mz1 = m21 * z + m31;
        float mz2 = m22 * z + m32;

        DirectVertexFormats.putWorldGlyphVertex(
                ptr,
                m00 * lx + m10 * h1 + mz0,
                m01 * lx + m11 * h1 + mz1,
                m02 * lx + m12 * h1 + mz2,
                u0,
                v0,
                light,
                abgr);
        DirectVertexFormats.putWorldGlyphVertex(
                ptr + 28L,
                m00 * rx + m10 * h1 + mz0,
                m01 * rx + m11 * h1 + mz1,
                m02 * rx + m12 * h1 + mz2,
                u0,
                v1,
                light,
                abgr);
        DirectVertexFormats.putWorldGlyphVertex(
                ptr + 56L,
                m00 * rx + m10 * h2 + mz0,
                m01 * rx + m11 * h2 + mz1,
                m02 * rx + m12 * h2 + mz2,
                u1,
                v1,
                light,
                abgr);
        DirectVertexFormats.putWorldGlyphVertex(
                ptr + 84L,
                m00 * lx + m10 * h2 + mz0,
                m01 * lx + m11 * h2 + mz1,
                m02 * lx + m12 * h2 + mz2,
                u1,
                v0,
                light,
                abgr);
    }

    private static final class Scratch implements FormattedCharSink {
        boolean inUse;
        BakedSheetGlyph[] glyphs = new BakedSheetGlyph[INITIAL_GLYPH_CAP];
        float[] xs = new float[INITIAL_GLYPH_CAP];
        int[] mainColors = new int[INITIAL_GLYPH_CAP];
        int[] mainShadowColors = new int[INITIAL_GLYPH_CAP];
        int[] outlineShadowColors = new int[INITIAL_GLYPH_CAP];
        float[] boldOffsets = new float[INITIAL_GLYPH_CAP];
        float[] shadowOffsets = new float[INITIAL_GLYPH_CAP];
        byte[] styleFlags = new byte[INITIAL_GLYPH_CAP];
        int glyphCount;

        float[] effectX0 = new float[INITIAL_EFFECT_CAP];
        float[] effectY0 = new float[INITIAL_EFFECT_CAP];
        float[] effectX1 = new float[INITIAL_EFFECT_CAP];
        float[] effectY1 = new float[INITIAL_EFFECT_CAP];
        int[] effectColors = new int[INITIAL_EFFECT_CAP];
        int[] effectShadowColors = new int[INITIAL_EFFECT_CAP];
        float[] effectShadowOffsets = new float[INITIAL_EFFECT_CAP];
        int effectCount;

        boolean hasBackground;
        float bgLeft;
        float bgTop;
        float bgRight;
        float bgBottom;

        private FontFastAccess fontAccess;
        private FontDescription lastFontDesc;
        private GlyphSource lastGlyphSource;
        private float curX;
        private float baseY;
        private int baseColor;
        private boolean dropShadow;
        private int outlineColor;
        private boolean hasOutline;
        private boolean aborted;

        boolean decode(
                FontFastAccess fontAccess,
                FormattedCharSequence str,
                float startX,
                float startY,
                int baseColor,
                boolean dropShadow,
                int backgroundColor,
                int outlineColor) {
            this.fontAccess = fontAccess;
            this.lastFontDesc = null;
            this.lastGlyphSource = null;
            this.curX = startX;
            this.baseY = startY;
            this.baseColor = baseColor;
            this.dropShadow = dropShadow;
            this.outlineColor = outlineColor;
            this.hasOutline = outlineColor != 0;
            this.glyphCount = 0;
            this.effectCount = 0;
            this.aborted = false;

            this.hasBackground = ARGB.alpha(backgroundColor) != 0;
            if (this.hasBackground) {
                this.bgLeft = startX - 1.0F;
                this.bgTop = startY - 1.0F;
                this.bgRight = startX;
                this.bgBottom = startY + 9.0F;
            }

            str.accept(this);
            return !this.aborted;
        }

        @Override
        public boolean accept(int position, Style style, int codepoint) {
            if (style.isObfuscated() && codepoint != 32) {
                this.aborted = true;
                return false;
            }
            FontDescription fontDesc = style.getFont();
            GlyphSource source = this.lastGlyphSource;
            if (fontDesc != this.lastFontDesc || source == null) {
                source = this.fontAccess.ijwfps$getGlyphSource(fontDesc);
                this.lastFontDesc = fontDesc;
                this.lastGlyphSource = source;
            }
            BakedGlyph glyph = null;
            if (source instanceof FontSetAsciiCache asciiCache) {
                glyph = asciiCache.ijwfps$getAsciiCached(codepoint);
            }
            if (glyph == null) {
                glyph = source.getGlyph(codepoint);
            }

            GlyphInfo info = glyph.info();
            boolean bold = style.isBold();
            float advance = info.getAdvance(bold);
            float shadowOffset = info.getShadowOffset();
            int mainColor = computeTextColor(this.baseColor, style.getColor());
            int mainShadow = computeShadowColor(style, mainColor, this.dropShadow);

            if (glyph instanceof BakedSheetGlyph sheetGlyph) {
                int idx = this.glyphCount;
                if (idx == this.glyphs.length) {
                    growGlyphs();
                }
                this.glyphs[idx] = sheetGlyph;
                this.xs[idx] = this.curX;
                this.mainColors[idx] = mainColor;
                this.mainShadowColors[idx] = mainShadow;
                this.outlineShadowColors[idx] =
                        this.hasOutline ? computeShadowColor(style, this.outlineColor, false) : 0;
                this.boldOffsets[idx] = bold ? info.getBoldOffset() : 0.0F;
                this.shadowOffsets[idx] = shadowOffset;
                byte f = 0;
                if (bold) {
                    f |= FLAG_BOLD;
                }
                if (style.isItalic()) {
                    f |= FLAG_ITALIC;
                }
                this.styleFlags[idx] = f;
                this.glyphCount = idx + 1;
            } else {
                // Space (EmptyGlyph) and INVISIBLE_MISSING_GLYPH return null without allocating.
                // Any custom non-sheet BakedGlyph returns non-null and triggers a clean vanilla fallback.
                if (glyph.createGlyph(0.0F, 0.0F, 0, 0, Style.EMPTY, 0.0F, 0.0F) != null) {
                    this.aborted = true;
                    return false;
                }
            }

            if (this.hasBackground) {
                float xMin = this.curX - 1.0F;
                float xMax = this.curX + advance;
                if (xMin < this.bgLeft) {
                    this.bgLeft = xMin;
                }
                if (xMax > this.bgRight) {
                    this.bgRight = xMax;
                }
            }

            if (style.isStrikethrough() || style.isUnderlined()) {
                float effectX0 = position == 0 ? this.curX - 1.0F : this.curX;
                float effectX1 = this.curX + advance;
                if (style.isStrikethrough()) {
                    addEffect(
                            effectX0,
                            this.baseY + 3.5F,
                            effectX1,
                            this.baseY + 4.5F,
                            mainColor,
                            mainShadow,
                            shadowOffset);
                }
                if (style.isUnderlined()) {
                    addEffect(
                            effectX0,
                            this.baseY + 8.0F,
                            effectX1,
                            this.baseY + 9.0F,
                            mainColor,
                            mainShadow,
                            shadowOffset);
                }
            }

            this.curX += advance;
            return true;
        }

        private void addEffect(float x0, float y0, float x1, float y1, int color, int shadowColor, float shadowOffset) {
            int idx = this.effectCount;
            if (idx == this.effectX0.length) {
                int next = idx << 1;
                this.effectX0 = Arrays.copyOf(this.effectX0, next);
                this.effectY0 = Arrays.copyOf(this.effectY0, next);
                this.effectX1 = Arrays.copyOf(this.effectX1, next);
                this.effectY1 = Arrays.copyOf(this.effectY1, next);
                this.effectColors = Arrays.copyOf(this.effectColors, next);
                this.effectShadowColors = Arrays.copyOf(this.effectShadowColors, next);
                this.effectShadowOffsets = Arrays.copyOf(this.effectShadowOffsets, next);
            }
            this.effectX0[idx] = x0;
            this.effectY0[idx] = y0;
            this.effectX1[idx] = x1;
            this.effectY1[idx] = y1;
            this.effectColors[idx] = color;
            this.effectShadowColors[idx] = shadowColor;
            this.effectShadowOffsets[idx] = shadowOffset;
            this.effectCount = idx + 1;
        }

        private void growGlyphs() {
            int next = this.glyphs.length << 1;
            this.glyphs = Arrays.copyOf(this.glyphs, next);
            this.xs = Arrays.copyOf(this.xs, next);
            this.mainColors = Arrays.copyOf(this.mainColors, next);
            this.mainShadowColors = Arrays.copyOf(this.mainShadowColors, next);
            this.outlineShadowColors = Arrays.copyOf(this.outlineShadowColors, next);
            this.boldOffsets = Arrays.copyOf(this.boldOffsets, next);
            this.shadowOffsets = Arrays.copyOf(this.shadowOffsets, next);
            this.styleFlags = Arrays.copyOf(this.styleFlags, next);
        }

        void clearRefs() {
            if (this.glyphCount > 0) {
                Arrays.fill(this.glyphs, 0, this.glyphCount, null);
                this.glyphCount = 0;
            }
            this.effectCount = 0;
            this.fontAccess = null;
            this.lastFontDesc = null;
            this.lastGlyphSource = null;
        }
    }
}
