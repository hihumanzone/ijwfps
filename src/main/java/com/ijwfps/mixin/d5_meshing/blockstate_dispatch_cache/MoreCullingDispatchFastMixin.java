package com.ijwfps.mixin.d5_meshing.blockstate_dispatch_cache;

import ca.fxco.moreculling.api.blockstate.MoreStateCulling;
import ca.fxco.moreculling.utils.CullingUtils;
import com.ijwfps.bridge.chunk.IjwfpsBlockDispatchAccess;
import com.ijwfps.core.chunk.BlockDispatchCache;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Unifies per-{@link Block} dispatch flag reads inside {@link CullingUtils#shouldDrawSideCulling}
 * so {@code skipRendering}, {@code moreculling$usesCustomShouldDrawFace}, {@code getRenderShape},
 * {@code moreculling$shouldAttemptToCull}, and {@code moreculling$shouldAttemptToCullAgainst}
 * reuse a single {@code thisFlags} / {@code sideFlags} read instead of repeating {@code getBlock()}
 * and megamorphic {@code MoreBlockCulling} interface dispatch on every face (RFC-017).
 */
@Mixin(value = CullingUtils.class, remap = false)
public abstract class MoreCullingDispatchFastMixin {
    @Shadow
    private static boolean shouldDrawFace(
            BlockGetter world,
            BlockState thisState,
            BlockState sideState,
            BlockPos thisPos,
            BlockPos sidePos,
            Direction side) {
        return true;
    }

    /**
     * @author IJWFPS
     * @reason Single-load dispatch flags avoiding redundant getBlock() and MoreBlockCulling interface hops.
     */
    @Overwrite
    public static boolean shouldDrawSideCulling(
            BlockState thisState,
            BlockState sideState,
            BlockGetter world,
            BlockPos thisPos,
            Direction side,
            BlockPos sidePos) {
        Block thisBlock = thisState.getBlock();
        IjwfpsBlockDispatchAccess thisAccess = (thisBlock instanceof IjwfpsBlockDispatchAccess a) ? a : null;
        byte thisFlags = thisAccess != null ? thisAccess.ijwfps$dispatchFlags() : BlockDispatchCache.ALL_CUSTOM_FLAGS;

        if ((thisFlags & BlockDispatchCache.FLAG_CUSTOM_SKIP_RENDERING) != 0) {
            boolean skip = thisAccess != null
                    ? thisAccess.ijwfps$callSkipRendering(thisState, sideState, side)
                    : thisState.skipRendering(sideState, side);
            if (skip) {
                return false;
            }
        }

        MoreStateCulling selfCull = (MoreStateCulling) thisState;
        if ((thisFlags & BlockDispatchCache.FLAG_CUSTOM_MC_USES_CUSTOM_DRAW) != 0
                && selfCull.moreculling$usesCustomShouldDrawFace()) {
            Optional<Boolean> custom =
                    selfCull.moreculling$customShouldDrawFace(world, sideState, thisPos, sidePos, side);
            if (custom.isPresent()) {
                return custom.get();
            }
        }

        MoreStateCulling sideCull = (MoreStateCulling) sideState;
        if (sideCull.moreculling$canCull()) {
            if (!sideState.canOcclude()) {
                Block sideBlock = sideState.getBlock();
                IjwfpsBlockDispatchAccess sideAccess = (sideBlock instanceof IjwfpsBlockDispatchAccess a) ? a : null;
                byte sideFlags =
                        sideAccess != null ? sideAccess.ijwfps$dispatchFlags() : BlockDispatchCache.ALL_CUSTOM_FLAGS;

                if ((sideFlags & BlockDispatchCache.FLAG_CUSTOM_RENDER_SHAPE) != 0) {
                    if ((sideFlags & BlockDispatchCache.FLAG_RENDER_SHAPE_INVISIBLE) != 0) {
                        return true;
                    }
                    RenderShape shape = sideAccess != null
                            ? sideAccess.ijwfps$callGetRenderShape(sideState)
                            : sideState.getRenderShape();
                    if (shape == RenderShape.INVISIBLE) {
                        return true;
                    }
                }

                boolean attemptThis = (thisFlags & BlockDispatchCache.FLAG_CUSTOM_MC_SHOULD_ATTEMPT_CULL) == 0
                        ? selfCull.moreculling$hasQuadsOnSide(side)
                        : selfCull.moreculling$shouldAttemptToCull(side, world, thisPos);
                if (!attemptThis) {
                    return true;
                }

                Direction opposite = side.getOpposite();
                boolean attemptSide = (sideFlags & BlockDispatchCache.FLAG_CUSTOM_MC_SHOULD_ATTEMPT_CULL) == 0
                        ? sideCull.moreculling$hasQuadsOnSide(opposite)
                        : sideCull.moreculling$shouldAttemptToCull(opposite, world, sidePos);
                if (!attemptSide) {
                    return true;
                }

                boolean attemptAgainst = (sideFlags & BlockDispatchCache.FLAG_CUSTOM_MC_SHOULD_ATTEMPT_AGAINST) == 0
                        ? !sideCull.moreculling$hasTextureTranslucency(null)
                        : sideCull.moreculling$shouldAttemptToCullAgainst(null, world, sidePos);
                if (!attemptAgainst) {
                    return true;
                }
            }
            return shouldDrawFace(world, thisState, sideState, thisPos, sidePos, side);
        }
        return true;
    }
}
