package com.ijwfps.core.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Classifies {@link Block} subclasses that inherit the default no-op
 * {@link BlockBehaviour#updateShape} ({@code return state;}) without overriding it, allowing
 * {@code CollectingNeighborUpdater#shapeUpdate} to bypass immutable {@link BlockPos} copies and
 * {@code ShapeUpdate} record allocations when the target block cannot change or schedule ticks.
 */
public final class IjwfpsBlockUpdateUtil {
    private static final ClassValue<Boolean> DEFAULT_SHAPE_UPDATE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            Class<?> c = type;
            while (c != null && c != BlockBehaviour.class && c != Object.class) {
                try {
                    c.getDeclaredMethod(
                            "updateShape",
                            BlockState.class,
                            LevelReader.class,
                            ScheduledTickAccess.class,
                            BlockPos.class,
                            Direction.class,
                            BlockPos.class,
                            BlockState.class,
                            RandomSource.class);
                    return Boolean.FALSE;
                } catch (NoSuchMethodException ignored) {
                    c = c.getSuperclass();
                }
            }
            return Boolean.TRUE;
        }
    };

    private IjwfpsBlockUpdateUtil() {
    }

    public static boolean hasDefaultShapeUpdate(Block block) {
        return DEFAULT_SHAPE_UPDATE.get(block.getClass());
    }
}
