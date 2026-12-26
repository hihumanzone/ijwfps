package com.ijwfps.mixin.d7_ui.glyph_pose_scratch;

import com.ijwfps.bridge.render.BakedSheetGlyphFastAccess;
import com.ijwfps.bridge.render.SafePoseRenderable;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.font.glyphs.BakedSheetGlyph;
import org.joml.Matrix3x2fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Direct 2D pose rendering on {@link BakedSheetGlyph.EffectInstance} (preserving vanilla's
 * {@code flat = false} depth behavior for underline/strikethrough/background quads).
 */
@Mixin(BakedSheetGlyph.EffectInstance.class)
public abstract class BakedSheetEffectInstance2dMixin implements SafePoseRenderable {
    @Shadow
    @Final
    private BakedSheetGlyph glyph;

    @Override
    public void ijwfps$render2d(Matrix3x2fc pose, VertexConsumer buffer, int packedLightCoords, boolean flat) {
        ((BakedSheetGlyphFastAccess) this.glyph)
                .ijwfps$renderEffect2d(
                        (BakedSheetGlyph.EffectInstance) (Object) this, pose, buffer, packedLightCoords, false);
    }
}
