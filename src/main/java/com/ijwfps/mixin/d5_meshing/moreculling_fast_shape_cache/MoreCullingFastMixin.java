package com.ijwfps.mixin.d5_meshing.moreculling_fast_shape_cache;

import ca.fxco.moreculling.MoreCulling;
import ca.fxco.moreculling.api.blockstate.MoreStateCulling;
import ca.fxco.moreculling.api.blockstate.StateCullingShapeCache;
import ca.fxco.moreculling.utils.CullingUtils;
import com.ijwfps.bridge.chunk.IjwfpsBlockDispatchAccess;
import com.ijwfps.bridge.chunk.IjwfpsShapePairCache;
import com.ijwfps.core.chunk.BlockDispatchCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * Eliminates {@code Block.ShapePairKey} record allocations and {@code Object2ByteLinkedOpenHashMap}
 * hash probing in MoreCulling's {@link CullingUtils#shouldDrawFace}, and adds a fast shape
 * identity short-circuit ({@code thisShape == sideShape -> false}) plus epoch-cached
 * {@code #moreculling:dont_cull} lookup when {@code meshing.blockstate_dispatch_cache} is active.
 */
@Mixin(value = CullingUtils.class, remap = false)
public abstract class MoreCullingFastMixin {
    /**
     * @author IJWFPS
     * @reason Zero-allocation 2-way identity cache + identical-shape short circuit + cached dont_cull tag check.
     */
    @Overwrite
    private static boolean shouldDrawFace(
            BlockGetter world,
            BlockState thisState,
            BlockState sideState,
            BlockPos thisPos,
            BlockPos sidePos,
            Direction side) {
        Block sideBlock = sideState.getBlock();
        boolean cantCull;
        if (sideBlock instanceof IjwfpsBlockDispatchAccess access) {
            cantCull = (access.ijwfps$dispatchFlags() & BlockDispatchCache.FLAG_CUSTOM_MC_CANT_CULL_AGAINST) != 0
                    ? ((MoreStateCulling) sideState).moreculling$cantCullAgainst(side)
                    : access.ijwfps$isDontCullFast(sideState, MoreCulling.DONT_CULL);
        } else {
            cantCull = ((MoreStateCulling) sideState).moreculling$cantCullAgainst(side);
        }
        if (cantCull) {
            return true;
        }
        Direction opposite = side.getOpposite();
        VoxelShape sideShape = ((StateCullingShapeCache) sideState).moreculling$getFaceCullingShape(opposite);
        if (sideShape == Shapes.block()) {
            return false;
        }
        VoxelShape thisShape = ((StateCullingShapeCache) thisState).moreculling$getFaceCullingShape(side);
        if (thisShape == Shapes.empty() || sideShape == Shapes.empty()) {
            return true;
        }
        return IjwfpsShapePairCache.shouldDrawFace(thisShape, sideShape);
    }
}
