package com.ijwfps.mixin.d6_entities.shared_flags_mirror;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Eliminates the two duplicate {@link Mth#cos(double)} evaluations in
 * {@link HumanoidModel#setupAnim} (ordinals 2 and 3 repeat the exact walk-cycle arguments computed
 * by ordinals 1 and 0 respectively), preserving bit-exact limb rotations.
 */
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelAnimFastMixin {
    @Unique
    private float ijwfps$walkCosPi;

    @Unique
    private float ijwfps$walkCos;

    @Redirect(
            method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;cos(D)F", ordinal = 0))
    private float ijwfps$cacheWalkCosPi(double angle) {
        float c = Mth.cos(angle);
        this.ijwfps$walkCosPi = c;
        return c;
    }

    @Redirect(
            method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;cos(D)F", ordinal = 1))
    private float ijwfps$cacheWalkCos(double angle) {
        float c = Mth.cos(angle);
        this.ijwfps$walkCos = c;
        return c;
    }

    @Redirect(
            method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;cos(D)F", ordinal = 2))
    private float ijwfps$reuseWalkCos(double angle) {
        return this.ijwfps$walkCos;
    }

    @Redirect(
            method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;cos(D)F", ordinal = 3))
    private float ijwfps$reuseWalkCosPi(double angle) {
        return this.ijwfps$walkCosPi;
    }
}
