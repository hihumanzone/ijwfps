package com.ijwfps.core.chunk;

import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.BarrierBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.StructureVoidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Post-mixin runtime override classifier for {@link Block} subclasses plus a datapack-reload-safe
 * tag epoch counter (RFC-017).
 *
 * <p>Uses {@link ClassValue} to inspect final transformed {@link Block} classes (capturing vanilla
 * subclasses, CullLeaves, MoreCulling block mixins, and arbitrary modded blocks). On any
 * reflection failure, conservatively marks all override bits set so vanilla/mod dispatch runs.
 */
public final class BlockDispatchCache {
    public static final byte FLAG_CUSTOM_SKIP_RENDERING = 1 << 0;
    public static final byte FLAG_CUSTOM_RENDER_SHAPE = 1 << 1;
    public static final byte FLAG_CUSTOM_SHADE_BRIGHTNESS = 1 << 2;
    public static final byte FLAG_CUSTOM_MC_USES_CUSTOM_DRAW = 1 << 3;
    public static final byte FLAG_CUSTOM_MC_CANT_CULL_AGAINST = 1 << 4;
    public static final byte FLAG_CUSTOM_MC_SHOULD_ATTEMPT_CULL = 1 << 5;
    public static final byte FLAG_CUSTOM_MC_SHOULD_ATTEMPT_AGAINST = 1 << 6;
    /** Exact vanilla blocks whose {@code getRenderShape} unconditionally returns {@code RenderShape.INVISIBLE}. */
    public static final byte FLAG_RENDER_SHAPE_INVISIBLE = (byte) (1 << 7);

    public static final byte ALL_CUSTOM_FLAGS = FLAG_CUSTOM_SKIP_RENDERING
            | FLAG_CUSTOM_RENDER_SHAPE
            | FLAG_CUSTOM_SHADE_BRIGHTNESS
            | FLAG_CUSTOM_MC_USES_CUSTOM_DRAW
            | FLAG_CUSTOM_MC_CANT_CULL_AGAINST
            | FLAG_CUSTOM_MC_SHOULD_ATTEMPT_CULL
            | FLAG_CUSTOM_MC_SHOULD_ATTEMPT_AGAINST;

    private static volatile int globalTagEpoch = 1;

    private static final ClassValue<Byte> CLASS_FLAGS = new ClassValue<>() {
        @Override
        protected Byte computeValue(Class<?> type) {
            return computeFlags(type);
        }
    };

    private BlockDispatchCache() {}

    public static byte flagsFor(Class<?> blockClass) {
        if (blockClass == null) {
            return ALL_CUSTOM_FLAGS;
        }
        return CLASS_FLAGS.get(blockClass);
    }

    public static int tagEpoch() {
        return globalTagEpoch;
    }

    public static void onTagsBound() {
        int next = globalTagEpoch + 1;
        if (next <= 0 || (next & 0x4000_0000) != 0) {
            next = 1;
        }
        globalTagEpoch = next;
    }

    private static byte computeFlags(Class<?> blockClass) {
        if (blockClass == null || !BlockBehaviour.class.isAssignableFrom(blockClass)) {
            return ALL_CUSTOM_FLAGS;
        }
        try {
            byte flags = 0;
            if (overridesBelow(
                    blockClass,
                    BlockBehaviour.class,
                    "skipRendering",
                    BlockState.class,
                    BlockState.class,
                    Direction.class)) {
                flags |= FLAG_CUSTOM_SKIP_RENDERING;
            }
            if (overridesBelow(blockClass, BlockBehaviour.class, "getRenderShape", BlockState.class)) {
                flags |= FLAG_CUSTOM_RENDER_SHAPE;
                if (blockClass == AirBlock.class
                        || blockClass == LiquidBlock.class
                        || blockClass == BarrierBlock.class
                        || blockClass == LightBlock.class
                        || blockClass == StructureVoidBlock.class
                        || blockClass == BubbleColumnBlock.class) {
                    flags |= FLAG_RENDER_SHAPE_INVISIBLE;
                }
            }
            if (overridesBelow(
                    blockClass,
                    BlockBehaviour.class,
                    "getShadeBrightness",
                    BlockState.class,
                    BlockGetter.class,
                    BlockPos.class)) {
                flags |= FLAG_CUSTOM_SHADE_BRIGHTNESS;
            }
            if (declaresOnClassHierarchy(blockClass, "moreculling$usesCustomShouldDrawFace", BlockState.class)) {
                flags |= FLAG_CUSTOM_MC_USES_CUSTOM_DRAW;
            }
            if (overridesBelow(
                    blockClass, Block.class, "moreculling$cantCullAgainst", BlockState.class, Direction.class)) {
                flags |= FLAG_CUSTOM_MC_CANT_CULL_AGAINST;
            }
            if (overridesBelow(
                    blockClass,
                    Block.class,
                    "moreculling$shouldAttemptToCull",
                    BlockState.class,
                    Direction.class,
                    BlockGetter.class,
                    BlockPos.class)) {
                flags |= FLAG_CUSTOM_MC_SHOULD_ATTEMPT_CULL;
            }
            if (overridesBelow(
                    blockClass,
                    Block.class,
                    "moreculling$shouldAttemptToCullAgainst",
                    BlockState.class,
                    Direction.class,
                    BlockGetter.class,
                    BlockPos.class)) {
                flags |= FLAG_CUSTOM_MC_SHOULD_ATTEMPT_AGAINST;
            }
            return flags;
        } catch (Throwable ignored) {
            return ALL_CUSTOM_FLAGS;
        }
    }

    private static boolean overridesBelow(
            Class<?> startClass, Class<?> stopExclusive, String name, Class<?>... params) {
        for (Class<?> c = startClass; c != null && c != stopExclusive && c != Object.class; c = c.getSuperclass()) {
            if (hasDeclaredMethod(c, name, params)) {
                return true;
            }
        }
        return false;
    }

    private static boolean declaresOnClassHierarchy(Class<?> startClass, String name, Class<?>... params) {
        for (Class<?> c = startClass; c != null && c != Object.class; c = c.getSuperclass()) {
            if (hasDeclaredMethod(c, name, params)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasDeclaredMethod(Class<?> clazz, String name, Class<?>... params) {
        try {
            Method m = clazz.getDeclaredMethod(name, params);
            return !m.isBridge() && !m.isSynthetic();
        } catch (NoSuchMethodException ignored) {
            return false;
        }
    }
}
