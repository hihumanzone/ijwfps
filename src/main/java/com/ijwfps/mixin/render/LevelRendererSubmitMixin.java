package com.ijwfps.mixin.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Reuses a persistent clean {@code PoseStack} inside {@code LevelRenderer.submitFeatures} instead of
 * allocating a fresh {@code ArrayDeque<PoseStack.Pose>} and identity pose every frame.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererSubmitMixin {
    @Unique
    private final PoseStack ijwfps$reusableFeaturePoseStack = new PoseStack();

    @Redirect(
            method = "submitFeatures",
            at = @At(value = "NEW", target = "com/mojang/blaze3d/vertex/PoseStack", ordinal = 0))
    private PoseStack ijwfps$reuseFeaturePoseStack() {
        PoseStack stack = this.ijwfps$reusableFeaturePoseStack;
        if (!stack.isEmpty()) {
            while (!stack.isEmpty()) {
                stack.popPose();
            }
        }
        stack.setIdentity();
        return stack;
    }
}
