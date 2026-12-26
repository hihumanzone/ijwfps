package com.ijwfps.mixin.d7_ui.glyph_pose_scratch;

import com.ijwfps.bridge.render.BakedSheetGlyphFastAccess;
import com.ijwfps.bridge.render.SafePoseRenderable;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.font.glyphs.BakedSheetGlyph;
import net.minecraft.network.chat.Style;
import org.joml.Matrix3x2fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Direct 2D pose rendering on {@code BakedSheetGlyph$GlyphInstance}, avoiding per-glyph
 * {@code new Matrix4f().mul(Matrix3x2fc)} allocations in GUI and F3 text.
 */
@Mixin(targets = "net.minecraft.client.gui.font.glyphs.BakedSheetGlyph$GlyphInstance")
public abstract class BakedSheetGlyphInstance2dMixin implements SafePoseRenderable {
    @Shadow
    @Final
    private float x;

    @Shadow
    @Final
    private float y;

    @Shadow
    @Final
    private int color;

    @Shadow
    @Final
    private int shadowColor;

    @Shadow
    @Final
    private BakedSheetGlyph glyph;

    @Shadow
    @Final
    private Style style;

    @Shadow
    @Final
    private float boldOffset;

    @Shadow
    @Final
    private float shadowOffset;

    @Override
    public void ijwfps$render2d(Matrix3x2fc pose, VertexConsumer buffer, int packedLightCoords, boolean flat) {
        ((BakedSheetGlyphFastAccess) this.glyph)
                .ijwfps$renderChar2d(
                        this.x,
                        this.y,
                        this.color,
                        this.shadowColor,
                        this.style,
                        this.boldOffset,
                        this.shadowOffset,
                        pose,
                        buffer,
                        packedLightCoords,
                        flat);
    }
}
