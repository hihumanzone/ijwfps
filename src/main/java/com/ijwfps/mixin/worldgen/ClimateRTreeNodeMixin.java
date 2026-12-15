package com.ijwfps.mixin.worldgen;

import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Unrolls the fixed 7-dimensional parameter distance accumulation in {@code Climate$RTree$Node#distance}.
 */
@Mixin(targets = "net.minecraft.world.level.biome.Climate$RTree$Node")
public abstract class ClimateRTreeNodeMixin {
    @Shadow
    @Final
    protected Climate.Parameter[] parameterSpace;

    /**
     * @author IJWFPS
     * @reason Unrolls the fixed 7-element loop and avoids primitive {@code Long} boxing from cancellable injects.
     */
    @Overwrite
    protected long distance(long[] values) {
        Climate.Parameter[] p = this.parameterSpace;
        return Mth.square(p[0].distance(values[0]))
                + Mth.square(p[1].distance(values[1]))
                + Mth.square(p[2].distance(values[2]))
                + Mth.square(p[3].distance(values[3]))
                + Mth.square(p[4].distance(values[4]))
                + Mth.square(p[5].distance(values[5]))
                + Mth.square(p[6].distance(values[6]));
    }
}
