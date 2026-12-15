package com.ijwfps.mixin.world;

import com.ijwfps.core.world.IjwfpsChunkEpochAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Maintains a per-chunk monotonic counter incremented on every {@link LevelChunk#setBlockState}
 * call so stationary items can detect nearby block changes in a single long comparison.
 */
@Mixin(LevelChunk.class)
public abstract class LevelChunkEpochMixin implements IjwfpsChunkEpochAccess {
    @Unique
    private long ijwfps$blockStateEpoch = 1L;

    @Inject(method = "setBlockState", at = @At("HEAD"))
    private void ijwfps$onSetBlockState(
            BlockPos pos, BlockState state, int flags, CallbackInfoReturnable<BlockState> cir) {
        this.ijwfps$blockStateEpoch++;
    }

    @Override
    public long ijwfps$blockStateEpoch() {
        return this.ijwfps$blockStateEpoch;
    }
}
