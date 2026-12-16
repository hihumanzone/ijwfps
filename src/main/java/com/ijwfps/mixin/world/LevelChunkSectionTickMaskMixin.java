package com.ijwfps.mixin.world;

import com.ijwfps.core.world.IjwfpsChunkSectionTickAccess;
import com.ijwfps.core.world.IjwfpsLevelChunkTickMaskAccess;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tracks changes to {@code LevelChunkSection.isRandomlyTicking()} and notifies the owning
 * {@link IjwfpsLevelChunkTickMaskAccess} only when a section flips between active and inactive.
 */
@Mixin(value = LevelChunkSection.class, priority = 1100)
public abstract class LevelChunkSectionTickMaskMixin implements IjwfpsChunkSectionTickAccess {
    @Shadow
    private short tickingBlockCount;

    @Shadow
    private short tickingFluidCount;

    @Unique
    private IjwfpsLevelChunkTickMaskAccess ijwfps$parentChunk;

    @Unique
    private int ijwfps$sectionIndex = -1;

    @Unique
    private boolean ijwfps$lastRandomlyTicking;

    @Override
    public void ijwfps$bindChunkSection(IjwfpsLevelChunkTickMaskAccess chunk, int sectionIndex) {
        this.ijwfps$parentChunk = chunk;
        this.ijwfps$sectionIndex = sectionIndex;
        this.ijwfps$lastRandomlyTicking = this.tickingBlockCount > 0 || this.tickingFluidCount > 0;
    }

    @ModifyReturnValue(
            method = "setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;",
            at = @At("RETURN"))
    private BlockState ijwfps$syncTickMaskOnSetBlock(BlockState previous) {
        IjwfpsLevelChunkTickMaskAccess chunk = this.ijwfps$parentChunk;
        if (chunk != null) {
            boolean now = this.tickingBlockCount > 0 || this.tickingFluidCount > 0;
            if (now != this.ijwfps$lastRandomlyTicking) {
                this.ijwfps$lastRandomlyTicking = now;
                chunk.ijwfps$setSectionTicking(this.ijwfps$sectionIndex, now);
            }
        }
        return previous;
    }

    @Inject(method = "recalcBlockCounts", at = @At("RETURN"))
    private void ijwfps$syncTickMaskOnRecalc(CallbackInfo ci) {
        IjwfpsLevelChunkTickMaskAccess chunk = this.ijwfps$parentChunk;
        if (chunk != null) {
            boolean now = this.tickingBlockCount > 0 || this.tickingFluidCount > 0;
            if (now != this.ijwfps$lastRandomlyTicking) {
                this.ijwfps$lastRandomlyTicking = now;
                chunk.ijwfps$setSectionTicking(this.ijwfps$sectionIndex, now);
            }
        }
    }
}
