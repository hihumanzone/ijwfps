package com.ijwfps.mixin.compat.sodium;

import com.ijwfps.core.render.DirectBufferBuilderAccess;
import com.ijwfps.core.render.RenderThreadStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.caffeinemc.mods.sodium.api.math.MatrixHelper;
import net.caffeinemc.mods.sodium.api.util.ColorARGB;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import net.caffeinemc.mods.sodium.api.vertex.format.common.GlyphVertex;
import net.caffeinemc.mods.sodium.client.render.vertex.VertexConsumerUtils;
import net.minecraft.client.gui.font.glyphs.BakedSheetGlyph;
import net.minecraft.client.gui.font.glyphs.BakedSheetGlyph.EffectInstance;
import org.joml.Matrix4fc;
import org.lwjgl.system.MemoryStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Supersedes Sodium's cancellable {@code @Inject} hooks in {@code BakedGlyphMixin} at priority
 * 1100, eliminating ~630 MB / 15s {@code CallbackInfo} and per-glyph {@code MemoryStack.stackPush()}
 * allocations in text/sign-heavy scenes while writing directly into {@code ByteBufferBuilder}.
 */
@Mixin(value = BakedSheetGlyph.class, priority = 1100)
public abstract class SodiumBakedGlyphFastMixin {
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
     * @reason Eliminate per-glyph CallbackInfo and MemoryStack.stackPush() overhead.
     */
    @Overwrite
    private void render(
            boolean italic,
            float x,
            float y,
            float z,
            Matrix4fc pose,
            VertexConsumer builder,
            int color,
            boolean bold,
            int packedLightCoords) {
        VertexBufferWriter writer = VertexConsumerUtils.convertOrLog(builder);
        float x0 = x + this.left;
        float x1 = x + this.right;
        float y0 = y + this.up;
        float y1 = y + this.down;
        float shearY0 = italic ? this.shearTop() : 0.0F;
        float shearY1 = italic ? this.shearBottom() : 0.0F;
        float extraThickness = extraThickness(bold);

        if (writer == null) {
            builder.addVertex(pose, x0 + shearY0 - extraThickness, y0 - extraThickness, z)
                    .setColor(color)
                    .setUv(this.u0, this.v0)
                    .setLight(packedLightCoords);
            builder.addVertex(pose, x0 + shearY1 - extraThickness, y1 + extraThickness, z)
                    .setColor(color)
                    .setUv(this.u0, this.v1)
                    .setLight(packedLightCoords);
            builder.addVertex(pose, x1 + shearY1 + extraThickness, y1 + extraThickness, z)
                    .setColor(color)
                    .setUv(this.u1, this.v1)
                    .setLight(packedLightCoords);
            builder.addVertex(pose, x1 + shearY0 + extraThickness, y0 - extraThickness, z)
                    .setColor(color)
                    .setUv(this.u1, this.v0)
                    .setLight(packedLightCoords);
            return;
        }

        int abgr = ColorARGB.toABGR(color);
        float ax0 = x0 + shearY0 - extraThickness;
        float bx0 = x0 + shearY1 - extraThickness;
        float cx1 = x1 + shearY1 + extraThickness;
        float dx1 = x1 + shearY0 + extraThickness;
        float ty0 = y0 - extraThickness;
        float ty1 = y1 + extraThickness;

        if (writer instanceof DirectBufferBuilderAccess direct) {
            long directPtr = direct.ijwfps$reserveRawDirect(4, GlyphVertex.FORMAT);
            if (directPtr != 0L) {
                ijwfps$emitGlyphQuad(
                        directPtr,
                        pose,
                        ax0,
                        bx0,
                        cx1,
                        dx1,
                        ty0,
                        ty1,
                        z,
                        abgr,
                        this.u0,
                        this.v0,
                        this.u1,
                        this.v1,
                        packedLightCoords);
                return;
            }
        }

        MemoryStack stack = RenderThreadStack.acquireStack();
        int sp = stack.getPointer();
        try {
            long mem = stack.nmalloc(16, 112);
            ijwfps$emitGlyphQuad(
                    mem,
                    pose,
                    ax0,
                    bx0,
                    cx1,
                    dx1,
                    ty0,
                    ty1,
                    z,
                    abgr,
                    this.u0,
                    this.v0,
                    this.u1,
                    this.v1,
                    packedLightCoords);
            writer.sodium$push(stack, mem, 4, GlyphVertex.FORMAT);
        } finally {
            stack.setPointer(sp);
        }
    }

    /**
     * @author IJWFPS
     * @reason Eliminate per-effect CallbackInfo and MemoryStack.stackPush() overhead.
     */
    @Overwrite
    private void buildEffect(
            EffectInstance effect,
            float offset,
            float z,
            int color,
            VertexConsumer buffer,
            int packedLightCoords,
            Matrix4fc pose) {
        VertexBufferWriter writer = VertexConsumerUtils.convertOrLog(buffer);
        float x1 = effect.x0() + offset;
        float x2 = effect.x1() + offset;
        float h1 = effect.y1() + offset;
        float h2 = effect.y0() + offset;

        if (writer == null) {
            buffer.addVertex(pose, x1, h1, z).setColor(color).setUv(this.u0, this.v0).setLight(packedLightCoords);
            buffer.addVertex(pose, x2, h1, z).setColor(color).setUv(this.u0, this.v1).setLight(packedLightCoords);
            buffer.addVertex(pose, x2, h2, z).setColor(color).setUv(this.u1, this.v1).setLight(packedLightCoords);
            buffer.addVertex(pose, x1, h2, z).setColor(color).setUv(this.u1, this.v0).setLight(packedLightCoords);
            return;
        }

        int abgr = ColorARGB.toABGR(color);
        if (writer instanceof DirectBufferBuilderAccess direct) {
            long directPtr = direct.ijwfps$reserveRawDirect(4, GlyphVertex.FORMAT);
            if (directPtr != 0L) {
                ijwfps$emitEffectQuad(
                        directPtr,
                        pose,
                        x1,
                        x2,
                        h1,
                        h2,
                        z,
                        abgr,
                        this.u0,
                        this.v0,
                        this.u1,
                        this.v1,
                        packedLightCoords);
                return;
            }
        }

        MemoryStack stack = RenderThreadStack.acquireStack();
        int sp = stack.getPointer();
        try {
            long mem = stack.nmalloc(16, 112);
            ijwfps$emitEffectQuad(
                    mem,
                    pose,
                    x1,
                    x2,
                    h1,
                    h2,
                    z,
                    abgr,
                    this.u0,
                    this.v0,
                    this.u1,
                    this.v1,
                    packedLightCoords);
            writer.sodium$push(stack, mem, 4, GlyphVertex.FORMAT);
        } finally {
            stack.setPointer(sp);
        }
    }

    @Unique
    private static void ijwfps$emitGlyphQuad(
            long ptr,
            Matrix4fc pose,
            float ax0,
            float bx0,
            float cx1,
            float dx1,
            float y0,
            float y1,
            float z,
            int abgr,
            float u0,
            float v0,
            float u1,
            float v1,
            int light) {
        ijwfps$putTransformed(ptr, pose, ax0, y0, z, abgr, u0, v0, light);
        ijwfps$putTransformed(ptr + 28L, pose, bx0, y1, z, abgr, u0, v1, light);
        ijwfps$putTransformed(ptr + 56L, pose, cx1, y1, z, abgr, u1, v1, light);
        ijwfps$putTransformed(ptr + 84L, pose, dx1, y0, z, abgr, u1, v0, light);
    }

    @Unique
    private static void ijwfps$emitEffectQuad(
            long ptr,
            Matrix4fc pose,
            float x1,
            float x2,
            float h1,
            float h2,
            float z,
            int abgr,
            float u0,
            float v0,
            float u1,
            float v1,
            int light) {
        ijwfps$putTransformed(ptr, pose, x1, h1, z, abgr, u0, v0, light);
        ijwfps$putTransformed(ptr + 28L, pose, x2, h1, z, abgr, u0, v1, light);
        ijwfps$putTransformed(ptr + 56L, pose, x2, h2, z, abgr, u1, v1, light);
        ijwfps$putTransformed(ptr + 84L, pose, x1, h2, z, abgr, u1, v0, light);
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
