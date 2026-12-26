package com.ijwfps.mixin.d11_worldgen.vertical_gradient;

import com.ijwfps.core.math.XoroshiroFastMath;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Eliminates per-block {@code XoroshiroRandomSource}, {@code Boolean} boxing, and
 * {@code CallbackInfoReturnable} allocations inside {@code VerticalGradientCondition$1}.
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.material.condition.VerticalGradientCondition$1")
public abstract class VerticalGradientConditionMixin extends MaterialRuleContext.LazyYCondition {
    @Shadow
    @Final
    int val$trueAtAndBelow;

    @Shadow
    @Final
    int val$falseAtAndAbove;

    @Shadow
    @Final
    PositionalRandomFactory val$randomFactory;

    protected VerticalGradientConditionMixin(MaterialRuleContext context) {
        super(context);
    }

    /**
     * @author IJWFPS
     * @reason Zero-alloc primitive Xoroshiro coordinate hashing without Boolean boxing.
     */
    @Overwrite
    protected boolean compute() {
        int y = this.context.blockY();
        if (y <= this.val$trueAtAndBelow) {
            return true;
        }
        if (y >= this.val$falseAtAndAbove) {
            return false;
        }
        double threshold =
                Mth.map((double) y, (double) this.val$trueAtAndBelow, (double) this.val$falseAtAndAbove, 1.0D, 0.0D);
        if (this.val$randomFactory instanceof XoroshiroRandomSource.XoroshiroPositionalRandomFactory xoro) {
            XoroshiroFactoryAccessor acc = (XoroshiroFactoryAccessor) xoro;
            float rnd = XoroshiroFastMath.nextFloatAt(
                    acc.ijwfps$seedLo(), acc.ijwfps$seedHi(), this.context.blockX(), y, this.context.blockZ());
            return (double) rnd < threshold;
        }
        return (double) this.val$randomFactory
                        .at(this.context.blockX(), y, this.context.blockZ())
                        .nextFloat()
                < threshold;
    }
}
