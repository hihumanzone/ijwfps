package com.ijwfps.mixin.world;

import com.ijwfps.IjwfpsConfig;
import com.ijwfps.core.chunk.SimpleBitStoragePowerOfTwo;
import net.minecraft.util.SimpleBitStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces 64-bit unsigned magic-division in {@link SimpleBitStorage#cellIndex(int)} with a single
 * bit shift whenever {@code bits} is a power of 2 ({@code 1, 2, 4, 8, 16, 32}).
 *
 * <p>Overwrites only {@code cellIndex(int)} so Lithium's {@code chunk.no_validation.SimpleBitStorageMixin}
 * {@code @Redirect} on {@code Validate.inclusiveBetween} inside {@code get}/{@code set}/{@code getAndSet}
 * continues to apply cleanly.
 */
@Mixin(SimpleBitStorage.class)
public abstract class SimpleBitStorageFastMixin {
    @Shadow
    @Final
    private int bits;

    @Shadow
    @Final
    private int divideMul;

    @Shadow
    @Final
    private int divideAdd;

    @Shadow
    @Final
    private int divideShift;

    @Unique
    private int ijwfps$cellShift = -1;

    @Inject(method = "<init>(II[J)V", at = @At("RETURN"))
    private void ijwfps$cacheCellShift(CallbackInfo ci) {
        this.ijwfps$cellShift = SimpleBitStoragePowerOfTwo.cellShift(this.bits);
    }

    /**
     * @author IJWFPS
     * @reason Specialize power-of-2 bit-width cell index lookup with a single unsigned shift instead of 64-bit magic division.
     */
    @Overwrite
    private int cellIndex(int index) {
        int shift = this.ijwfps$cellShift;
        if (shift >= 0) {
            return index >>> shift;
        }
        long mul = Integer.toUnsignedLong(this.divideMul);
        long add = Integer.toUnsignedLong(this.divideAdd);
        return (int) (index * mul + add >> 32 >> this.divideShift);
    }
}
