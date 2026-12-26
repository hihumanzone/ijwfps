package com.ijwfps.mixin.d10_world.simple_bit_storage;

import net.minecraft.util.SimpleBitStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Replaces {@code Validate.inclusiveBetween(long, long, long)} varargs/Long autoboxing in
 * {@link SimpleBitStorage#get}, {@link SimpleBitStorage#set}, and {@link SimpleBitStorage#getAndSet}
 * with primitive bounds checks when Lithium's {@code chunk.no_validation} mixin is absent.
 */
@Mixin(SimpleBitStorage.class)
public abstract class SimpleBitStorageNoValidationMixin {
    @Redirect(
            method = {"getAndSet(II)I", "set(II)V", "get(I)I"},
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lorg/apache/commons/lang3/Validate;inclusiveBetween(JJJ)V",
                            remap = false))
    private void ijwfps$validateInclusivePrimitive(long start, long end, long value) {
        if (value < start || value > end) {
            throw new IllegalArgumentException(
                    "The value " + value + " is not in the specified inclusive range of " + start + " to " + end);
        }
    }
}
