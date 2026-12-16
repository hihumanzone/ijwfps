package com.ijwfps.mixin.world;

import com.ijwfps.core.world.IjwfpsChunkSectionTickAccess;
import com.ijwfps.core.world.IjwfpsLevelChunkTickMaskAccess;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Maintains a 64-bit bitmask of randomly ticking chunk sections on {@link LevelChunk}, enabling
 * {@code ServerLevel.tickChunk()} to skip empty air/stone sections without scanning all 24 sections.
 */
@Mixin(LevelChunk.class)
public abstract class LevelChunkTickMaskMixin implements IjwfpsLevelChunkTickMaskAccess {
    @Unique
    private long ijwfps$tickingSectionsMask;

    @Unique
    private boolean ijwfps$maskValid;

    @Inject(
            method =
                    "<init>(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/chunk/UpgradeData;Lnet/minecraft/world/ticks/LevelChunkTicks;Lnet/minecraft/world/ticks/LevelChunkTicks;J[Lnet/minecraft/world/level/chunk/LevelChunkSection;Lnet/minecraft/world/level/chunk/LevelChunk$PostLoadProcessor;Lnet/minecraft/world/level/levelgen/blending/BlendingData;)V",
            at = @At("RETURN"))
    private void ijwfps$initTickingMask(CallbackInfo ci) {
        this.ijwfps$recomputeTickingMask();
    }

    @Inject(method = "replaceWithPacketData", at = @At("RETURN"))
    private void ijwfps$refreshMaskOnPacketData(CallbackInfo ci) {
        this.ijwfps$recomputeTickingMask();
    }

    @Override
    public long ijwfps$tickingSectionsMask() {
        return this.ijwfps$tickingSectionsMask;
    }

    @Override
    public boolean ijwfps$hasTickingSectionsMask() {
        return this.ijwfps$maskValid;
    }

    @Override
    public void ijwfps$setSectionTicking(int sectionIndex, boolean ticking) {
        if (!this.ijwfps$maskValid || sectionIndex < 0 || sectionIndex >= 64) {
            return;
        }
        long bit = 1L << sectionIndex;
        if (ticking) {
            this.ijwfps$tickingSectionsMask |= bit;
        } else {
            this.ijwfps$tickingSectionsMask &= ~bit;
        }
    }

    @Override
    public void ijwfps$recomputeTickingMask() {
        LevelChunkSection[] sections = ((ChunkAccess) (Object) this).getSections();
        if (sections.length > 64) {
            this.ijwfps$maskValid = false;
            this.ijwfps$tickingSectionsMask = 0L;
            return;
        }
        long mask = 0L;
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (section != null) {
                if ((Object) section instanceof IjwfpsChunkSectionTickAccess access) {
                    access.ijwfps$bindChunkSection(this, i);
                }
                if (section.isRandomlyTicking()) {
                    mask |= (1L << i);
                }
            }
        }
        this.ijwfps$tickingSectionsMask = mask;
        this.ijwfps$maskValid = true;
    }
}
