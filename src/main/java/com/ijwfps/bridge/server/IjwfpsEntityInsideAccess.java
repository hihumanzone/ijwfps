package com.ijwfps.bridge.server;

import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityFluidInteraction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Bridge exposing protected {@link net.minecraft.world.entity.Entity} inside-block hooks to the
 * top-level {@link com.ijwfps.core.server.IjwfpsInsideBlockVisitor} helper without declaring an
 * inner class inside a {@code @Mixin} (RFC-024).
 */
public interface IjwfpsEntityInsideAccess {
    Level ijwfps$level();

    EntityFluidInteraction ijwfps$fluidInteraction();

    boolean ijwfps$collidedWithShapeMovingFrom(Vec3 from, Vec3 to, List<AABB> boxes);

    boolean ijwfps$collidedWithFluid(FluidState fluidState, BlockPos pos, Vec3 from, Vec3 to);

    void ijwfps$onInsideBlock(BlockState state, BooleanSupplier insideShapeSupplier);

    void ijwfps$debugBlockIntersection(ServerLevel level, BlockPos pos, boolean inBlock, boolean inFluid);
}
