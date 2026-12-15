package com.ijwfps.mixin.worldgen;

import org.apache.commons.lang3.mutable.MutableDouble;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Reuses a per-chunk {@link MutableDouble} inside {@code Aquifer$NoiseBasedAquifer#computeSubstance}
 * instead of allocating a fresh {@link MutableDouble} on every non-trivial aquifer block.
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.Aquifer$NoiseBasedAquifer")
public abstract class AquiferBarrierReuseMixin {
    @Unique
    private final MutableDouble ijwfps$barrierScratch = new MutableDouble(Double.NaN);

    @Redirect(
            method = "computeSubstance",
            at = @At(value = "NEW", target = "(D)Lorg/apache/commons/lang3/mutable/MutableDouble;"))
    private MutableDouble ijwfps$reuseBarrierMutableDouble(double value) {
        this.ijwfps$barrierScratch.setValue(value);
        return this.ijwfps$barrierScratch;
    }
}
