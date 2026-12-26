package com.ijwfps.mixin.d7_ui.glyph_pose_scratch;

import com.ijwfps.bridge.render.SafePoseRenderable;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.renderer.state.gui.GlyphRenderState;
import org.joml.Matrix3x2fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Eliminates per-glyph {@code new Matrix4f().mul(this.pose)} allocations in
 * {@link GlyphRenderState#buildVertices} for verified {@link SafePoseRenderable} instances while
 * falling back to fresh {@code Matrix4f} allocation for custom modded {@link TextRenderable}s.
 */
@Mixin(GlyphRenderState.class)
public abstract class GlyphRenderStateMixin {
    @Shadow
    @Final
    private Matrix3x2fc pose;

    @Shadow
    @Final
    private TextRenderable renderable;

    @Inject(method = "buildVertices", at = @At("HEAD"), cancellable = true)
    private void ijwfps$buildVertices2d(VertexConsumer vertexConsumer, CallbackInfo ci) {
        if (this.renderable instanceof SafePoseRenderable fast) {
            fast.ijwfps$render2d(this.pose, vertexConsumer, 15728880, true);
            ci.cancel();
        }
    }
}
