package com.ijwfps.core.render;

import com.ijwfps.bridge.render.DirectBufferBuilderAccess;
import com.ijwfps.bridge.render.FontFastAccess;
import com.ijwfps.bridge.render.GlyphRendererAccess;
import com.ijwfps.bridge.render.TextFeatureBuilderAccess;
import com.ijwfps.bridge.v5.IjwfpsRenderTypeRendererAccess;
import com.ijwfps.bridge.v5.IrisShaderStateBridge;
import com.ijwfps.engine.text.RetainedTextQuadCache;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.renderer.feature.TextFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.jspecify.annotations.Nullable;

/**
 * Two-pass glowing text un-interleaver for {@code TextFeatureRenderer.buildGroup}
 * ({@code V5-RFC-007}), composing seamlessly with {@link RetainedTextQuadCache} ({@code V5-RFC-008}).
 *
 * <p>When {@code Group.canReorder == true} and no Iris shader pack is active, emits all
 * {@code Font.DisplayMode.NORMAL} 8x outlines of each contiguous glowing run before all
 * {@code Font.DisplayMode.POLYGON_OFFSET} foregrounds. Because {@code Group.getOrAddDraw} already
 * merges all {@code NORMAL} draws before all {@code POLYGON_OFFSET} draws, the final GPU draw
 * stream and pixel output are 100% bit-identical (Class B + Class C exact) while collapsing
 * hundreds of reopened interleaved slices into 2 contiguous slices — keeping {@code RFC-040}
 * zero-copy direct staging active on 100% of frames.
 */
public final class TextFeatureBatchUninterleaver {
    private static final ReusableGlyphVisitor RENDER_VISITOR = new ReusableGlyphVisitor();
    private static RetainedTextQuadCache.@Nullable CompiledEntry[] runEntriesScratch =
            new RetainedTextQuadCache.CompiledEntry[256];
    private static @Nullable Matrix4fc[] runPosesScratch = new Matrix4fc[256];
    private static int[] runLightsScratch = new int[256];
    private static boolean inUse;

    private TextFeatureBatchUninterleaver() {}

    public static boolean tryBuildGroup(
            TextFeatureRenderer renderer, Font font, List<TextFeatureRenderer.Submit> submits) {
        int n = submits.size();
        if (n < 2
                || !RenderThreadStack.isRenderThreadFast()
                || !(renderer instanceof IjwfpsRenderTypeRendererAccess ra)
                || !ra.ijwfps$isCurrentGroupReorderable()
                || !(renderer instanceof TextFeatureBuilderAccess builderAccess)
                || !(font instanceof FontFastAccess fontAccess)
                || IrisShaderStateBridge.isShaderPackInUse()) {
            return false;
        }

        // Fast pre-scan: only intercept when at least one contiguous pair of glowing submits exists
        boolean hasAdjacentGlowing = false;
        boolean prevGlowing = false;
        for (int i = 0; i < n; i++) {
            boolean cur = isGlowingText(submits.get(i));
            if (cur && prevGlowing) {
                hasAdjacentGlowing = true;
                break;
            }
            prevGlowing = cur;
        }
        if (!hasAdjacentGlowing || inUse) {
            return false;
        }

        inUse = true;
        ReusableGlyphVisitor visitor = RENDER_VISITOR;
        visitor.builder = builderAccess;
        boolean retainedActive = RetainedTextQuadCache.isEnabledAndActive();
        if (retainedActive) {
            RetainedTextQuadCache.advanceFrame();
        }
        try {
            int i = 0;
            while (i < n) {
                TextFeatureRenderer.Submit sub = submits.get(i);
                if (isGlowingText(sub) && i + 1 < n && isGlowingText(submits.get(i + 1))) {
                    int runEnd = i + 2;
                    while (runEnd < n && isGlowingText(submits.get(runEnd))) {
                        runEnd++;
                    }
                    if (retainedActive) {
                        emitGlowingRunRetained(font, fontAccess, builderAccess, visitor, submits, i, runEnd);
                    } else {
                        emitGlowingRunDirect(font, visitor, submits, i, runEnd);
                    }
                    i = runEnd;
                } else {
                    emitSingleSubmit(font, visitor, sub);
                    i++;
                }
            }
            return true;
        } finally {
            visitor.builder = null;
            inUse = false;
        }
    }

    private static boolean isGlowingText(TextFeatureRenderer.Submit sub) {
        return sub.content() instanceof TextFeatureRenderer.Content.Text t && t.outlineColor() != 0;
    }

    private static void ensureRunScratch(int runLen) {
        if (runEntriesScratch.length < runLen) {
            int nextCap = Math.max(runLen, runEntriesScratch.length << 1);
            runEntriesScratch = new RetainedTextQuadCache.CompiledEntry[nextCap];
            runPosesScratch = new Matrix4fc[nextCap];
            runLightsScratch = new int[nextCap];
        }
    }

    private static void emitGlowingRunRetained(
            Font font,
            FontFastAccess fontAccess,
            TextFeatureBuilderAccess builderAccess,
            ReusableGlyphVisitor visitor,
            List<TextFeatureRenderer.Submit> submits,
            int start,
            int end) {
        int runLen = end - start;
        ensureRunScratch(runLen);
        RetainedTextQuadCache.@Nullable CompiledEntry[] entries = runEntriesScratch;
        @Nullable Matrix4fc[] poses = runPosesScratch;
        int[] lights = runLightsScratch;

        boolean allRetained = true;
        RenderType sharedOutlineRt = null;
        boolean singleOutlineSheet = true;
        int totalOutlineQuads = 0;

        RenderType sharedMainRt = null;
        boolean singleMainSheet = true;
        int totalMainQuads = 0;
        boolean clearedInline = false;

        try {
            for (int k = 0; k < runLen; k++) {
                TextFeatureRenderer.Submit sub = submits.get(start + k);
                TextFeatureRenderer.Content.Text t = (TextFeatureRenderer.Content.Text) sub.content();
                poses[k] = sub.pose();
                lights[k] = sub.lightCoords();
                RetainedTextQuadCache.CompiledEntry entry = null;
                try {
                    entry = TextFeatureFastEmitter.getOrCompileRetained(
                            font,
                            fontAccess,
                            t.string(),
                            t.x(),
                            t.y(),
                            t.color(),
                            false,
                            0,
                            t.outlineColor(),
                            Font.DisplayMode.POLYGON_OFFSET);
                } catch (Throwable ex) {
                    RetainedTextQuadCache.tripBreaker("compile failure in glowing run", ex);
                }
                entries[k] = entry;
                if (entry == null) {
                    allRetained = false;
                    singleOutlineSheet = false;
                    singleMainSheet = false;
                    continue;
                }
                int oq = entry.outlineQuadCount();
                if (oq > 0) {
                    totalOutlineQuads += oq;
                    RenderType rt = entry.singleOutlineRenderType();
                    if (rt == null || !rt.canConsolidateConsecutiveGeometry()) {
                        singleOutlineSheet = false;
                    } else if (sharedOutlineRt == null) {
                        sharedOutlineRt = rt;
                    } else if (sharedOutlineRt != rt) {
                        singleOutlineSheet = false;
                    }
                }
                int mq = entry.mainQuadCount();
                if (mq > 0) {
                    totalMainQuads += mq;
                    RenderType rt = entry.singleMainRenderType();
                    if (rt == null || !rt.canConsolidateConsecutiveGeometry()) {
                        singleMainSheet = false;
                    } else if (sharedMainRt == null) {
                        sharedMainRt = rt;
                    } else if (sharedMainRt != rt) {
                        singleMainSheet = false;
                    }
                }
            }

            // PASS 1: ALL NORMAL 8x OUTLINES CONTIGUOUSLY
            if (!allRetained
                    || !singleOutlineSheet
                    || sharedOutlineRt == null
                    || totalOutlineQuads <= 0
                    || !DirectVertexFormats.WORLD_GLYPH_FORMAT_VALID
                    || !emitOutlineRunBatched(
                            builderAccess, sharedOutlineRt, totalOutlineQuads, entries, poses, lights, runLen)) {
                emitOutlineRunFallback(font, visitor, submits, start, entries, runLen);
            }

            // PASS 2: ALL POLYGON_OFFSET FOREGROUNDS + EFFECTS CONTIGUOUSLY
            if (allRetained
                    && singleMainSheet
                    && sharedMainRt != null
                    && totalMainQuads > 0
                    && DirectVertexFormats.WORLD_GLYPH_FORMAT_VALID
                    && emitMainRunBatchedAndClear(
                            builderAccess, sharedMainRt, totalMainQuads, entries, poses, lights, runLen)) {
                clearedInline = true;
            } else {
                emitMainRunFallback(font, visitor, submits, start, entries, runLen);
            }
        } finally {
            if (!clearedInline) {
                Arrays.fill(entries, 0, runLen, null);
                Arrays.fill(poses, 0, runLen, null);
            }
        }
    }

    private static boolean emitOutlineRunBatched(
            TextFeatureBuilderAccess builderAccess,
            RenderType sharedOutlineRt,
            int totalOutlineQuads,
            RetainedTextQuadCache.@Nullable CompiledEntry[] entries,
            @Nullable Matrix4fc[] poses,
            int[] lights,
            int runLen) {
        VertexConsumer consumer = builderAccess.ijwfps$getVertexBuilder(sharedOutlineRt);
        if (!(consumer instanceof DirectBufferBuilderAccess direct)) {
            return false;
        }
        long ptr =
                direct.ijwfps$reserveRawDirect(totalOutlineQuads << 2, DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR);
        if (ptr == 0L) {
            return false;
        }
        for (int k = 0; k < runLen; k++) {
            RetainedTextQuadCache.CompiledEntry entry = entries[k];
            Matrix4fc pose = poses[k];
            if (entry != null && pose != null) {
                ptr = RetainedTextQuadCache.emitOutlineToDirectPtr(ptr, entry, pose, lights[k]);
            }
        }
        return true;
    }

    private static boolean emitMainRunBatchedAndClear(
            TextFeatureBuilderAccess builderAccess,
            RenderType sharedMainRt,
            int totalMainQuads,
            RetainedTextQuadCache.@Nullable CompiledEntry[] entries,
            @Nullable Matrix4fc[] poses,
            int[] lights,
            int runLen) {
        VertexConsumer consumer = builderAccess.ijwfps$getVertexBuilder(sharedMainRt);
        if (!(consumer instanceof DirectBufferBuilderAccess direct)) {
            return false;
        }
        long ptr = direct.ijwfps$reserveRawDirect(totalMainQuads << 2, DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR);
        if (ptr == 0L) {
            return false;
        }
        for (int k = 0; k < runLen; k++) {
            RetainedTextQuadCache.CompiledEntry entry = entries[k];
            Matrix4fc pose = poses[k];
            entries[k] = null;
            poses[k] = null;
            if (entry != null && pose != null) {
                ptr = RetainedTextQuadCache.emitMainToDirectPtr(ptr, entry, pose, lights[k]);
            }
        }
        return true;
    }

    private static void emitOutlineRunFallback(
            Font font,
            ReusableGlyphVisitor visitor,
            List<TextFeatureRenderer.Submit> submits,
            int start,
            RetainedTextQuadCache.@Nullable CompiledEntry[] entries,
            int runLen) {
        for (int k = 0; k < runLen; k++) {
            TextFeatureRenderer.Submit sub = submits.get(start + k);
            RetainedTextQuadCache.CompiledEntry entry = entries[k];
            visitor.setFromSubmit(sub, Font.DisplayMode.NORMAL);
            if (entry != null) {
                RetainedTextQuadCache.tryEmitOutline(entry, visitor, sub.pose(), sub.lightCoords());
            } else {
                TextFeatureRenderer.Content.Text t = (TextFeatureRenderer.Content.Text) sub.content();
                if (!TextFeatureFastEmitter.tryRenderOutlineOnly(
                        font, visitor, t.string(), t.x(), t.y(), t.color(), t.outlineColor())) {
                    font.prepare8xTextOutline(t.string(), t.x(), t.y(), t.outlineColor())
                            .visit(visitor);
                }
            }
        }
    }

    private static void emitMainRunFallback(
            Font font,
            ReusableGlyphVisitor visitor,
            List<TextFeatureRenderer.Submit> submits,
            int start,
            RetainedTextQuadCache.@Nullable CompiledEntry[] entries,
            int runLen) {
        for (int k = 0; k < runLen; k++) {
            TextFeatureRenderer.Submit sub = submits.get(start + k);
            RetainedTextQuadCache.CompiledEntry entry = entries[k];
            visitor.setFromSubmit(sub, Font.DisplayMode.POLYGON_OFFSET);
            if (entry != null) {
                RetainedTextQuadCache.tryEmitMain(entry, visitor, sub.pose(), sub.lightCoords());
            } else {
                TextFeatureRenderer.Content.Text t = (TextFeatureRenderer.Content.Text) sub.content();
                if (!TextFeatureFastEmitter.tryRenderMainOnly(
                        font, visitor, t.string(), t.x(), t.y(), t.color(), t.outlineColor())) {
                    font.prepareText(t.string(), t.x(), t.y(), t.color(), false, false, 0)
                            .visit(visitor);
                }
            }
        }
    }

    private static void emitGlowingRunDirect(
            Font font, ReusableGlyphVisitor visitor, List<TextFeatureRenderer.Submit> submits, int start, int end) {
        // PASS 1: ALL NORMAL 8x OUTLINES
        for (int k = start; k < end; k++) {
            TextFeatureRenderer.Submit sub = submits.get(k);
            TextFeatureRenderer.Content.Text t = (TextFeatureRenderer.Content.Text) sub.content();
            visitor.setFromSubmit(sub, Font.DisplayMode.NORMAL);
            if (!TextFeatureFastEmitter.tryRenderOutlineOnly(
                    font, visitor, t.string(), t.x(), t.y(), t.color(), t.outlineColor())) {
                font.prepare8xTextOutline(t.string(), t.x(), t.y(), t.outlineColor())
                        .visit(visitor);
            }
        }
        // PASS 2: ALL POLYGON_OFFSET FOREGROUNDS + EFFECTS
        for (int k = start; k < end; k++) {
            TextFeatureRenderer.Submit sub = submits.get(k);
            TextFeatureRenderer.Content.Text t = (TextFeatureRenderer.Content.Text) sub.content();
            visitor.setFromSubmit(sub, Font.DisplayMode.POLYGON_OFFSET);
            if (!TextFeatureFastEmitter.tryRenderMainOnly(
                    font, visitor, t.string(), t.x(), t.y(), t.color(), t.outlineColor())) {
                font.prepareText(t.string(), t.x(), t.y(), t.color(), false, false, 0)
                        .visit(visitor);
            }
        }
    }

    private static void emitSingleSubmit(Font font, ReusableGlyphVisitor visitor, TextFeatureRenderer.Submit sub) {
        visitor.setFromSubmit(sub, sub.displayMode());
        TextFeatureRenderer.Content content = sub.content();
        if (content instanceof TextFeatureRenderer.Content.Text t) {
            if (!TextFeatureFastEmitter.tryRenderText(
                    font,
                    visitor,
                    t.string(),
                    t.x(),
                    t.y(),
                    t.color(),
                    t.dropShadow(),
                    t.backgroundColor(),
                    t.outlineColor())) {
                if (t.outlineColor() == 0) {
                    font.prepareText(t.string(), t.x(), t.y(), t.color(), t.dropShadow(), false, t.backgroundColor())
                            .visit(visitor);
                } else {
                    Font.PreparedText outline = font.prepare8xTextOutline(t.string(), t.x(), t.y(), t.outlineColor());
                    Font.PreparedText fg = font.prepareText(t.string(), t.x(), t.y(), t.color(), false, false, 0);
                    visitor.displayMode = Font.DisplayMode.NORMAL;
                    outline.visit(visitor);
                    visitor.displayMode = Font.DisplayMode.POLYGON_OFFSET;
                    fg.visit(visitor);
                }
            }
        } else if (content instanceof TextFeatureRenderer.Content.StandaloneBackground bg) {
            visitor.acceptRenderable(font.prepareBackground(bg.x0(), bg.y0(), bg.x1(), bg.y1(), bg.color()));
        }
    }

    private static final class ReusableGlyphVisitor implements Font.GlyphVisitor, GlyphRendererAccess {
        final Matrix4f pose = new Matrix4f();
        int lightCoords = 15728880;
        Font.DisplayMode displayMode = Font.DisplayMode.NORMAL;

        @Nullable
        TextFeatureBuilderAccess builder;

        void setFromSubmit(TextFeatureRenderer.Submit sub, Font.DisplayMode mode) {
            this.pose.set(sub.pose());
            this.lightCoords = sub.lightCoords();
            this.displayMode = mode;
        }

        @Override
        public void acceptRenderable(TextRenderable renderable) {
            TextFeatureBuilderAccess b = this.builder;
            if (b != null) {
                VertexConsumer vc = b.ijwfps$getVertexBuilder(renderable.renderType(this.displayMode));
                renderable.render(this.pose, vc, this.lightCoords, false);
            }
        }

        @Override
        public Matrix4f ijwfps$pose() {
            return this.pose;
        }

        @Override
        public int ijwfps$lightCoords() {
            return this.lightCoords;
        }

        @Override
        public Font.DisplayMode ijwfps$displayMode() {
            return this.displayMode;
        }

        @Override
        public void ijwfps$setDisplayMode(Font.DisplayMode mode) {
            this.displayMode = mode;
        }

        @Override
        public VertexConsumer ijwfps$getVertexBuilder(RenderType renderType) {
            TextFeatureBuilderAccess b = this.builder;
            if (b == null) {
                throw new IllegalStateException("ReusableGlyphVisitor has no active TextFeatureBuilderAccess");
            }
            return b.ijwfps$getVertexBuilder(renderType);
        }
    }
}
