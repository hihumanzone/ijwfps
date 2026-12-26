package com.ijwfps.core.server;

import com.ijwfps.bridge.server.IjwfpsEntityInsideAccess;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.CrashReport;
import net.minecraft.CrashReportCategory;
import net.minecraft.CrashReportUtil;
import net.minecraft.ReportedException;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Reusable, reentrancy-guarded {@link BlockGetter.BlockStepVisitor} eliminating per-tick
 * {@link java.util.concurrent.atomic.AtomicInteger} and 10-capture lambda allocations in
 * {@link Entity#checkInsideBlocks} (RFC-024).
 */
public final class IjwfpsInsideBlockVisitor implements BlockGetter.BlockStepVisitor {
    private final Entity entity;
    private final IjwfpsEntityInsideAccess access;

    public boolean inUse;
    public int lastStep;
    private int maxSteps;
    private boolean debug;
    private Vec3 from;
    private Vec3 to;
    private LongSet visitedBlocks;
    private boolean isLongMove;
    private AABB deflatedBox;
    private InsideBlockEffectApplier.StepBasedCollector collector;

    public IjwfpsInsideBlockVisitor(Entity entity, IjwfpsEntityInsideAccess access) {
        this.entity = entity;
        this.access = access;
    }

    public void begin(
            int maxSteps,
            boolean debug,
            Vec3 from,
            Vec3 to,
            LongSet visitedBlocks,
            boolean isLongMove,
            AABB deflatedBox,
            InsideBlockEffectApplier.StepBasedCollector collector) {
        this.inUse = true;
        this.lastStep = 0;
        this.maxSteps = maxSteps;
        this.debug = debug;
        this.from = from;
        this.to = to;
        this.visitedBlocks = visitedBlocks;
        this.isLongMove = isLongMove;
        this.deflatedBox = deflatedBox;
        this.collector = collector;
    }

    public void end() {
        this.from = null;
        this.to = null;
        this.visitedBlocks = null;
        this.deflatedBox = null;
        this.collector = null;
        this.inUse = false;
    }

    @Override
    public boolean visit(BlockPos pos, int step) {
        if (!this.entity.isAlive()) {
            return false;
        }
        if (step >= this.maxSteps) {
            return false;
        }
        this.lastStep = step;
        Level lvl = this.access.ijwfps$level();
        BlockState state = lvl.getBlockState(pos);
        if (state.isAir()) {
            if (this.debug) {
                this.access.ijwfps$debugBlockIntersection((ServerLevel) lvl, pos.immutable(), false, false);
            }
            return true;
        }
        VoxelShape shape = state.getEntityInsideCollisionShape(lvl, pos, this.entity);
        boolean inBlock = shape == Shapes.block()
                || this.access.ijwfps$collidedWithShapeMovingFrom(
                        this.from, this.to, shape.move(new Vec3(pos)).toAabbs());
        FluidState fluidState = state.getFluidState();
        boolean inFluid = this.access.ijwfps$collidedWithFluid(fluidState, pos, this.from, this.to);
        if ((!inBlock && !inFluid) || !this.visitedBlocks.add(pos.asLong())) {
            return true;
        }
        if (inBlock) {
            try {
                boolean intersectsEnd = this.isLongMove || this.deflatedBox.intersects(pos);
                this.collector.advanceStep(step);
                state.entityInside(lvl, pos, this.entity, this.collector, intersectsEnd);
                Vec3 capturedFrom = this.from;
                Vec3 capturedTo = this.to;
                this.access.ijwfps$onInsideBlock(state, () -> shape.clip(capturedFrom, capturedTo, pos) != null);
            } catch (Throwable t) {
                CrashReport report = CrashReport.forThrowable(t, "Colliding entity with block");
                CrashReportCategory blockCat = report.addCategory("Block being collided with");
                CrashReportUtil.populateBlockDetails(blockCat, lvl, pos, state);
                CrashReportCategory entCat = report.addCategory("Entity being checked for collision");
                this.entity.fillCrashReportCategory(entCat);
                throw new ReportedException(report);
            }
        }
        if (inFluid) {
            this.collector.advanceStep(step);
            this.access.ijwfps$fluidInteraction().visitedFluidDuringMovement(fluidState.getType());
            fluidState.entityInside(lvl, pos, this.entity, this.collector);
        }
        if (this.debug) {
            this.access.ijwfps$debugBlockIntersection((ServerLevel) lvl, pos.immutable(), inBlock, inFluid);
        }
        return true;
    }
}
