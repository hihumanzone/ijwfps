package com.ijwfps.mixin.world;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityFluidInteraction;
import net.minecraft.world.entity.EntityFluidInteraction.CurrentAccumulator;
import net.minecraft.world.entity.EntityFluidInteraction.Tracker;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Replaces enhanced-for {@code ArrayList$Itr} allocations across {@link EntityFluidInteraction}
 * query and tick methods with fast empty-list early returns and indexed loops.
 */
@Mixin(EntityFluidInteraction.class)
public abstract class EntityFluidInteractionFastMixin {
    @Shadow
    @Final
    private List<Tracker> fluidTrackers;

    /**
     * @author IJWFPS
     * @reason Avoid ArrayList$Itr allocations on dry entities.
     */
    @Overwrite
    private Tracker getOrCreateTrackerFor(Holder<Fluid> fluidType) {
        List<Tracker> list = this.fluidTrackers;
        for (int i = 0, n = list.size(); i < n; i++) {
            Tracker tracker = list.get(i);
            if (tracker.fluidType.equals(fluidType)) {
                return tracker;
            }
        }
        Tracker tracker = new Tracker(fluidType);
        list.add(tracker);
        return tracker;
    }

    /**
     * @author IJWFPS
     * @reason Indexed iteration avoids ArrayList$Itr allocation.
     */
    @Overwrite
    public void applyCurrentsTo(Entity entity) {
        List<Tracker> list = this.fluidTrackers;
        int n = list.size();
        if (n == 0) {
            return;
        }
        Vec3 impulse = Vec3.ZERO;
        for (int i = 0; i < n; i++) {
            Tracker fluidTracker = list.get(i);
            CurrentAccumulator current = fluidTracker.getCurrentAccumulator();
            if (current != null) {
                double flowScale = fluidTracker.fluidType.value().getFlowScale(entity.level());
                Vec3 impulseForFluid = current.getImpulse(entity, flowScale);
                impulse = impulse.add(impulseForFluid);
            }
        }
        Vec3 oldMovement = entity.getDeltaMovement();
        if (Mth.lengthSquared(oldMovement.x + impulse.x, oldMovement.z + impulse.z) < 9.0E-6
                && impulse.length() > 1.0E-5F
                && impulse.length() < 0.0045000000000000005) {
            impulse = impulse.normalize().scale(0.0045000000000000005);
        }
        entity.addDeltaMovement(impulse);
    }

    /**
     * @author IJWFPS
     * @reason Indexed iteration avoids ArrayList$Itr allocation.
     */
    @Overwrite
    public @Nullable BlockPos getFluidPos(TagKey<Fluid> fluid) {
        List<Tracker> list = this.fluidTrackers;
        for (int i = 0, n = list.size(); i < n; i++) {
            Tracker tracker = list.get(i);
            if (tracker.fluidType.is(fluid)) {
                return tracker.pos;
            }
        }
        return null;
    }

    /**
     * @author IJWFPS
     * @reason Indexed iteration avoids ArrayList$Itr allocation.
     */
    @Overwrite
    public double getFluidHeight(TagKey<Fluid> fluid) {
        List<Tracker> list = this.fluidTrackers;
        double height = 0.0;
        for (int i = 0, n = list.size(); i < n; i++) {
            Tracker tracker = list.get(i);
            if (tracker.height > height && tracker.fluidType.is(fluid)) {
                height = tracker.height;
            }
        }
        return height;
    }

    /**
     * @author IJWFPS
     * @reason Indexed iteration avoids ArrayList$Itr allocation.
     */
    @Overwrite
    public boolean isInFluid(TagKey<Fluid> fluid) {
        List<Tracker> list = this.fluidTrackers;
        for (int i = 0, n = list.size(); i < n; i++) {
            Tracker tracker = list.get(i);
            if (tracker.fluidType.is(fluid) && tracker.height > 0.0) {
                return true;
            }
        }
        return false;
    }

    /**
     * @author IJWFPS
     * @reason Indexed iteration avoids ArrayList$Itr allocation.
     */
    @Overwrite
    @Deprecated
    public boolean isInFluid(ResourceKey<Fluid> fluid) {
        List<Tracker> list = this.fluidTrackers;
        for (int i = 0, n = list.size(); i < n; i++) {
            Tracker tracker = list.get(i);
            if (tracker.fluidType.is(fluid) && tracker.height > 0.0) {
                return true;
            }
        }
        return false;
    }

    /**
     * @author IJWFPS
     * @reason Indexed iteration avoids ArrayList$Itr allocation.
     */
    @Overwrite
    public boolean isInFluid() {
        List<Tracker> list = this.fluidTrackers;
        for (int i = 0, n = list.size(); i < n; i++) {
            if (list.get(i).height > 0.0) {
                return true;
            }
        }
        return false;
    }

    /**
     * @author IJWFPS
     * @reason Indexed iteration avoids ArrayList$Itr allocation.
     */
    @Overwrite
    public boolean isEyeInFluid(TagKey<Fluid> fluid) {
        List<Tracker> list = this.fluidTrackers;
        for (int i = 0, n = list.size(); i < n; i++) {
            Tracker tracker = list.get(i);
            if (tracker.eyesInside && tracker.fluidType.is(fluid)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @author IJWFPS
     * @reason Indexed iteration avoids ArrayList$Itr allocation.
     */
    @Overwrite
    public boolean isEyeInFluid(ResourceKey<Fluid> fluid) {
        List<Tracker> list = this.fluidTrackers;
        for (int i = 0, n = list.size(); i < n; i++) {
            Tracker tracker = list.get(i);
            if (tracker.eyesInside && tracker.fluidType.is(fluid)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @author IJWFPS
     * @reason Eliminates 693 MB / 15s ArrayList$Itr allocations on dry entities.
     */
    @Overwrite
    public void forEnteredFluids(Consumer<Holder<Fluid>> onEnterFluid) {
        List<Tracker> list = this.fluidTrackers;
        for (int i = 0, n = list.size(); i < n; i++) {
            Tracker fluidTracker = list.get(i);
            if (!fluidTracker.wasInFluid && fluidTracker.height > 0.0) {
                onEnterFluid.accept(fluidTracker.fluidType);
            }
        }
    }

    /**
     * @author IJWFPS
     * @reason Indexed iteration avoids ArrayList$Itr allocation.
     */
    @Overwrite
    public List<Holder<Fluid>> getFluidsToJumpIn(double fluidJumpThreshold) {
        List<Tracker> list = this.fluidTrackers;
        int n = list.size();
        List<Holder<Fluid>> fluidsToJumpIn = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Tracker fluidTracker = list.get(i);
            if (fluidTracker.height > fluidJumpThreshold) {
                fluidsToJumpIn.add(fluidTracker.fluidType);
            }
        }
        return fluidsToJumpIn;
    }

    /**
     * @author IJWFPS
     * @reason Indexed iteration avoids ArrayList$Itr allocation.
     */
    @Overwrite
    public OptionalDouble getDrag() {
        List<Tracker> list = this.fluidTrackers;
        int n = list.size();
        if (n == 0) {
            return OptionalDouble.empty();
        }
        double maxDrag = Double.POSITIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            Tracker fluidTracker = list.get(i);
            if (fluidTracker.height > 0.0) {
                float drag = fluidTracker.fluidType.value().getDrag();
                if (drag < maxDrag) {
                    maxDrag = drag;
                }
            }
        }
        return maxDrag == Double.POSITIVE_INFINITY ? OptionalDouble.empty() : OptionalDouble.of(maxDrag);
    }

    /**
     * @author IJWFPS
     * @reason Indexed iteration avoids ArrayList$Itr allocation.
     */
    @Overwrite
    public float getFallDistanceMultiplier() {
        List<Tracker> list = this.fluidTrackers;
        int n = list.size();
        if (n == 0) {
            return 1.0F;
        }
        float fallDistanceMultiplier = 1.0F;
        for (int i = 0; i < n; i++) {
            Tracker fluidTracker = list.get(i);
            float fluidFallDistanceMultiplier = fluidTracker.fluidType.value().getFallDistanceMultiplier();
            if (fluidTracker.touchedWhileMoving && fluidFallDistanceMultiplier == 0.0F) {
                return 0.0F;
            }
            if (fluidTracker.height > 0.0) {
                fallDistanceMultiplier = Math.min(fallDistanceMultiplier, fluidFallDistanceMultiplier);
            }
        }
        return fallDistanceMultiplier;
    }
}
