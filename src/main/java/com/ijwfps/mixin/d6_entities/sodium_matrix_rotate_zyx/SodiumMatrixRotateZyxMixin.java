package com.ijwfps.mixin.d6_entities.sodium_matrix_rotate_zyx;

import com.ijwfps.core.render.FastMatrixRotate;
import com.mojang.blaze3d.vertex.PoseStack;
import net.caffeinemc.mods.sodium.api.math.MatrixHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * Replaces Sodium's double-trig {@link MatrixHelper#rotateZYX} directly with {@link FastMatrixRotate}
 * via {@code @Overwrite} (eliminating MixinExtras {@code @WrapMethod} bridge frame overhead on
 * every {@code ModelPart.translateAndRotate} call; no companion mod hooks {@code MatrixHelper.rotateZYX}).
 */
@Mixin(value = MatrixHelper.class, remap = false)
public abstract class SodiumMatrixRotateZyxMixin {
    /**
     * @author IJWFPS
     * @reason Single-pass zero/1/2-axis-specialized ZYX rotation with zero wrapper overhead.
     */
    @Overwrite
    public static void rotateZYX(PoseStack.Pose matrices, float angleZ, float angleY, float angleX) {
        FastMatrixRotate.rotateZYX(matrices, angleZ, angleY, angleX);
    }
}
