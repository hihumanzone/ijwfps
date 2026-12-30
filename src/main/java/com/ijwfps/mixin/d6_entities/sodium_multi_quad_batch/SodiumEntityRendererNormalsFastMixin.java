package com.ijwfps.mixin.d6_entities.sodium_multi_quad_batch;

import com.ijwfps.core.render.CardinalNormalCache;
import com.ijwfps.core.render.SodiumMultiQuadBatchEmitter;
import com.ijwfps.engine.entity.EntityFastPathConfig;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.caffeinemc.mods.sodium.client.render.immediate.model.EntityRenderer;
import org.joml.Matrix3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Replaces {@link Matrix3f#equals(Object)} and 6× {@code MatrixHelper.transformNormal} calls inside
 * Sodium's {@code EntityRenderer.prepareNormalsIfChanged} with 4-slot L1d {@link CardinalNormalCache}
 * (when {@code V5-RFC-013} is active) or direct 9-float comparison + 3-axis normal computation.
 */
@Mixin(value = EntityRenderer.class, remap = false)
public abstract class SodiumEntityRendererNormalsFastMixin {
    @Shadow
    @Final
    private static int[] CUBE_FACE_NORMAL;

    @Unique
    private static float ijwfps$prevM00 = Float.NaN;

    @Unique
    private static float ijwfps$prevM01;

    @Unique
    private static float ijwfps$prevM02;

    @Unique
    private static float ijwfps$prevM10;

    @Unique
    private static float ijwfps$prevM11;

    @Unique
    private static float ijwfps$prevM12;

    @Unique
    private static float ijwfps$prevM20;

    @Unique
    private static float ijwfps$prevM21;

    @Unique
    private static float ijwfps$prevM22;

    @Unique
    private static boolean ijwfps$prevTrusted;

    @WrapMethod(method = "prepareNormalsIfChanged")
    private static void ijwfps$prepareNormalsThreeAxis(PoseStack.Pose matrices, Operation<Void> original) {
        Matrix3f n = matrices.normal();
        boolean trusted = matrices.trustedNormals;
        if (EntityFastPathConfig.isEnabled()) {
            int[] cached = CardinalNormalCache.syncEntityNormals(n, trusted);
            System.arraycopy(cached, 0, CUBE_FACE_NORMAL, 0, 6);
            return;
        }
        if (trusted == ijwfps$prevTrusted
                && n.m00 == ijwfps$prevM00
                && n.m01 == ijwfps$prevM01
                && n.m02 == ijwfps$prevM02
                && n.m10 == ijwfps$prevM10
                && n.m11 == ijwfps$prevM11
                && n.m12 == ijwfps$prevM12
                && n.m20 == ijwfps$prevM20
                && n.m21 == ijwfps$prevM21
                && n.m22 == ijwfps$prevM22) {
            return;
        }
        SodiumMultiQuadBatchEmitter.computeSixCardinalNormals(n, trusted, CUBE_FACE_NORMAL);
        ijwfps$prevM00 = n.m00;
        ijwfps$prevM01 = n.m01;
        ijwfps$prevM02 = n.m02;
        ijwfps$prevM10 = n.m10;
        ijwfps$prevM11 = n.m11;
        ijwfps$prevM12 = n.m12;
        ijwfps$prevM20 = n.m20;
        ijwfps$prevM21 = n.m21;
        ijwfps$prevM22 = n.m22;
        ijwfps$prevTrusted = trusted;
    }
}
