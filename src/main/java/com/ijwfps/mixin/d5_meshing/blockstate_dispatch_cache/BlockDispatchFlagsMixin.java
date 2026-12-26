package com.ijwfps.mixin.d5_meshing.blockstate_dispatch_cache;

import com.ijwfps.bridge.chunk.IjwfpsBlockDispatchAccess;
import com.ijwfps.core.chunk.BlockDispatchCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Caches post-mixin override bitflags and an atomic single-word epoch-tagged
 * {@code #moreculling:dont_cull} membership result directly on {@link BlockBehaviour} (~1,100
 * {@link Block} instances, zero extra bytes on {@link BlockState}).
 */
@Mixin(BlockBehaviour.class)
public abstract class BlockDispatchFlagsMixin implements IjwfpsBlockDispatchAccess {
    @Unique
    private byte ijwfps$dispatchFlags;

    @Unique
    private int ijwfps$dontCullPacked;

    @Shadow
    protected abstract boolean skipRendering(BlockState state, BlockState other, Direction direction);

    @Shadow
    protected abstract RenderShape getRenderShape(BlockState state);

    @Shadow
    protected abstract float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos);

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ijwfps$initDispatchFlags(BlockBehaviour.Properties properties, CallbackInfo ci) {
        this.ijwfps$dispatchFlags = BlockDispatchCache.flagsFor(this.getClass());
    }

    @Override
    public byte ijwfps$dispatchFlags() {
        return this.ijwfps$dispatchFlags;
    }

    @Override
    public boolean ijwfps$isDontCullFast(BlockState state, TagKey<Block> dontCullTag) {
        int expectedBase = BlockDispatchCache.tagEpoch() << 1;
        int packed = this.ijwfps$dontCullPacked;
        if ((packed & ~1) == expectedBase) {
            return (packed & 1) != 0;
        }
        boolean isDontCull = state.is(dontCullTag);
        this.ijwfps$dontCullPacked = expectedBase | (isDontCull ? 1 : 0);
        return isDontCull;
    }

    @Override
    public boolean ijwfps$callSkipRendering(BlockState state, BlockState other, Direction direction) {
        return this.skipRendering(state, other, direction);
    }

    @Override
    public RenderShape ijwfps$callGetRenderShape(BlockState state) {
        return this.getRenderShape(state);
    }

    @Override
    public float ijwfps$callGetShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return this.getShadeBrightness(state, level, pos);
    }
}
