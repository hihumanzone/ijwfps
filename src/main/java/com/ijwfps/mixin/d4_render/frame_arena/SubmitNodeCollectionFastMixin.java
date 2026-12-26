package com.ijwfps.mixin.d4_render.frame_arena;

import com.ijwfps.core.render.IjwfpsRenderFrameArena;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollection;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Replaces per-submit {@code PoseStack.Pose.copy()} and {@code new Matrix4f(Matrix4fc)} heap
 * allocations inside {@link SubmitNodeCollection} with bounded slab slots from
 * {@link IjwfpsRenderFrameArena} ({@code V3-B3}).
 */
@Mixin(SubmitNodeCollection.class)
public abstract class SubmitNodeCollectionFastMixin {
    @Redirect(
            method = {
                "submitFlame",
                "submitModel",
                "submitCrumblingOverlay",
                "submitBlockModel",
                "submitBreakingBlockModel",
                "submitShapeOutline",
                "submitItem",
                "submitCustomGeometry"
            },
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lcom/mojang/blaze3d/vertex/PoseStack$Pose;copy()Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"))
    private PoseStack.Pose ijwfps$copyPosePooled(PoseStack.Pose instance) {
        return IjwfpsRenderFrameArena.copyPosePooled(instance);
    }

    @Redirect(
            method = {"submitShadow", "submitNameTag", "submitTextPart", "submitLeash", "submitMovingBlock"},
            at = @At(value = "NEW", target = "(Lorg/joml/Matrix4fc;)Lorg/joml/Matrix4f;", remap = false))
    private Matrix4f ijwfps$copyMatrix4fPooled(Matrix4fc src) {
        return IjwfpsRenderFrameArena.copyMatrix4fPooled(src);
    }
}
