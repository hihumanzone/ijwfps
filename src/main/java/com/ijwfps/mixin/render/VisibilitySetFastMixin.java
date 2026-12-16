package com.ijwfps.mixin.render;

import com.ijwfps.core.render.VisibilitySetBits;
import java.util.BitSet;
import java.util.Set;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Replaces {@link VisibilitySet}'s heap {@link BitSet} (and backing {@code long[1]} array) with a
 * single inline 64-bit {@code long} bitmask holding all 36 direction-pair bits.
 */
@Mixin(VisibilitySet.class)
public abstract class VisibilitySetFastMixin {
    @Unique
    private static final BitSet IJWFPS_DUMMY_BITSET = new BitSet(0);

    @Unique
    private long ijwfps$bits;

    @Redirect(
            method = "<init>",
            at = @At(value = "NEW", target = "(I)Ljava/util/BitSet;", remap = false))
    private BitSet ijwfps$skipBitSetAllocation(int nbits) {
        return IJWFPS_DUMMY_BITSET;
    }

    /**
     * @author IJWFPS
     * @reason Compute 36-bit pairwise visibility directly via precomputed subset table.
     */
    @Overwrite
    public void add(Set<Direction> directions) {
        this.ijwfps$bits = VisibilitySetBits.addAll(this.ijwfps$bits, directions);
    }

    /**
     * @author IJWFPS
     * @reason Mutate symmetric direction-pair bits directly without BitSet.expandTo().
     */
    @Overwrite
    public void set(Direction direction1, Direction direction2, boolean value) {
        this.ijwfps$bits = VisibilitySetBits.set(this.ijwfps$bits, direction1, direction2, value);
    }

    /**
     * @author IJWFPS
     * @reason Single-instruction fill of all 36 visibility bits.
     */
    @Overwrite
    public void setAll(boolean visible) {
        this.ijwfps$bits = VisibilitySetBits.setAll(visible);
    }

    /**
     * @author IJWFPS
     * @reason Direct bit shift test without BitSet bounds or word checks.
     */
    @Overwrite
    public boolean visibilityBetween(Direction direction1, Direction direction2) {
        return VisibilitySetBits.visibilityBetween(this.ijwfps$bits, direction1, direction2);
    }
}
