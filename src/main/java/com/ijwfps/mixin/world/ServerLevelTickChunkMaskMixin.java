package com.ijwfps.mixin.world;

import com.ijwfps.core.world.IjwfpsLevelChunkTickMaskAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.WritableLevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Replaces the full 24-section {@code ServerLevel.tickChunk()} loop with bitmask iteration via
 * {@link Long#numberOfTrailingZeros(long)}. Applied at priority 900 so Lithium's
 * {@code random_block_ticking.ServerLevelMixin} (priority 1000) attaches seamlessly to the inner
 * {@code for (int i = 0; i < tickSpeed; i++)} loop slice.
 */
@Mixin(value = ServerLevel.class, priority = 900)
public abstract class ServerLevelTickChunkMaskMixin extends Level {
    protected ServerLevelTickChunkMaskMixin(
            WritableLevelData levelData,
            ResourceKey<Level> dimension,
            RegistryAccess registryAccess,
            Holder<DimensionType> dimensionType,
            boolean isClientSide,
            int maxChainedNeighborUpdates) {
        super(levelData, dimension, registryAccess, dimensionType, isClientSide, maxChainedNeighborUpdates);
    }

    @Shadow
    public abstract void tickPrecipitation(BlockPos pos);

    /**
     * @author IJWFPS
     * @reason Iterate only randomly ticking sections in ascending section order via bitmask.
     */
    @Overwrite
    public void tickChunk(LevelChunk chunk, int tickSpeed) {
        ChunkPos chunkPos = chunk.getPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        ProfilerFiller profiler = Profiler.get();
        profiler.push("iceandsnow");

        for (int i = 0; i < tickSpeed; i++) {
            if (this.random.nextInt(48) == 0) {
                this.tickPrecipitation(this.getBlockRandomPos(minX, 0, minZ, 15));
            }
        }

        profiler.popPush("tickBlocks");
        if (tickSpeed > 0) {
            LevelChunkSection[] sections = chunk.getSections();
            if ((Object) chunk instanceof IjwfpsLevelChunkTickMaskAccess maskAccess
                    && maskAccess.ijwfps$hasTickingSectionsMask()) {
                long mask = maskAccess.ijwfps$tickingSectionsMask();
                while (mask != 0L) {
                    int sectionIndex = Long.numberOfTrailingZeros(mask);
                    mask &= mask - 1L;
                    LevelChunkSection section = sections[sectionIndex];
                    if (section.isRandomlyTicking()) {
                        int sectionY = chunk.getSectionYFromSectionIndex(sectionIndex);
                        int minYInSection = SectionPos.sectionToBlockCoord(sectionY);
                        for (int i = 0; i < tickSpeed; i++) {
                            BlockPos pos = this.getBlockRandomPos(minX, minYInSection, minZ, 15);
                            profiler.push("randomTick");
                            BlockState blockState =
                                    section.getBlockState(pos.getX() - minX, pos.getY() - minYInSection, pos.getZ() - minZ);
                            if (blockState.isRandomlyTicking()) {
                                blockState.randomTick((ServerLevel) (Object) this, pos, this.random);
                            }
                            FluidState fluidState = blockState.getFluidState();
                            if (fluidState.isRandomlyTicking()) {
                                fluidState.randomTick((ServerLevel) (Object) this, pos, this.random);
                            }
                            profiler.pop();
                        }
                    }
                }
            } else {
                for (int sectionIndex = 0; sectionIndex < sections.length; sectionIndex++) {
                    LevelChunkSection section = sections[sectionIndex];
                    if (section.isRandomlyTicking()) {
                        int sectionY = chunk.getSectionYFromSectionIndex(sectionIndex);
                        int minYInSection = SectionPos.sectionToBlockCoord(sectionY);
                        for (int i = 0; i < tickSpeed; i++) {
                            BlockPos pos = this.getBlockRandomPos(minX, minYInSection, minZ, 15);
                            profiler.push("randomTick");
                            BlockState blockState =
                                    section.getBlockState(pos.getX() - minX, pos.getY() - minYInSection, pos.getZ() - minZ);
                            if (blockState.isRandomlyTicking()) {
                                blockState.randomTick((ServerLevel) (Object) this, pos, this.random);
                            }
                            FluidState fluidState = blockState.getFluidState();
                            if (fluidState.isRandomlyTicking()) {
                                fluidState.randomTick((ServerLevel) (Object) this, pos, this.random);
                            }
                            profiler.pop();
                        }
                    }
                }
            }
        }
        profiler.pop();
    }
}
