package com.ijwfps.bridge.render;

import net.caffeinemc.mods.sodium.client.render.immediate.model.ModelCuboid;

/**
 * Exposes Sodium's {@code ModelCuboid} attached to {@code ModelPart.Cube}.
 */
public interface IjwfpsSodiumCubeAccess {
    ModelCuboid ijwfps$getSodiumCuboid();
}
