package com.ijwfps.mixin.d10_world.pathfinder_zero_alloc;

import com.ijwfps.core.server.PathTypeBitmask;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Eliminates per-node {@link BlockPos}, {@link BlockPos.MutableBlockPos}, {@link java.util.EnumSet},
 * and capturing {@code computeIfAbsent} lambda allocations in {@link WalkNodeEvaluator} without
 * colliding with Lithium's {@code getPathTypeFromState}/{@code checkNeighbourBlocks} hooks
 * (RFC-025).
 */
@Mixin(WalkNodeEvaluator.class)
public abstract class WalkNodeEvaluatorZeroAllocMixin extends NodeEvaluator {
    @Shadow
    @Final
    private Long2ObjectMap<PathType> pathTypesByPosCacheByMob;

    @Shadow
    public abstract PathType getPathType(PathfindingContext context, int x, int y, int z);

    @Shadow
    public abstract PathType getPathTypeOfMob(PathfindingContext context, int x, int y, int z, Mob mob);

    @Unique
    private BlockPos.MutableBlockPos ijwfps$neighborPos;

    @Unique
    private BlockPos.MutableBlockPos ijwfps$floorBelowPos;

    @Unique
    private BlockPos.MutableBlockPos ijwfps$acceptPos;

    @Unique
    private BlockPos.MutableBlockPos ijwfps$pathTypePos;

    @Unique
    private boolean ijwfps$usesVanillaMobBB;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ijwfps$initScratch(CallbackInfo ci) {
        this.ijwfps$neighborPos = new BlockPos.MutableBlockPos();
        this.ijwfps$floorBelowPos = new BlockPos.MutableBlockPos();
        this.ijwfps$acceptPos = new BlockPos.MutableBlockPos();
        this.ijwfps$pathTypePos = new BlockPos.MutableBlockPos();
        this.ijwfps$usesVanillaMobBB = PathTypeBitmask.usesVanillaMobBB(this.getClass());
    }

    @Redirect(method = "getNeighbors", at = @At(value = "NEW", target = "(III)Lnet/minecraft/core/BlockPos;"))
    private BlockPos ijwfps$reuseNeighborFloorPos(int x, int y, int z) {
        return this.ijwfps$neighborPos.set(x, y, z);
    }

    @Redirect(
            method = "getFloorLevel(Lnet/minecraft/core/BlockPos;)D",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/world/level/pathfinder/WalkNodeEvaluator;getFloorLevel(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)D"))
    private double ijwfps$getFloorLevelZeroAlloc(BlockGetter level, BlockPos pos) {
        BlockPos.MutableBlockPos below = this.ijwfps$floorBelowPos.set(pos.getX(), pos.getY() - 1, pos.getZ());
        VoxelShape shape = level.getBlockState(below).getCollisionShape(level, below);
        return (double) below.getY() + (shape.isEmpty() ? 0.0D : shape.max(Direction.Axis.Y));
    }

    @Redirect(
            method = "findAcceptedNode",
            at = @At(value = "NEW", target = "()Lnet/minecraft/core/BlockPos$MutableBlockPos;"))
    private BlockPos.MutableBlockPos ijwfps$reuseAcceptPos() {
        return this.ijwfps$acceptPos;
    }

    @Redirect(
            method =
                    "getPathType(Lnet/minecraft/world/level/pathfinder/PathfindingContext;III)Lnet/minecraft/world/level/pathfinder/PathType;",
            at = @At(value = "NEW", target = "(III)Lnet/minecraft/core/BlockPos$MutableBlockPos;"))
    private BlockPos.MutableBlockPos ijwfps$reusePathTypePos(int x, int y, int z) {
        return this.ijwfps$pathTypePos.set(x, y, z);
    }

    @Inject(method = "getCachedPathType", at = @At("HEAD"), cancellable = true)
    private void ijwfps$getCachedPathTypeNoLambda(int x, int y, int z, CallbackInfoReturnable<PathType> cir) {
        long key = BlockPos.asLong(x, y, z);
        PathType cached = this.pathTypesByPosCacheByMob.get(key);
        if (cached != null) {
            cir.setReturnValue(cached);
            return;
        }
        PathType computed = this.getPathTypeOfMob(this.currentContext, x, y, z, this.mob);
        this.pathTypesByPosCacheByMob.put(key, computed);
        cir.setReturnValue(computed);
    }

    @Inject(method = "getPathTypeOfMob", at = @At("HEAD"), cancellable = true)
    private void ijwfps$getPathTypeOfMobBitmask(
            PathfindingContext context, int x, int y, int z, Mob mob, CallbackInfoReturnable<PathType> cir) {
        if (!PathTypeBitmask.FITS_32
                || !this.ijwfps$usesVanillaMobBB
                || this.entityWidth <= 0
                || this.entityHeight <= 0
                || this.entityDepth <= 0) {
            return;
        }
        int width = this.entityWidth;
        int height = this.entityHeight;
        int depth = this.entityDepth;
        boolean canPassDoors = this.canPassDoors();
        boolean canOpenDoors = this.canOpenDoors();
        int mask = 0;
        PathType rawOriginType = null;
        BlockPos mobPos = null;

        for (int dx = 0; dx < width; dx++) {
            for (int dy = 0; dy < height; dy++) {
                for (int dz = 0; dz < depth; dz++) {
                    PathType type = this.getPathType(context, x + dx, y + dy, z + dz);
                    if (dx == 0 && dy == 0 && dz == 0) {
                        rawOriginType = type;
                    }
                    if (type == PathType.DOOR_WOOD_CLOSED && canOpenDoors && canPassDoors) {
                        type = PathType.WALKABLE_DOOR;
                    }
                    if (type == PathType.DOOR_OPEN && !canPassDoors) {
                        type = PathType.BLOCKED;
                    }
                    if (type == PathType.RAIL) {
                        if (mobPos == null) {
                            mobPos = this.mob.blockPosition();
                        }
                        if (this.getPathType(context, mobPos.getX(), mobPos.getY(), mobPos.getZ()) != PathType.RAIL
                                && this.getPathType(context, mobPos.getX(), mobPos.getY() - 1, mobPos.getZ())
                                        != PathType.RAIL) {
                            type = PathType.UNPASSABLE_RAIL;
                        }
                    }
                    mask |= (1 << type.ordinal());
                }
            }
        }
        cir.setReturnValue(PathTypeBitmask.resolveFromMask(mask, mob, rawOriginType, width));
    }
}
