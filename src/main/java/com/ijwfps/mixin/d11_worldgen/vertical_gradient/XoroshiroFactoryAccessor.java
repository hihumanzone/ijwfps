package com.ijwfps.mixin.d11_worldgen.vertical_gradient;

import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes internal 128-bit seeds of {@code XoroshiroPositionalRandomFactory} for allocation-free sampling.
 */
@Mixin(XoroshiroRandomSource.XoroshiroPositionalRandomFactory.class)
public interface XoroshiroFactoryAccessor {
    @Accessor("seedLo")
    long ijwfps$seedLo();

    @Accessor("seedHi")
    long ijwfps$seedHi();
}
