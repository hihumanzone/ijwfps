package com.ijwfps.mixin.d6_entities.sodium_matrix_rotate_zyx;

import com.ijwfps.core.render.FastMatrixRotate;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.caffeinemc.mods.sodium.api.math.MatrixHelper;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Replaces Sodium's double-trig {@link MatrixHelper#rotateZYX} (which calls both
 * {@code Matrix4f.rotateZYX} and {@code Matrix3f.rotateZYX} unconditionally) with single-pass
 * zero-axis-specialized rotation in {@link FastMatrixRotate}.
 */
@Mixin(value = MatrixHelper.class, remap = false)
public abstract class SodiumMatrixRotateZyxMixin {
    @WrapMethod(method = "rotateZYX")
    private static void ijwfps$rotateZYXFast(
            PoseStack.Pose matrices, float angleZ, float angleY, float angleX, Operation<Void> original) {
        FastMatrixRotate.rotateZYX(matrices, angleZ, angleY, angleX);
    }
}
