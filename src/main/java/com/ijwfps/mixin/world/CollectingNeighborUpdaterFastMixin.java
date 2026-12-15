package com.ijwfps.mixin.world;

import com.ijwfps.core.world.IjwfpsBlockUpdateUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.CollectingNeighborUpdater;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Eliminates unnecessary {@code pos.immutable()}, {@code neighborPos.immutable()}, and
 * {@code ShapeUpdate} record allocations when the target block uses the default no-op
 * {@link net.minecraft.world.level.block.state.BlockBehaviour#updateShape}, or when chained
 * neighbor updates have already reached {@code maxChainedNeighborUpdates}.
 */
@Mixin(CollectingNeighborUpdater.class)
public abstract class CollectingNeighborUpdaterFastMixin {
    @Shadow
    @Final
    private static Logger LOGGER;

    @Shadow
    @Final
    private Level level;

    @Shadow
    @Final
    private int maxChainedNeighborUpdates;

    @Shadow
    private int count;

    @Shadow
    private java.util.function.@Nullable Consumer<BlockPos> debugListener;

    @Shadow
    protected abstract void addAndRun(BlockPos pos, CollectingNeighborUpdater.NeighborUpdates update);

    @Shadow
    protected abstract void runUpdates();

    /**
     * @author IJWFPS
     * @reason Skip ShapeUpdate and BlockPos.immutable() allocations on no-op blocks and overflow.
     */
    @Overwrite
    public void shapeUpdate(
            Direction direction,
            BlockState neighborState,
            BlockPos pos,
            BlockPos neighborPos,
            @Block.UpdateFlags int updateFlags,
            int updateLimit) {
        if (this.debugListener == null) {
            if (this.maxChainedNeighborUpdates >= 0 && this.count >= this.maxChainedNeighborUpdates) {
                if (this.count == this.maxChainedNeighborUpdates) {
                    LOGGER.error(
                            "Too many chained neighbor updates. Skipping the rest. First skipped position: {}",
                            pos.toShortString());
                }
                this.count++;
                if (this.count == 1) {
                    this.runUpdates();
                }
                return;
            }
            BlockState currentState = this.level.getBlockState(pos);
            if (((updateFlags & 128) != 0 && currentState.is(Blocks.REDSTONE_WIRE))
                    || IjwfpsBlockUpdateUtil.hasDefaultShapeUpdate(currentState.getBlock())) {
                return;
            }
        }
        this.addAndRun(
                pos,
                new CollectingNeighborUpdater.ShapeUpdate(
                        direction,
                        neighborState,
                        pos.immutable(),
                        neighborPos.immutable(),
                        updateFlags,
                        updateLimit));
    }
}
