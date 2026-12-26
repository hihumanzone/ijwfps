package com.ijwfps.mixin.d7_ui.sodium_baked_glyph_fast;

import com.ijwfps.bridge.render.DirectBufferBuilderAccess;
import com.ijwfps.core.render.RenderThreadStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.caffeinemc.mods.sodium.api.math.MatrixHelper;
import net.caffeinemc.mods.sodium.api.util.ColorARGB;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import net.caffeinemc.mods.sodium.api.vertex.format.common.GlyphVertex;
import net.caffeinemc.mods.sodium.client.render.vertex.VertexConsumerUtils;
import net.minecraft.client.gui.font.glyphs.BakedSheetGlyph;
import net.minecraft.client.gui.font.glyphs.BakedSheetGlyph.EffectInstance;
import net.minecraft.client.gui.font.glyphs.BakedSheetGlyph.GlyphInstance;
import net.minecraft.network.chat.Style;
import org.joml.Matrix4fc;
import org.lwjgl.system.MemoryStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Eliminates the ~1.66 GB/Tour {@code CallbackInfo} collision with Sodium's {@code BakedGlyphMixin}
 * (which injects cancellably into {@code BakedSheetGlyph.render} and {@code buildEffect}) by
 * overwriting the upstream callers {@link BakedSheetGlyph#renderChar} and
 * {@link BakedSheetGlyph#renderEffect}. Resolves {@link VertexBufferWriter} and reserves direct
 * buffer memory once across all 1-4 shadow/bold quads per glyph.
 */
@Mixin(value = BakedSheetGlyph.class, priority = 1100)
public abstract class SodiumBakedGlyphFastMixin {
    private static final int GLYPH_QUAD_BYTES = 112;

    @Shadow
    @Final
    private float left;

    @Shadow
    @Final
    private float right;

    @Shadow
    @Final
    private float up;

    @Shadow
    @Final
    private float down;

    @Shadow
    @Final
    private float u0;

    @Shadow
    @Final
    private float v0;

    @Shadow
    @Final
    private float v1;

    @Shadow
    @Final
    private float u1;

    @Shadow
    private static float extraThickness(boolean bold) {
        return 0.0F;
    }

    @Shadow
    private float shearBottom() {
        return 0.0F;
    }

    @Shadow
    private float shearTop() {
        return 0.0F;
    }

    /**
     * @author IJWFPS
     * @reason Bypass Sodium's cancellable render()/buildEffect() hooks and reserve once per glyph.
     */
    @Overwrite
    private void renderChar(
            GlyphInstance glyphInstance, Matrix4fc pose, VertexConsumer buffer, int packedLightCoords, boolean flat) {
        this.ijwfps$renderCharUnpacked(
                glyphInstance.x(),
                glyphInstance.y(),
                glyphInstance.color(),
                glyphInstance.shadowColor(),
                glyphInstance.style(),
                glyphInstance.boldOffset(),
                glyphInstance.shadowOffset(),
                pose,
                buffer,
                packedLightCoords,
                flat);
    }

    @Unique
    private void ijwfps$renderCharUnpacked(
            float x,
            float y,
            int color,
            int shadowColor,
            Style style,
            float boldOffset,
            float shadowOffset,
            Matrix4fc pose,
            VertexConsumer buffer,
            int packedLightCoords,
            boolean flat) {
        boolean italic = style.isItalic();
        boolean bold = style.isBold();
        boolean hasShadow = shadowColor != 0;
        float zFighter = flat ? 0.0F : 0.001F;
        float shearY0 = italic ? this.shearTop() : 0.0F;
        float shearY1 = italic ? this.shearBottom() : 0.0F;
        float thick = extraThickness(bold);
        float boldThick = 0.1F;

        VertexBufferWriter writer = VertexConsumerUtils.convertOrLog(buffer);
        if (writer == null) {
            float depth;
            if (hasShadow) {
                this.ijwfps$addPlainGlyph(
                        buffer,
                        pose,
                        x + shadowOffset,
                        y + shadowOffset,
                        0.0F,
                        shearY0,
                        shearY1,
                        thick,
                        shadowColor,
                        packedLightCoords);
                if (bold) {
                    this.ijwfps$addPlainGlyph(
                            buffer,
                            pose,
                            x + boldOffset + shadowOffset,
                            y + shadowOffset,
                            zFighter,
                            shearY0,
                            shearY1,
                            boldThick,
                            shadowColor,
                            packedLightCoords);
                }
                depth = flat ? 0.0F : 0.03F;
            } else {
                depth = 0.0F;
            }
            this.ijwfps$addPlainGlyph(buffer, pose, x, y, depth, shearY0, shearY1, thick, color, packedLightCoords);
            if (bold) {
                this.ijwfps$addPlainGlyph(
                        buffer,
                        pose,
                        x + boldOffset,
                        y,
                        depth + zFighter,
                        shearY0,
                        shearY1,
                        boldThick,
                        color,
                        packedLightCoords);
            }
            return;
        }

        int quadCount = hasShadow ? (bold ? 4 : 2) : (bold ? 2 : 1);
        int vertCount = quadCount << 2;

        if (writer instanceof DirectBufferBuilderAccess direct) {
            long directPtr = direct.ijwfps$reserveRawDirect(vertCount, GlyphVertex.FORMAT);
            if (directPtr != 0L) {
                this.ijwfps$emitAllCharQuads(
                        directPtr,
                        pose,
                        x,
                        y,
                        color,
                        shadowColor,
                        hasShadow,
                        shadowOffset,
                        bold,
                        boldOffset,
                        zFighter,
                        flat,
                        shearY0,
                        shearY1,
                        thick,
                        packedLightCoords);
                return;
            }
        }

        MemoryStack stack = RenderThreadStack.acquireStack();
        int sp = stack.getPointer();
        try {
            long mem = stack.nmalloc(16, quadCount * GLYPH_QUAD_BYTES);
            this.ijwfps$emitAllCharQuads(
                    mem,
                    pose,
                    x,
                    y,
                    color,
                    shadowColor,
                    hasShadow,
                    shadowOffset,
                    bold,
                    boldOffset,
                    zFighter,
                    flat,
                    shearY0,
                    shearY1,
                    thick,
                    packedLightCoords);
            writer.sodium$push(stack, mem, vertCount, GlyphVertex.FORMAT);
        } finally {
            stack.setPointer(sp);
        }
    }

    /**
     * @author IJWFPS
     * @reason Bypass Sodium's cancellable buildEffect() hook and reserve once per effect.
     */
    @Overwrite
    private void renderEffect(
            EffectInstance effect, Matrix4fc pose, VertexConsumer buffer, int packedLightCoords, boolean flat) {
        float depth = flat ? 0.0F : effect.depth();
        int shadowColor = effect.shadowColor();
        boolean hasShadow = shadowColor != 0;
        VertexBufferWriter writer = VertexConsumerUtils.convertOrLog(buffer);
        if (writer == null) {
            if (hasShadow) {
                this.ijwfps$addPlainEffect(
                        buffer, pose, effect, effect.shadowOffset(), depth, shadowColor, packedLightCoords);
                depth += flat ? 0.0F : 0.03F;
            }
            this.ijwfps$addPlainEffect(buffer, pose, effect, 0.0F, depth, effect.color(), packedLightCoords);
            return;
        }

        int quadCount = hasShadow ? 2 : 1;
        int vertCount = quadCount << 2;
        int mainAbgr = ColorARGB.toABGR(effect.color());

        if (writer instanceof DirectBufferBuilderAccess direct) {
            long directPtr = direct.ijwfps$reserveRawDirect(vertCount, GlyphVertex.FORMAT);
            if (directPtr != 0L) {
                this.ijwfps$emitAllEffectQuads(
                        directPtr, pose, effect, depth, hasShadow, shadowColor, mainAbgr, flat, packedLightCoords);
                return;
            }
        }

        MemoryStack stack = RenderThreadStack.acquireStack();
        int sp = stack.getPointer();
        try {
            long mem = stack.nmalloc(16, quadCount * GLYPH_QUAD_BYTES);
            this.ijwfps$emitAllEffectQuads(
                    mem, pose, effect, depth, hasShadow, shadowColor, mainAbgr, flat, packedLightCoords);
            writer.sodium$push(stack, mem, vertCount, GlyphVertex.FORMAT);
        } finally {
            stack.setPointer(sp);
        }
    }

    @Unique
    private void ijwfps$emitAllCharQuads(
            long ptr,
            Matrix4fc pose,
            float x,
            float y,
            int color,
            int shadowColor,
            boolean hasShadow,
            float shadowOffset,
            boolean bold,
            float boldOffset,
            float zFighter,
            boolean flat,
            float shearY0,
            float shearY1,
            float thick,
            int light) {
        float depth;
        if (hasShadow) {
            int shadowAbgr = ColorARGB.toABGR(shadowColor);
            this.ijwfps$emitGlyphAt(
                    ptr, pose, x + shadowOffset, y + shadowOffset, 0.0F, shearY0, shearY1, thick, shadowAbgr, light);
            ptr += GLYPH_QUAD_BYTES;
            if (bold) {
                this.ijwfps$emitGlyphAt(
                        ptr,
                        pose,
                        x + boldOffset + shadowOffset,
                        y + shadowOffset,
                        zFighter,
                        shearY0,
                        shearY1,
                        0.1F,
                        shadowAbgr,
                        light);
                ptr += GLYPH_QUAD_BYTES;
            }
            depth = flat ? 0.0F : 0.03F;
        } else {
            depth = 0.0F;
        }
        int mainAbgr = ColorARGB.toABGR(color);
        this.ijwfps$emitGlyphAt(ptr, pose, x, y, depth, shearY0, shearY1, thick, mainAbgr, light);
        if (bold) {
            this.ijwfps$emitGlyphAt(
                    ptr + GLYPH_QUAD_BYTES,
                    pose,
                    x + boldOffset,
                    y,
                    depth + zFighter,
                    shearY0,
                    shearY1,
                    0.1F,
                    mainAbgr,
                    light);
        }
    }

    @Unique
    private void ijwfps$emitAllEffectQuads(
            long ptr,
            Matrix4fc pose,
            EffectInstance effect,
            float depth,
            boolean hasShadow,
            int shadowColor,
            int mainAbgr,
            boolean flat,
            int light) {
        if (hasShadow) {
            int shadowAbgr = ColorARGB.toABGR(shadowColor);
            this.ijwfps$emitEffectAt(ptr, pose, effect, effect.shadowOffset(), depth, shadowAbgr, light);
            ptr += GLYPH_QUAD_BYTES;
            depth += flat ? 0.0F : 0.03F;
        }
        this.ijwfps$emitEffectAt(ptr, pose, effect, 0.0F, depth, mainAbgr, light);
    }

    @Unique
    private void ijwfps$emitGlyphAt(
            long ptr,
            Matrix4fc pose,
            float x,
            float y,
            float z,
            float shearY0,
            float shearY1,
            float thick,
            int abgr,
            int light) {
        float x0 = x + this.left;
        float x1 = x + this.right;
        float ty0 = y + this.up - thick;
        float ty1 = y + this.down + thick;
        ijwfps$putTransformed(ptr, pose, x0 + shearY0 - thick, ty0, z, abgr, this.u0, this.v0, light);
        ijwfps$putTransformed(ptr + 28L, pose, x0 + shearY1 - thick, ty1, z, abgr, this.u0, this.v1, light);
        ijwfps$putTransformed(ptr + 56L, pose, x1 + shearY1 + thick, ty1, z, abgr, this.u1, this.v1, light);
        ijwfps$putTransformed(ptr + 84L, pose, x1 + shearY0 + thick, ty0, z, abgr, this.u1, this.v0, light);
    }

    @Unique
    private void ijwfps$emitEffectAt(
            long ptr, Matrix4fc pose, EffectInstance effect, float offset, float z, int abgr, int light) {
        float x1 = effect.x0() + offset;
        float x2 = effect.x1() + offset;
        float h1 = effect.y1() + offset;
        float h2 = effect.y0() + offset;
        ijwfps$putTransformed(ptr, pose, x1, h1, z, abgr, this.u0, this.v0, light);
        ijwfps$putTransformed(ptr + 28L, pose, x2, h1, z, abgr, this.u0, this.v1, light);
        ijwfps$putTransformed(ptr + 56L, pose, x2, h2, z, abgr, this.u1, this.v1, light);
        ijwfps$putTransformed(ptr + 84L, pose, x1, h2, z, abgr, this.u1, this.v0, light);
    }

    @Unique
    private void ijwfps$addPlainGlyph(
            VertexConsumer builder,
            Matrix4fc pose,
            float x,
            float y,
            float z,
            float shearY0,
            float shearY1,
            float thick,
            int color,
            int light) {
        float x0 = x + this.left;
        float x1 = x + this.right;
        float ty0 = y + this.up - thick;
        float ty1 = y + this.down + thick;
        builder.addVertex(pose, x0 + shearY0 - thick, ty0, z)
                .setColor(color)
                .setUv(this.u0, this.v0)
                .setLight(light);
        builder.addVertex(pose, x0 + shearY1 - thick, ty1, z)
                .setColor(color)
                .setUv(this.u0, this.v1)
                .setLight(light);
        builder.addVertex(pose, x1 + shearY1 + thick, ty1, z)
                .setColor(color)
                .setUv(this.u1, this.v1)
                .setLight(light);
        builder.addVertex(pose, x1 + shearY0 + thick, ty0, z)
                .setColor(color)
                .setUv(this.u1, this.v0)
                .setLight(light);
    }

    @Unique
    private void ijwfps$addPlainEffect(
            VertexConsumer buffer, Matrix4fc pose, EffectInstance effect, float offset, float z, int color, int light) {
        float x1 = effect.x0() + offset;
        float x2 = effect.x1() + offset;
        float h1 = effect.y1() + offset;
        float h2 = effect.y0() + offset;
        buffer.addVertex(pose, x1, h1, z)
                .setColor(color)
                .setUv(this.u0, this.v0)
                .setLight(light);
        buffer.addVertex(pose, x2, h1, z)
                .setColor(color)
                .setUv(this.u0, this.v1)
                .setLight(light);
        buffer.addVertex(pose, x2, h2, z)
                .setColor(color)
                .setUv(this.u1, this.v1)
                .setLight(light);
        buffer.addVertex(pose, x1, h2, z)
                .setColor(color)
                .setUv(this.u1, this.v0)
                .setLight(light);
    }

    @Unique
    private static void ijwfps$putTransformed(
            long ptr, Matrix4fc matrix, float x, float y, float z, int color, float u, float v, int light) {
        GlyphVertex.put(
                ptr,
                MatrixHelper.transformPositionX(matrix, x, y, z),
                MatrixHelper.transformPositionY(matrix, x, y, z),
                MatrixHelper.transformPositionZ(matrix, x, y, z),
                color,
                u,
                v,
                light);
    }
}
