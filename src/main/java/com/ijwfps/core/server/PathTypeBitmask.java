package com.ijwfps.core.server;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.jspecify.annotations.Nullable;

/**
 * Pure 32-bit bitmask replacement for {@link java.util.EnumSet}{@code <PathType>} inside
 * {@link WalkNodeEvaluator#getPathTypeOfMob} (RFC-025).
 *
 * <p>Preserves exact ordinal iteration order of {@link java.util.EnumSet} via
 * {@link Integer#numberOfTrailingZeros(int)} and automatically falls back to vanilla if a mod
 * injects more than 32 {@link PathType} enum constants or overrides
 * {@link WalkNodeEvaluator#getPathTypeWithinMobBB}.
 */
public final class PathTypeBitmask {
    private static final PathType[] VALUES = PathType.values();
    public static final boolean FITS_32 = VALUES.length <= 32;
    public static final int FENCE_BIT = FITS_32 ? (1 << PathType.FENCE.ordinal()) : 0;
    public static final int UNPASSABLE_RAIL_BIT = FITS_32 ? (1 << PathType.UNPASSABLE_RAIL.ordinal()) : 0;

    private static final ClassValue<Boolean> VANILLA_MOB_BB = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod(
                                        "getPathTypeWithinMobBB",
                                        PathfindingContext.class,
                                        int.class,
                                        int.class,
                                        int.class)
                                .getDeclaringClass()
                        == WalkNodeEvaluator.class;
            } catch (NoSuchMethodException e) {
                return Boolean.FALSE;
            }
        }
    };

    private PathTypeBitmask() {}

    public static boolean usesVanillaMobBB(Class<?> evaluatorClass) {
        return VANILLA_MOB_BB.get(evaluatorClass);
    }

    /**
     * Checks the O(1) priority short-circuits (singleton bit, {@code FENCE}, {@code UNPASSABLE_RAIL}).
     * Returns {@code null} if full malus comparison across set bits is required.
     */
    public static @Nullable PathType priorityOverride(int mask) {
        if ((mask & (mask - 1)) == 0) {
            return VALUES[Integer.numberOfTrailingZeros(mask)];
        }
        if ((mask & FENCE_BIT) != 0) {
            return PathType.FENCE;
        }
        if ((mask & UNPASSABLE_RAIL_BIT) != 0) {
            return PathType.UNPASSABLE_RAIL;
        }
        return null;
    }

    /**
     * Finalizes the chosen {@link PathType} after scanning all bits in ascending ordinal order,
     * matching vanilla {@link WalkNodeEvaluator#getPathTypeOfMob}.
     */
    public static PathType finalizeChoice(
            PathType best,
            float bestMalus,
            PathType rawOriginType,
            float originMalus,
            float bigMobDangerMalus,
            int entityWidth) {
        if (entityWidth > 1) {
            if (originMalus < bestMalus && bigMobDangerMalus < bestMalus) {
                return PathType.BIG_MOBS_CLOSE_TO_DANGER;
            }
            return best;
        }
        if (rawOriginType == PathType.OPEN && best != PathType.OPEN && bestMalus == 0.0F) {
            return PathType.OPEN;
        }
        return best;
    }

    /**
     * Zero-allocation runtime resolution matching {@link WalkNodeEvaluator#getPathTypeOfMob}
     * bit-for-bit.
     */
    public static PathType resolveFromMask(int mask, Mob mob, PathType rawOriginType, int entityWidth) {
        PathType fast = priorityOverride(mask);
        if (fast != null) {
            return fast;
        }
        PathType best = PathType.BLOCKED;
        float bestMalus = mob.getPathfindingMalus(best);
        for (int m = mask; m != 0; m &= (m - 1)) {
            PathType candidate = VALUES[Integer.numberOfTrailingZeros(m)];
            float malus = mob.getPathfindingMalus(candidate);
            if (malus < 0.0F) {
                return candidate;
            }
            if (malus >= bestMalus) {
                bestMalus = malus;
                best = candidate;
            }
        }
        if (entityWidth > 1) {
            float originMalus = mob.getPathfindingMalus(rawOriginType);
            float dangerMalus =
                    originMalus < bestMalus ? mob.getPathfindingMalus(PathType.BIG_MOBS_CLOSE_TO_DANGER) : bestMalus;
            return finalizeChoice(best, bestMalus, rawOriginType, originMalus, dangerMalus, entityWidth);
        }
        return finalizeChoice(best, bestMalus, rawOriginType, 0.0F, 0.0F, entityWidth);
    }

    /**
     * Pure table-backed entry point for S0 property tests verifying identical semantics against
     * vanilla {@link java.util.EnumSet} logic without needing a live server world.
     */
    public static PathType resolveFromTable(int mask, float[] malusByOrdinal, PathType rawOriginType, int entityWidth) {
        PathType fast = priorityOverride(mask);
        if (fast != null) {
            return fast;
        }
        PathType best = PathType.BLOCKED;
        float bestMalus = malusByOrdinal[best.ordinal()];
        for (int m = mask; m != 0; m &= (m - 1)) {
            int ord = Integer.numberOfTrailingZeros(m);
            float malus = malusByOrdinal[ord];
            if (malus < 0.0F) {
                return VALUES[ord];
            }
            if (malus >= bestMalus) {
                bestMalus = malus;
                best = VALUES[ord];
            }
        }
        float originMalus = malusByOrdinal[rawOriginType.ordinal()];
        float dangerMalus = malusByOrdinal[PathType.BIG_MOBS_CLOSE_TO_DANGER.ordinal()];
        return finalizeChoice(best, bestMalus, rawOriginType, originMalus, dangerMalus, entityWidth);
    }
}
