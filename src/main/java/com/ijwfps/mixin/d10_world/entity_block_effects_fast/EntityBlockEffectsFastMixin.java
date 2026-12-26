package com.ijwfps.mixin.d10_world.entity_block_effects_fast;

import com.ijwfps.bridge.server.IjwfpsEntityInsideAccess;
import com.ijwfps.core.server.IjwfpsInsideBlockVisitor;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.debug.DebugSubscriptions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityFluidInteraction;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Reorders {@link Entity#isOnFire()} to check {@code remainingFireTicks} before virtual
 * {@link Entity#fireImmune()}, skips clearing empty {@code visitedBlocks} sets, and replaces
 * per-tick {@code AtomicInteger} + 10-capture lambda allocations in {@link Entity#checkInsideBlocks}
 * with a reentrancy-safe reusable {@link IjwfpsInsideBlockVisitor} (RFC-024).
 */
@Mixin(Entity.class)
public abstract class EntityBlockEffectsFastMixin implements IjwfpsEntityInsideAccess {
    @Unique
    private static final double IJWFPS_LONG_MOVE_SQ = Mth.square(0.9999900000002526D);

    @Shadow
    private Level level;

    @Shadow
    private int remainingFireTicks;

    @Shadow
    @Final
    protected EntityFluidInteraction fluidInteraction;

    @Shadow
    public abstract boolean fireImmune();

    @Shadow
    protected abstract boolean getSharedFlag(int flag);

    @Shadow
    protected abstract AABB makeBoundingBox(Vec3 position);

    @Shadow
    protected abstract boolean collidedWithShapeMovingFrom(Vec3 from, Vec3 to, List<AABB> boxes);

    @Shadow
    protected abstract boolean collidedWithFluid(FluidState fluidState, BlockPos pos, Vec3 from, Vec3 to);

    @Shadow
    protected abstract void onInsideBlock(BlockState state, BooleanSupplier insideShapeSupplier);

    @Shadow
    protected abstract void debugBlockIntersection(ServerLevel level, BlockPos pos, boolean inBlock, boolean inFluid);

    @Unique
    private IjwfpsInsideBlockVisitor ijwfps$insideVisitor;

    @Override
    public Level ijwfps$level() {
        return this.level;
    }

    @Override
    public EntityFluidInteraction ijwfps$fluidInteraction() {
        return this.fluidInteraction;
    }

    @Override
    public boolean ijwfps$collidedWithShapeMovingFrom(Vec3 from, Vec3 to, List<AABB> boxes) {
        return this.collidedWithShapeMovingFrom(from, to, boxes);
    }

    @Override
    public boolean ijwfps$collidedWithFluid(FluidState fluidState, BlockPos pos, Vec3 from, Vec3 to) {
        return this.collidedWithFluid(fluidState, pos, from, to);
    }

    @Override
    public void ijwfps$onInsideBlock(BlockState state, BooleanSupplier insideShapeSupplier) {
        this.onInsideBlock(state, insideShapeSupplier);
    }

    @Override
    public void ijwfps$debugBlockIntersection(ServerLevel level, BlockPos pos, boolean inBlock, boolean inFluid) {
        this.debugBlockIntersection(level, pos, inBlock, inFluid);
    }

    /**
     * @author IJWFPS
     * @reason Check remainingFireTicks before virtual fireImmune() (avoids SynchedEntityData on ItemEntity).
     */
    @Overwrite
    public boolean isOnFire() {
        boolean client = this.level != null && this.level.isClientSide();
        if (this.remainingFireTicks <= 0 && (!client || !this.getSharedFlag(0))) {
            return false;
        }
        return !this.fireImmune();
    }

    @Redirect(
            method =
                    "checkInsideBlocks(Ljava/util/List;Lnet/minecraft/world/entity/InsideBlockEffectApplier$StepBasedCollector;)V",
            at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/longs/LongSet;clear()V"))
    private void ijwfps$clearVisitedOnlyIfNonEmpty(LongSet visited) {
        if (!visited.isEmpty()) {
            visited.clear();
        }
    }

    /**
     * @author IJWFPS
     * @reason Reuse a reentrancy-safe BlockStepVisitor eliminating per-tick AtomicInteger and lambda allocations.
     */
    @Overwrite
    private int checkInsideBlocks(
            Vec3 from,
            Vec3 to,
            InsideBlockEffectApplier.StepBasedCollector collector,
            LongSet visitedBlocks,
            int maxSteps) {
        AABB deflatedBox = this.makeBoundingBox(to).deflate(9.999999747378752E-6D);
        boolean isLongMove = from.distanceToSqr(to) > IJWFPS_LONG_MOVE_SQ;
        boolean debug = this.level instanceof ServerLevel sl
                && sl.getServer().debugSubscribers().hasAnySubscriberFor(DebugSubscriptions.ENTITY_BLOCK_INTERSECTIONS);

        IjwfpsInsideBlockVisitor visitor = this.ijwfps$insideVisitor;
        boolean pooled;
        if (visitor == null) {
            visitor = new IjwfpsInsideBlockVisitor((Entity) (Object) this, this);
            this.ijwfps$insideVisitor = visitor;
            pooled = true;
        } else if (!visitor.inUse) {
            pooled = true;
        } else {
            visitor = new IjwfpsInsideBlockVisitor((Entity) (Object) this, this);
            pooled = false;
        }

        visitor.begin(maxSteps, debug, from, to, visitedBlocks, isLongMove, deflatedBox, collector);
        try {
            BlockGetter.forEachBlockIntersectedBetween(from, to, deflatedBox, visitor);
            return visitor.lastStep + 1;
        } finally {
            if (pooled) {
                visitor.end();
            }
        }
    }
}
