package com.ijwfps.mixin.world;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces per-tick {@link GoalSelector} {@code ObjectLinkedOpenHashSet}, {@code EnumSet}, and
 * {@code EnumMap} iterator allocations with cached {@code WrappedGoal[]} snapshots and indexed
 * enum-flag scanning ({@code V3-E5}).
 */
@Mixin(GoalSelector.class)
public abstract class GoalSelectorFastMixin {
    @Shadow
    @Final
    private static WrappedGoal NO_GOAL;

    @Shadow
    @Final
    private Map<Goal.Flag, WrappedGoal> lockedFlags;

    @Shadow
    @Final
    private Set<WrappedGoal> availableGoals;

    @Shadow
    @Final
    private EnumSet<Goal.Flag> disabledFlags;

    @Unique
    private WrappedGoal @Nullable [] ijwfps$goalsCache;

    @Unique
    private boolean ijwfps$goalsDirty = true;

    @Inject(method = "addGoal", at = @At("RETURN"))
    private void ijwfps$markGoalsDirtyOnAdd(int priority, Goal goal, CallbackInfo ci) {
        this.ijwfps$goalsDirty = true;
    }

    @Inject(method = "removeAllGoals", at = @At("RETURN"))
    private void ijwfps$markGoalsDirtyOnRemove(java.util.function.Predicate<Goal> filter, CallbackInfo ci) {
        this.ijwfps$goalsDirty = true;
    }

    /**
     * @author IJWFPS
     * @reason Indexed goal array and zero-iterator flag checks (V3-E5).
     */
    @Overwrite
    public void tick() {
        ProfilerFiller profiler = Profiler.get();
        profiler.push("goalCleanup");

        Goal.Flag[] allFlags = FlagHolder.VALUES;
        EnumSet<Goal.Flag> disabled = this.disabledFlags;
        WrappedGoal[] goals = this.ijwfps$getGoalsArray();
        for (int i = 0, len = goals.length; i < len; i++) {
            WrappedGoal wrappedGoal = goals[i];
            if (wrappedGoal.isRunning()
                && (ijwfps$goalContainsAnyFlags(wrappedGoal, disabled, allFlags)
                    || !wrappedGoal.canContinueToUse())) {
                wrappedGoal.stop();
            }
        }

        Map<Goal.Flag, WrappedGoal> locked = this.lockedFlags;
        if (!locked.isEmpty()) {
            for (int f = 0; f < allFlags.length; f++) {
                Goal.Flag flag = allFlags[f];
                WrappedGoal current = locked.get(flag);
                if (current != null && !current.isRunning()) {
                    locked.remove(flag);
                }
            }
        }

        profiler.pop();
        profiler.push("goalUpdate");

        goals = this.ijwfps$getGoalsArray();
        for (int i = 0, len = goals.length; i < len; i++) {
            WrappedGoal wrappedGoal = goals[i];
            if (!wrappedGoal.isRunning()
                && !ijwfps$goalContainsAnyFlags(wrappedGoal, disabled, allFlags)
                && ijwfps$goalCanBeReplacedForAllFlags(wrappedGoal, locked, allFlags)
                && wrappedGoal.canUse()) {
                EnumSet<Goal.Flag> flags = wrappedGoal.getFlags();
                if (!flags.isEmpty()) {
                    for (int f = 0; f < allFlags.length; f++) {
                        Goal.Flag flag = allFlags[f];
                        if (flags.contains(flag)) {
                            WrappedGoal prev = locked.getOrDefault(flag, NO_GOAL);
                            prev.stop();
                            locked.put(flag, wrappedGoal);
                        }
                    }
                }
                wrappedGoal.start();
            }
        }

        profiler.pop();
        this.tickRunningGoals(true);
    }

    /**
     * @author IJWFPS
     * @reason Indexed goal array avoids ObjectLinkedOpenHashSet iterator allocation (V3-E5).
     */
    @Overwrite
    public void tickRunningGoals(boolean tickAll) {
        ProfilerFiller profiler = Profiler.get();
        profiler.push("goalTick");
        WrappedGoal[] goals = this.ijwfps$getGoalsArray();
        for (int i = 0, len = goals.length; i < len; i++) {
            WrappedGoal wrappedGoal = goals[i];
            if (wrappedGoal.isRunning() && (tickAll || wrappedGoal.requiresUpdateEveryTick())) {
                wrappedGoal.tick();
            }
        }
        profiler.pop();
    }

    @Unique
    private WrappedGoal[] ijwfps$getGoalsArray() {
        WrappedGoal[] cache = this.ijwfps$goalsCache;
        if (this.ijwfps$goalsDirty || cache == null || cache.length != this.availableGoals.size()) {
            cache = this.availableGoals.toArray(new WrappedGoal[this.availableGoals.size()]);
            this.ijwfps$goalsCache = cache;
            this.ijwfps$goalsDirty = false;
        }
        return cache;
    }

    @Unique
    private static boolean ijwfps$goalContainsAnyFlags(
        WrappedGoal goal,
        EnumSet<Goal.Flag> disabled,
        Goal.Flag[] allFlags
    ) {
        if (disabled.isEmpty()) {
            return false;
        }
        EnumSet<Goal.Flag> goalFlags = goal.getFlags();
        if (goalFlags.isEmpty()) {
            return false;
        }
        for (int i = 0; i < allFlags.length; i++) {
            Goal.Flag flag = allFlags[i];
            if (goalFlags.contains(flag) && disabled.contains(flag)) {
                return true;
            }
        }
        return false;
    }

    @Unique
    private static boolean ijwfps$goalCanBeReplacedForAllFlags(
        WrappedGoal goal,
        Map<Goal.Flag, WrappedGoal> locked,
        Goal.Flag[] allFlags
    ) {
        if (locked.isEmpty()) {
            return true;
        }
        EnumSet<Goal.Flag> goalFlags = goal.getFlags();
        if (goalFlags.isEmpty()) {
            return true;
        }
        for (int i = 0; i < allFlags.length; i++) {
            Goal.Flag flag = allFlags[i];
            if (goalFlags.contains(flag) && !locked.getOrDefault(flag, NO_GOAL).canBeReplacedBy(goal)) {
                return false;
            }
        }
        return true;
    }

    private static final class FlagHolder {
        static final Goal.Flag[] VALUES = Goal.Flag.values();

        private FlagHolder() {}
    }
}
