package com.ijwfps.core.render;

import com.ijwfps.bridge.render.BakedSheetGlyphFastAccess;
import com.ijwfps.bridge.render.DirectBufferBuilderAccess;
import com.ijwfps.bridge.render.FontFastAccess;
import com.ijwfps.bridge.render.FontSetAsciiCache;
import com.ijwfps.bridge.render.GlyphRendererAccess;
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
