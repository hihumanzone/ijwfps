package com.ijwfps.mixin.d5_meshing.sodium_level_slice;

import com.ijwfps.bridge.chunk.IjwfpsPalettedContainerAccess;
import com.ijwfps.bridge.chunk.IjwfpsUniformContainer;
import java.util.Arrays;
import net.caffeinemc.mods.sodium.client.world.LevelSlice;
import net.caffeinemc.mods.sodium.client.world.cloned.ChunkRenderContext;
import net.caffeinemc.mods.sodium.client.world.cloned.ClonedChunkSection;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Eliminates redundant 4,096-element {@code Arrays.fill(EMPTY_BLOCK_STATE)} and single-value
 * unpacks in Sodium's {@link LevelSlice} when neighboring sections are empty or uniform, and
 * uses sequential X-row sub-box unpacking for non-uniform neighbor borders without varargs
 * {@code Operation} allocation.
 */
@Mixin(value = LevelSlice.class, remap = false)
public abstract class SodiumLevelSliceMixin {
    @Shadow
    @Final
    private static BlockState EMPTY_BLOCK_STATE;

    @Shadow
    @Final
    private BlockState[][] blockArrays;

    @Shadow
    private BoundingBox volume;

    @Shadow
    private int originBlockX;

    @Shadow
    private int originBlockY;

    @Shadow
    private int originBlockZ;

    @Shadow
    private void unpackBlockData(BlockState[] blockArray, ChunkRenderContext context, ClonedChunkSection section) {}

    @Shadow
    public static int getLocalSectionIndex(int sectionX, int sectionY, int sectionZ) {
        throw new AssertionError();
    }

    @Shadow
    public static int getLocalBlockIndex(int blockX, int blockY, int blockZ) {
        throw new AssertionError();
    }

    @Unique
    private final BlockState[] ijwfps$uniformStates = new BlockState[27];

    @Redirect(
            method = "copySectionData",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/caffeinemc/mods/sodium/client/world/LevelSlice;unpackBlockData([Lnet/minecraft/world/level/block/state/BlockState;Lnet/caffeinemc/mods/sodium/client/world/cloned/ChunkRenderContext;Lnet/caffeinemc/mods/sodium/client/world/cloned/ClonedChunkSection;)V"))
    @SuppressWarnings("unchecked")
    private void ijwfps$skipUniformOrFastSubBox(
            LevelSlice instance, BlockState[] blockArray, ChunkRenderContext context, ClonedChunkSection section) {
        SectionPos origin = context.getOrigin();
        SectionPos secPos = section.getPosition();
        int secIdx = getLocalSectionIndex(
                secPos.getX() - origin.getX() + 1,
                secPos.getY() - origin.getY() + 1,
                secPos.getZ() - origin.getZ() + 1);
        if (secIdx < 0 || secIdx >= 27 || this.blockArrays[secIdx] != blockArray) {
            this.unpackBlockData(blockArray, context, section);
            return;
        }

        PalettedContainerRO<BlockState> blockData = section.getBlockData();
        if (blockData == null) {
            this.ijwfps$uniformStates[secIdx] = EMPTY_BLOCK_STATE;
            return;
        }

        BlockState uniform = IjwfpsUniformContainer.tryGetUniformValue(blockData, null);
        if (uniform != null) {
            this.ijwfps$uniformStates[secIdx] = uniform;
            return;
        }

        this.ijwfps$uniformStates[secIdx] = null;
        if (!secPos.equals(origin) && blockData instanceof IjwfpsPalettedContainerAccess<?> access) {
            BoundingBox bounds = context.getVolume();
            int minBlockX = Math.max(bounds.minX(), secPos.minBlockX());
            int maxBlockX = Math.min(bounds.maxX(), secPos.maxBlockX());
            int minBlockY = Math.max(bounds.minY(), secPos.minBlockY());
            int maxBlockY = Math.min(bounds.maxY(), secPos.maxBlockY());
            int minBlockZ = Math.max(bounds.minZ(), secPos.minBlockZ());
            int maxBlockZ = Math.min(bounds.maxZ(), secPos.maxBlockZ());
            ((IjwfpsPalettedContainerAccess<BlockState>) access)
                    .ijwfps$unpackSubBox(
                            blockArray,
                            minBlockX & 15,
                            minBlockY & 15,
                            minBlockZ & 15,
                            maxBlockX & 15,
                            maxBlockY & 15,
                            maxBlockZ & 15);
            return;
        }

        this.unpackBlockData(blockArray, context, section);
    }

    @Inject(method = "reset", at = @At("RETURN"))
    private void ijwfps$clearUniformStates(CallbackInfo ci) {
        Arrays.fill(this.ijwfps$uniformStates, null);
    }

    /**
     * @author IJWFPS
     * @reason Fast constant-state return when a section in the 3x3x3 neighborhood is uniform.
     */
    @Overwrite
    public BlockState getBlockState(int blockX, int blockY, int blockZ) {
        if (!this.volume.isInside(blockX, blockY, blockZ)) {
            return EMPTY_BLOCK_STATE;
        }
        int relBlockX = blockX - this.originBlockX;
        int relBlockY = blockY - this.originBlockY;
        int relBlockZ = blockZ - this.originBlockZ;
        int sectionIdx = getLocalSectionIndex(relBlockX >> 4, relBlockY >> 4, relBlockZ >> 4);
        BlockState uniform = this.ijwfps$uniformStates[sectionIdx];
        if (uniform != null) {
            return uniform;
        }
        return this.blockArrays[sectionIdx][getLocalBlockIndex(relBlockX & 15, relBlockY & 15, relBlockZ & 15)];
    }
}
