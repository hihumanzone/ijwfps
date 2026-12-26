package com.ijwfps.mixin.d5_meshing.blockstate_dispatch_cache;

import com.ijwfps.bridge.chunk.IjwfpsBlockDispatchAccess;
import com.ijwfps.core.chunk.BlockDispatchCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Replaces megamorphic virtual dispatch on {@link BlockBehaviour.BlockStateBase#skipRendering},
 * {@link BlockBehaviour.BlockStateBase#getRenderShape}, and
 * {@link BlockBehaviour.BlockStateBase#getShadeBrightness} with a single bitmask check against
 * {@link BlockBehaviour}'s post-mixin override flags (RFC-017).
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateBaseDispatchFastMixin {
    @Shadow
    public abstract Block getBlock();

    @Shadow
    protected abstract BlockState asState();

    @Shadow
    public abstract boolean isCollisionShapeFullBlock(BlockGetter level, BlockPos pos);

    /**
     * @author IJWFPS
     * @reason Single bitmask fast path avoiding megamorphic Block.skipRendering dispatch on ~98% of blocks.
     */
    @Overwrite
    public boolean skipRendering(BlockState other, Direction direction) {
        IjwfpsBlockDispatchAccess access = (IjwfpsBlockDispatchAccess) this.getBlock();
        if ((access.ijwfps$dispatchFlags() & BlockDispatchCache.FLAG_CUSTOM_SKIP_RENDERING) == 0) {
            return false;
        }
        return access.ijwfps$callSkipRendering(this.asState(), other, direction);
    }

    /**
     * @author IJWFPS
     * @reason Single bitmask fast path (<35B MaxInlineSize) avoiding megamorphic Block.getRenderShape dispatch.
     */
    @Overwrite
    public RenderShape getRenderShape() {
        IjwfpsBlockDispatchAccess access = (IjwfpsBlockDispatchAccess) this.getBlock();
        int flags = access.ijwfps$dispatchFlags();
        return (flags & BlockDispatchCache.FLAG_CUSTOM_RENDER_SHAPE) == 0
                ? RenderShape.MODEL
                : this.ijwfps$getRenderShapeSlow(access, flags);
    }

    @Unique
    private RenderShape ijwfps$getRenderShapeSlow(IjwfpsBlockDispatchAccess access, int flags) {
        if ((flags & BlockDispatchCache.FLAG_RENDER_SHAPE_INVISIBLE) != 0) {
            return RenderShape.INVISIBLE;
        }
        return access.ijwfps$callGetRenderShape(this.asState());
    }

    /**
     * @author IJWFPS
     * @reason Single bitmask fast path avoiding megamorphic Block.getShadeBrightness dispatch on standard blocks.
     */
    @Overwrite
    public float getShadeBrightness(BlockGetter level, BlockPos pos) {
        IjwfpsBlockDispatchAccess access = (IjwfpsBlockDispatchAccess) this.getBlock();
        if ((access.ijwfps$dispatchFlags() & BlockDispatchCache.FLAG_CUSTOM_SHADE_BRIGHTNESS) == 0) {
            return this.isCollisionShapeFullBlock(level, pos) ? 0.2F : 1.0F;
        }
        return access.ijwfps$callGetShadeBrightness(this.asState(), level, pos);
    }
}
