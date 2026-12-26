package com.ijwfps.bridge.chunk;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Exposes per-{@link Block} post-mixin override bitflags, atomic epoch-tagged
 * {@code #moreculling:dont_cull} membership, and package-safe dynamic dispatch bridges for
 * protected {@code BlockBehaviour} methods without adding any fields to {@link BlockState}
 * (preserving FerriteCore's compact {@code BlockState} footprint).
 */
public interface IjwfpsBlockDispatchAccess {
    byte ijwfps$dispatchFlags();

    boolean ijwfps$isDontCullFast(BlockState state, TagKey<Block> dontCullTag);

    boolean ijwfps$callSkipRendering(BlockState state, BlockState other, Direction direction);

    RenderShape ijwfps$callGetRenderShape(BlockState state);

    float ijwfps$callGetShadeBrightness(BlockState state, BlockGetter level, BlockPos pos);
}
