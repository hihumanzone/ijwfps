package com.ijwfps.mixin.d5_meshing.moreculling_fast_shape_cache;

import ca.fxco.moreculling.MoreCulling;
import ca.fxco.moreculling.api.blockstate.MoreStateCulling;
import ca.fxco.moreculling.utils.CullingUtils;
import java.util.function.Supplier;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.ShapeComparisonCache;
import net.caffeinemc.mods.sodium.client.render.model.AbstractBlockRenderContext;
import net.caffeinemc.mods.sodium.client.services.PlatformBlockAccess;
import net.caffeinemc.mods.sodium.client.util.DirectionUtil;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Unifies Sodium's {@link AbstractBlockRenderContext#shouldDrawSide} and MoreCulling's
 * {@code BlockOcclusionCache_sodiumMixin} inside {@link #isFaceCulled} while leaving
 * {@code shouldDrawSide} intact for Mixin injector compatibility, eliminating ~4.69 GB / 15s
 * {@code CallbackInfoReturnable} allocations and redundant {@code getBlockState} lookups.
 */
@Mixin(value = AbstractBlockRenderContext.class, priority = 1100, remap = false)
public abstract class MoreCullingBlockContextMixin {
    @Shadow
    protected BlockAndTintGetter level;

    @Shadow
    protected BlockState state;

    @Shadow
    protected BlockPos pos;

    @Shadow
    @Final
    private Supplier<ShapeComparisonCache> occlusionCache;

    @Shadow
    @Final
    private MutableBlockPos cachedPositionObject;

    @Shadow
    protected boolean enableCulling;

    @Shadow
    private int cullCompletionFlags;

    @Shadow
    private int cullResultFlags;

    /**
     * @author IJWFPS
     * @reason Dispatch directly to non-cancellable fast path avoiding MoreCulling CallbackInfoReturnable.
     */
    @Overwrite
    public boolean isFaceCulled(@Nullable Direction face) {
        if (face != null && this.enableCulling) {
            int mask = 1 << face.get3DDataValue();
            if ((this.cullCompletionFlags & mask) == 0) {
                this.cullCompletionFlags |= mask;
                if (this.ijwfps$shouldDrawSideFast(face)) {
                    this.cullResultFlags |= mask;
                    return false;
                } else {
                    return true;
                }
            } else {
                return (this.cullResultFlags & mask) == 0;
            }
        } else {
            return false;
        }
    }

    @Unique
    private boolean ijwfps$shouldDrawSideFast(Direction facing) {
        MutableBlockPos neighborPos = this.cachedPositionObject;
        neighborPos.setWithOffset(this.pos, facing);
        BlockState neighborBlockState = this.level.getBlockState(neighborPos);
        if (MoreCulling.CONFIG.useBlockStateCulling && ((MoreStateCulling) this.state).moreculling$canCull()) {
            return CullingUtils.shouldDrawSideCulling(
                    this.state, neighborBlockState, this.level, this.pos, facing, neighborPos);
        }
        VoxelShape neighborShape = neighborBlockState.getFaceOcclusionShape(DirectionUtil.getOpposite(facing));
        if (ShapeComparisonCache.isFullShape(neighborShape)) {
            return false;
        } else if (this.state.skipRendering(neighborBlockState, facing)) {
            return false;
        } else if (PlatformBlockAccess.getInstance()
                .shouldSkipRender(this.level, this.state, neighborBlockState, this.pos, neighborPos, facing)) {
            return false;
        } else if (!ShapeComparisonCache.isEmptyShape(neighborShape) && neighborBlockState.canOcclude()) {
            VoxelShape selfShape = this.state.getFaceOcclusionShape(facing);
            return ShapeComparisonCache.isEmptyShape(selfShape)
                    || this.occlusionCache.get().lookup(selfShape, neighborShape);
        } else {
            return true;
        }
    }
}
