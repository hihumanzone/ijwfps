package com.ijwfps.mixin.d11_worldgen.terrain_material_rules;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.ChunkTerrainBuilder;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Hoists {@link LevelChunkSection} lookup once per 16-block Y section inside
 * {@link ChunkTerrainBuilder#fillColumn} and defers {@link BlockPos.MutableBlockPos#setY(int)}
 * writes to the rare fluid post-processing branches while preserving {@code section.setBlockState}
 * so Lithium's section counters stay 100% accurate (RFC-036).
 */
@Mixin(ChunkTerrainBuilder.class)
public abstract class ChunkTerrainBuilderFastColumnMixin {
    @Shadow
    @Final
    private MaterialRuleContext ruleContext;

    @Shadow
    @Final
    private RuleEvaluator ruleEvaluator;

    @Shadow
    @Final
    private BlockPos.MutableBlockPos mutablePos;

    /**
     * @author IJWFPS
     * @reason Hoist LevelChunkSection lookup per 16-block section and defer mutablePos.setY to fluid branches.
     */
    @Overwrite
    public void fillColumn(
            ChunkAccess chunk,
            NoiseColumn column,
            int blockX,
            int blockZ,
            CarvingMask.@Nullable Column carvingColumn,
            Aquifer aquifer) {
        BlockPos.MutableBlockPos mutablePos = this.mutablePos.setX(blockX).setZ(blockZ);
        int localX = SectionPos.sectionRelative(blockX);
        int localZ = SectionPos.sectionRelative(blockZ);
        LevelHeightAccessor heightAccessor = chunk.getHeightAccessorForGeneration();
        int minGenerationY = heightAccessor.getMinY();
        int maxGenerationY = heightAccessor.getMaxY();
        MaterialRuleContext ctx = this.ruleContext;
        RuleEvaluator eval = this.ruleEvaluator;
        ctx.updateXZ(blockX, blockZ, column.surfaceGradientX(), column.surfaceGradientZ());

        int solidAboveDepth = 0;
        int fluidHeight = Integer.MIN_VALUE;
        int nextCeilingY = Integer.MAX_VALUE;
        boolean carvedTopBlock = false;

        int cachedSectionY = Integer.MIN_VALUE;
        LevelChunkSection cachedSection = null;

        for (int y = column.topIndexY(); y >= 0; y--) {
            int blockY = column.blockY(y);
            boolean inReplaceableRange = blockY >= minGenerationY && blockY <= maxGenerationY;
            boolean carved = carvingColumn != null && carvingColumn.isCarved(blockY);
            BlockState noiseBlock = column.getBlockForIndex(y);
            if (noiseBlock == NoiseColumn.AIR) {
                solidAboveDepth = 0;
                fluidHeight = Integer.MIN_VALUE;
                carvedTopBlock &= carved;
            } else if (noiseBlock != NoiseColumn.SOLID) {
                if (fluidHeight == Integer.MIN_VALUE) {
                    fluidHeight = blockY + 1;
                }
                if (inReplaceableRange) {
                    int secY = blockY >> 4;
                    if (secY != cachedSectionY) {
                        cachedSectionY = secY;
                        cachedSection = chunk.getSection(chunk.getSectionIndex(blockY));
                    }
                    cachedSection.setBlockState(localX, blockY & 15, localZ, noiseBlock, false);
                    if (column.scheduleFluidUpdateForIndex(y)) {
                        chunk.markPosForPostProcessing(mutablePos.setY(blockY));
                    }
                }
                carvedTopBlock &= carved;
            } else {
                if (y <= nextCeilingY) {
                    nextCeilingY = column.getCeilingBelowIndex(y);
                }
                solidAboveDepth++;
                if (inReplaceableRange) {
                    int solidBelowDepth = y - nextCeilingY + 1;
                    ctx.updateY(solidAboveDepth, solidBelowDepth, fluidHeight, blockY);
                    BlockState block = eval.tryApply(blockX, blockY, blockZ);
                    if (carved && (block == null || !block.is(BlockTags.UNCARVABLE))) {
                        BlockState aquiferBlock = aquifer.computeSubstance(blockX, blockY, blockZ, 0.0);
                        if (aquiferBlock == NoiseColumn.AIR) {
                            carvedTopBlock |= solidAboveDepth == 1;
                            continue;
                        }
                        if (aquiferBlock != NoiseColumn.SOLID) {
                            carvedTopBlock |= solidAboveDepth == 1;
                            int secY = blockY >> 4;
                            if (secY != cachedSectionY) {
                                cachedSectionY = secY;
                                cachedSection = chunk.getSection(chunk.getSectionIndex(blockY));
                            }
                            cachedSection.setBlockState(localX, blockY & 15, localZ, aquiferBlock, false);
                            if (aquifer.shouldScheduleFluidUpdate()) {
                                chunk.markPosForPostProcessing(mutablePos.setY(blockY));
                            }
                            continue;
                        }
                    }

                    if (carvedTopBlock) {
                        if (block != null && block.is(Blocks.DIRT)) {
                            ctx.updateY(1, solidBelowDepth, fluidHeight, blockY);
                            block = eval.tryApply(blockX, blockY, blockZ);
                        }
                        carvedTopBlock = false;
                    }

                    if (block != null) {
                        int secY = blockY >> 4;
                        if (secY != cachedSectionY) {
                            cachedSectionY = secY;
                            cachedSection = chunk.getSection(chunk.getSectionIndex(blockY));
                        }
                        cachedSection.setBlockState(localX, blockY & 15, localZ, block, false);
                        if (!block.getFluidState().isEmpty()) {
                            chunk.markPosForPostProcessing(mutablePos.setY(blockY));
                        }
                    }
                }
            }
        }
    }
}
