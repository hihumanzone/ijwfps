package com.ijwfps.mixin.d11_worldgen.perlin_noise;

import net.minecraft.world.level.levelgen.synth.GradientNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes {@link GradientNoise} fields cleanly without relying on cross-class {@code @Shadow} inheritance.
 */
@Mixin(GradientNoise.class)
public interface GradientNoiseAccessor {
    @Accessor("perms")
    byte[] ijwfps$perms();

    @Accessor("offsetX")
    double ijwfps$offsetX();

    @Accessor("offsetY")
    double ijwfps$offsetY();

    @Accessor("offsetZ")
    double ijwfps$offsetZ();
}
