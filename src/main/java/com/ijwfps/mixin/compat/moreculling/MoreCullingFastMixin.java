package com.ijwfps.mixin.compat.moreculling;

import ca.fxco.moreculling.api.blockstate.MoreStateCulling;
import ca.fxco.moreculling.api.blockstate.StateCullingShapeCache;
import ca.fxco.moreculling.utils.CullingUtils;
import com.ijwfps.core.chunk.IjwfpsShapePairCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * Eliminates {@code Block.ShapePairKey} record allocations and {@code Object2ByteLinkedOpenHashMap}
 * hash probing in MoreCulling's {@link CullingUtils#shouldDrawFace}, and adds a fast shape
 * identity short-circuit ({@code thisShape == sideShape -> false}).
 */
@Mixin(value = CullingUtils.class, remap = false)
public abstract class MoreCullingFastMixin {
    /**
     * @author IJWFPS
     * @reason Zero-allocation 2-way identity cache + identical-shape short circuit in face culling.
     */
    @Overwrite
    private static boolean shouldDrawFace(
            BlockGetter world,
            BlockState thisState,
            BlockState sideState,
            BlockPos thisPos,
            BlockPos sidePos,
            Direction side) {
        if (((MoreStateCulling) sideState).moreculling$cantCullAgainst(side)) {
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
