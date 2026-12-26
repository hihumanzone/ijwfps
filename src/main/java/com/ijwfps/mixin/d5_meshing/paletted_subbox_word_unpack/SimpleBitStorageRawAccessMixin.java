package com.ijwfps.mixin.d5_meshing.paletted_subbox_word_unpack;

import com.ijwfps.bridge.chunk.IjwfpsBitStorageRawAccess;
import net.minecraft.util.SimpleBitStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Read-only bridge exposing {@link SimpleBitStorage}'s packed long array and shift stride (RFC-018). */
@Mixin(SimpleBitStorage.class)
public abstract class SimpleBitStorageRawAccessMixin implements IjwfpsBitStorageRawAccess {
    @Shadow
    @Final
    private long[] data;

    @Shadow
    @Final
    private int bits;

    @Shadow
    @Final
    private long mask;

    @Shadow
    @Final
    private int valuesPerLong;

    @Shadow
    private int cellIndex(int index) {
        return 0;
    }

    @Override
    public long[] ijwfps$rawData() {
        return this.data;
    }

    @Override
    public int ijwfps$bits() {
        return this.bits;
    }

    @Override
    public long ijwfps$mask() {
        return this.mask;
    }

    @Override
    public int ijwfps$valuesPerLong() {
        return this.valuesPerLong;
    }

    @Override
    public int ijwfps$cellIndex(int index) {
        return this.cellIndex(index);
    }
}
