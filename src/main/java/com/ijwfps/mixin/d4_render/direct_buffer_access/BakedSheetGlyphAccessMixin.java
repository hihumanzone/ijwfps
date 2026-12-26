package com.ijwfps.mixin.d4_render.direct_buffer_access;

import com.ijwfps.bridge.render.BakedSheetGlyphFastAccess;
import com.ijwfps.bridge.render.DirectBufferBuilderAccess;
import com.ijwfps.core.render.DirectVertexFormats;
import com.ijwfps.core.render.RenderThreadStack;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.GlyphRenderTypes;
import net.minecraft.client.gui.font.glyphs.BakedSheetGlyph;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.network.chat.Style;
import org.joml.Matrix3x2fc;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Exposes read-only {@link BakedSheetGlyph} geometry and direct 2D {@link Matrix3x2fc} glyph/effect
 * emitters (used by {@code ui.glyph_pose_scratch} and {@code ui.text_outline_single_pass}).
 * Pure helper bridge with zero behavioral side effects unless explicitly invoked.
 */
@Mixin(BakedSheetGlyph.class)
public abstract class BakedSheetGlyphAccessMixin implements BakedSheetGlyphFastAccess {
    @Shadow
    @Final
    private GlyphRenderTypes renderTypes;

    @Shadow
    @Final
    private float u0;

    @Shadow
    @Final
    private float u1;

    @Shadow
    @Final
    private float v0;

    @Shadow
    @Final
    private float v1;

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
    private float shearBottom() {
        return 0.0F;
    }

    @Shadow
    private float shearTop() {
        return 0.0F;
    }

    @Override
    public RenderType ijwfps$selectRenderType(Font.DisplayMode displayMode) {
        return this.renderTypes.select(displayMode);
    }

    @Override
    public float ijwfps$left() {
        return this.left;
    }

    @Override
    public float ijwfps$right() {
        return this.right;
    }

    @Override
    public float ijwfps$up() {
        return this.up;
    }

    @Override
    public float ijwfps$down() {
        return this.down;
    }

    @Override
    public float ijwfps$u0() {
        return this.u0;
    }

    @Override
    public float ijwfps$u1() {
        return this.u1;
    }

    @Override
    public float ijwfps$v0() {
        return this.v0;
    }

    @Override
    public float ijwfps$v1() {
        return this.v1;
    }

    @Override
    public float ijwfps$shearTop() {
        return this.shearTop();
    }

    @Override
    public float ijwfps$shearBottom() {
        return this.shearBottom();
    }

    @Override
    public void ijwfps$renderChar2d(
            float x,
            float y,
            int color,
            int shadowColor,
            Style style,
            float boldOffset,
            float shadowOffset,
            Matrix3x2fc pose,
            VertexConsumer buffer,
            int packedLightCoords,
            boolean flat) {
        boolean italic = style.isItalic();
        boolean bold = style.isBold();
        boolean hasShadow = shadowColor != 0;
        float zFighter = flat ? 0.0F : 0.001F;
        float shearY0 = italic ? this.shearTop() : 0.0F;
        float shearY1 = italic ? this.shearBottom() : 0.0F;
        float thick = bold ? 0.1F : 0.0F;

        if (buffer instanceof DirectBufferBuilderAccess direct) {
            int quadCount = hasShadow ? (bold ? 4 : 2) : (bold ? 2 : 1);
            int vertCount = quadCount << 2;
            long guiPtr = DirectVertexFormats.GUI_GLYPH_FORMAT_VALID
                    ? direct.ijwfps$reserveRawDirect(vertCount, DefaultVertexFormat.POSITION_TEX_COLOR)
                    : 0L;
            if (guiPtr != 0L) {
                this.ijwfps$emitChar2dAll(
                        guiPtr,
                        true,
                        pose,
                        x,
                        y,
                        color,
                        shadowColor,
                        hasShadow,
                        bold,
                        boldOffset,
                        shadowOffset,
                        zFighter,
                        flat,
                        shearY0,
                        shearY1,
                        thick,
                        packedLightCoords);
                return;
            }
            long worldPtr = DirectVertexFormats.WORLD_GLYPH_FORMAT_VALID
                    ? direct.ijwfps$reserveRawDirect(vertCount, DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR)
                    : 0L;
            if (worldPtr != 0L) {
                this.ijwfps$emitChar2dAll(
                        worldPtr,
                        false,
                        pose,
                        x,
                        y,
                        color,
                        shadowColor,
                        hasShadow,
                        bold,
                        boldOffset,
                        shadowOffset,
                        zFighter,
                        flat,
                        shearY0,
                        shearY1,
                        thick,
                        packedLightCoords);
                return;
            }
        }

        Matrix4f mat = RenderThreadStack.acquireScratchMat4().identity().mul(pose);
        float depth = 0.0F;
        if (hasShadow) {
            this.ijwfps$addPlainGlyph(
                    buffer,
                    mat,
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
                        mat,
                        x + boldOffset + shadowOffset,
                        y + shadowOffset,
                        zFighter,
                        shearY0,
                        shearY1,
                        0.1F,
                        shadowColor,
                        packedLightCoords);
            }
            depth = flat ? 0.0F : 0.03F;
        }
        this.ijwfps$addPlainGlyph(buffer, mat, x, y, depth, shearY0, shearY1, thick, color, packedLightCoords);
        if (bold) {
            this.ijwfps$addPlainGlyph(
                    buffer, mat, x + boldOffset, y, depth + zFighter, shearY0, shearY1, 0.1F, color, packedLightCoords);
        }
    }

    @Override
    public void ijwfps$renderEffect2d(
            BakedSheetGlyph.EffectInstance effect,
            Matrix3x2fc pose,
            VertexConsumer buffer,
            int packedLightCoords,
            boolean flat) {
        // Note: vanilla EffectInstance.render() always passes flat = false to renderEffect()
        float depth = flat ? 0.0F : effect.depth();
        int shadowColor = effect.shadowColor();
        boolean hasShadow = shadowColor != 0;

        if (buffer instanceof DirectBufferBuilderAccess direct) {
            int quadCount = hasShadow ? 2 : 1;
            int vertCount = quadCount << 2;
            long guiPtr = DirectVertexFormats.GUI_GLYPH_FORMAT_VALID
                    ? direct.ijwfps$reserveRawDirect(vertCount, DefaultVertexFormat.POSITION_TEX_COLOR)
                    : 0L;
            if (guiPtr != 0L) {
                this.ijwfps$emitEffect2dAll(
                        guiPtr, true, pose, effect, depth, hasShadow, shadowColor, flat, packedLightCoords);
                return;
            }
            long worldPtr = DirectVertexFormats.WORLD_GLYPH_FORMAT_VALID
                    ? direct.ijwfps$reserveRawDirect(vertCount, DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR)
                    : 0L;
            if (worldPtr != 0L) {
                this.ijwfps$emitEffect2dAll(
                        worldPtr, false, pose, effect, depth, hasShadow, shadowColor, flat, packedLightCoords);
                return;
            }
        }

        Matrix4f mat = RenderThreadStack.acquireScratchMat4().identity().mul(pose);
        if (hasShadow) {
            this.ijwfps$addPlainEffect(
                    buffer,
                    mat,
                    effect.x0(),
                    effect.y0(),
                    effect.x1(),
                    effect.y1(),
                    effect.shadowOffset(),
                    depth,
                    shadowColor,
                    packedLightCoords);
            depth += flat ? 0.0F : 0.03F;
        }
        this.ijwfps$addPlainEffect(
                buffer,
                mat,
                effect.x0(),
                effect.y0(),
                effect.x1(),
                effect.y1(),
                0.0F,
                depth,
                effect.color(),
                packedLightCoords);
    }

    @Override
    public void ijwfps$addPlainGlyph(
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

    @Override
    public void ijwfps$addPlainEffect(
            VertexConsumer buffer,
            Matrix4fc pose,
            float x0,
            float y0,
            float x1,
            float y1,
            float offset,
            float z,
            int color,
            int light) {
        float lx = x0 + offset;
        float rx = x1 + offset;
        float h1 = y1 + offset;
        float h2 = y0 + offset;
        buffer.addVertex(pose, lx, h1, z)
                .setColor(color)
                .setUv(this.u0, this.v0)
                .setLight(light);
        buffer.addVertex(pose, rx, h1, z)
                .setColor(color)
                .setUv(this.u0, this.v1)
                .setLight(light);
        buffer.addVertex(pose, rx, h2, z)
                .setColor(color)
                .setUv(this.u1, this.v1)
                .setLight(light);
        buffer.addVertex(pose, lx, h2, z)
                .setColor(color)
                .setUv(this.u1, this.v0)
                .setLight(light);
    }

    @Unique
    private void ijwfps$emitChar2dAll(
            long ptr,
            boolean guiFormat,
            Matrix3x2fc pose,
            float x,
            float y,
            int color,
            int shadowColor,
            boolean hasShadow,
            boolean bold,
            float boldOffset,
            float shadowOffset,
            float zFighter,
            boolean flat,
            float shearY0,
            float shearY1,
            float thick,
            int packedLightCoords) {
        int quadBytes = guiFormat ? DirectVertexFormats.QUAD_BYTES_24 : DirectVertexFormats.QUAD_BYTES_28;
        float m00 = pose.m00();
        float m01 = pose.m01();
        float m10 = pose.m10();
        float m11 = pose.m11();
        float m20 = pose.m20();
        float m21 = pose.m21();
        float depth = 0.0F;
        if (hasShadow) {
            int shadowAbgr = DirectVertexFormats.argbToAbgr(shadowColor);
            this.ijwfps$emitGlyph2dDirect(
                    ptr,
                    guiFormat,
                    m00,
                    m01,
                    m10,
                    m11,
                    m20,
                    m21,
                    x + shadowOffset,
                    y + shadowOffset,
                    0.0F,
                    shearY0,
                    shearY1,
                    thick,
                    shadowAbgr,
                    packedLightCoords);
            ptr += quadBytes;
            if (bold) {
                this.ijwfps$emitGlyph2dDirect(
                        ptr,
                        guiFormat,
                        m00,
                        m01,
                        m10,
                        m11,
                        m20,
                        m21,
                        x + boldOffset + shadowOffset,
                        y + shadowOffset,
                        zFighter,
                        shearY0,
                        shearY1,
                        0.1F,
                        shadowAbgr,
                        packedLightCoords);
                ptr += quadBytes;
            }
            depth = flat ? 0.0F : 0.03F;
        }
        int mainAbgr = DirectVertexFormats.argbToAbgr(color);
        this.ijwfps$emitGlyph2dDirect(
                ptr,
                guiFormat,
                m00,
                m01,
                m10,
                m11,
                m20,
                m21,
                x,
                y,
                depth,
                shearY0,
                shearY1,
                thick,
                mainAbgr,
                packedLightCoords);
        if (bold) {
            this.ijwfps$emitGlyph2dDirect(
                    ptr + quadBytes,
                    guiFormat,
                    m00,
                    m01,
                    m10,
                    m11,
                    m20,
                    m21,
                    x + boldOffset,
                    y,
                    depth + zFighter,
                    shearY0,
                    shearY1,
                    0.1F,
                    mainAbgr,
                    packedLightCoords);
        }
    }

    @Unique
    private void ijwfps$emitEffect2dAll(
            long ptr,
            boolean guiFormat,
            Matrix3x2fc pose,
            BakedSheetGlyph.EffectInstance effect,
            float depth,
            boolean hasShadow,
            int shadowColor,
            boolean flat,
            int packedLightCoords) {
        int quadBytes = guiFormat ? DirectVertexFormats.QUAD_BYTES_24 : DirectVertexFormats.QUAD_BYTES_28;
        float m00 = pose.m00();
        float m01 = pose.m01();
        float m10 = pose.m10();
        float m11 = pose.m11();
        float m20 = pose.m20();
        float m21 = pose.m21();
        if (hasShadow) {
            this.ijwfps$emitEffect2dDirect(
                    ptr,
                    guiFormat,
                    m00,
                    m01,
                    m10,
                    m11,
                    m20,
                    m21,
                    effect.x0(),
                    effect.y0(),
                    effect.x1(),
                    effect.y1(),
                    effect.shadowOffset(),
                    depth,
                    DirectVertexFormats.argbToAbgr(shadowColor),
                    packedLightCoords);
            ptr += quadBytes;
            depth += flat ? 0.0F : 0.03F;
        }
        this.ijwfps$emitEffect2dDirect(
                ptr,
                guiFormat,
                m00,
                m01,
                m10,
                m11,
                m20,
                m21,
                effect.x0(),
                effect.y0(),
                effect.x1(),
                effect.y1(),
                0.0F,
                depth,
                DirectVertexFormats.argbToAbgr(effect.color()),
                packedLightCoords);
    }

    @Unique
    private void ijwfps$emitGlyph2dDirect(
            long ptr,
            boolean guiFormat,
            float m00,
            float m01,
            float m10,
            float m11,
            float m20,
            float m21,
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
        float lx0 = x0 + shearY0 - thick;
        float lx1 = x0 + shearY1 - thick;
        float rx1 = x1 + shearY1 + thick;
        float rx0 = x1 + shearY0 + thick;

        float m10y0 = m10 * ty0 + m20;
        float m11y0 = m11 * ty0 + m21;
        float m10y1 = m10 * ty1 + m20;
        float m11y1 = m11 * ty1 + m21;

        if (guiFormat) {
            DirectVertexFormats.putGuiGlyphVertex(ptr, m00 * lx0 + m10y0, m01 * lx0 + m11y0, z, this.u0, this.v0, abgr);
            DirectVertexFormats.putGuiGlyphVertex(
                    ptr + 24L, m00 * lx1 + m10y1, m01 * lx1 + m11y1, z, this.u0, this.v1, abgr);
            DirectVertexFormats.putGuiGlyphVertex(
                    ptr + 48L, m00 * rx1 + m10y1, m01 * rx1 + m11y1, z, this.u1, this.v1, abgr);
            DirectVertexFormats.putGuiGlyphVertex(
                    ptr + 72L, m00 * rx0 + m10y0, m01 * rx0 + m11y0, z, this.u1, this.v0, abgr);
        } else {
            DirectVertexFormats.putWorldGlyphVertex(
                    ptr, m00 * lx0 + m10y0, m01 * lx0 + m11y0, z, this.u0, this.v0, light, abgr);
            DirectVertexFormats.putWorldGlyphVertex(
                    ptr + 28L, m00 * lx1 + m10y1, m01 * lx1 + m11y1, z, this.u0, this.v1, light, abgr);
            DirectVertexFormats.putWorldGlyphVertex(
                    ptr + 56L, m00 * rx1 + m10y1, m01 * rx1 + m11y1, z, this.u1, this.v1, light, abgr);
            DirectVertexFormats.putWorldGlyphVertex(
                    ptr + 84L, m00 * rx0 + m10y0, m01 * rx0 + m11y0, z, this.u1, this.v0, light, abgr);
        }
    }

    @Unique
    private void ijwfps$emitEffect2dDirect(
            long ptr,
            boolean guiFormat,
            float m00,
            float m01,
            float m10,
            float m11,
            float m20,
            float m21,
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

        if (guiFormat) {
            DirectVertexFormats.putGuiGlyphVertex(
                    ptr, m00 * lx + m10 * h1 + m20, m01 * lx + m11 * h1 + m21, z, this.u0, this.v0, abgr);
            DirectVertexFormats.putGuiGlyphVertex(
                    ptr + 24L, m00 * rx + m10 * h1 + m20, m01 * rx + m11 * h1 + m21, z, this.u0, this.v1, abgr);
            DirectVertexFormats.putGuiGlyphVertex(
                    ptr + 48L, m00 * rx + m10 * h2 + m20, m01 * rx + m11 * h2 + m21, z, this.u1, this.v1, abgr);
            DirectVertexFormats.putGuiGlyphVertex(
                    ptr + 72L, m00 * lx + m10 * h2 + m20, m01 * lx + m11 * h2 + m21, z, this.u1, this.v0, abgr);
        } else {
            DirectVertexFormats.putWorldGlyphVertex(
                    ptr, m00 * lx + m10 * h1 + m20, m01 * lx + m11 * h1 + m21, z, this.u0, this.v0, light, abgr);
            DirectVertexFormats.putWorldGlyphVertex(
                    ptr + 28L, m00 * rx + m10 * h1 + m20, m01 * rx + m11 * h1 + m21, z, this.u0, this.v1, light, abgr);
            DirectVertexFormats.putWorldGlyphVertex(
                    ptr + 56L, m00 * rx + m10 * h2 + m20, m01 * rx + m11 * h2 + m21, z, this.u1, this.v1, light, abgr);
            DirectVertexFormats.putWorldGlyphVertex(
                    ptr + 84L, m00 * lx + m10 * h2 + m20, m01 * lx + m11 * h2 + m21, z, this.u1, this.v0, light, abgr);
        }
    }
}
