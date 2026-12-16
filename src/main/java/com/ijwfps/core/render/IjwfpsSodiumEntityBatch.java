package com.ijwfps.core.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.caffeinemc.mods.sodium.client.render.immediate.model.ModelCuboid;

/**
 * Batch emission callback registered by {@code SodiumEntityRendererFastMixin} so
 * {@code SodiumModelPartCompileFastMixin} can emit every visible cuboid in a {@code ModelPart}
 * into a single reserved vertex buffer pointer without per-cube mixin or stack overhead.
 */
public final class IjwfpsSodiumEntityBatch {
    @FunctionalInterface
    public interface Emitter {
        void emitAll(
                long ptr,
                PoseStack.Pose pose,
                ModelCuboid[] cuboids,
                int count,
                int abgrColor,
                int overlay,
                int light);
    }

    private static volatile Emitter emitter;

    private IjwfpsSodiumEntityBatch() {}

    public static void register(Emitter instance) {
        emitter = instance;
    }

    public static Emitter emitter() {
        return emitter;
    }
}
