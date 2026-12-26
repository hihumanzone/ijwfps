package com.ijwfps.bridge.server;

/**
 * Bridge exposing whether a {@link net.minecraft.world.level.lighting.LightEngine} is currently
 * inside {@code runLightUpdates()} (RFC-028).
 */
public interface IjwfpsLightEngineState {
    boolean ijwfps$isInLightUpdate();
}
