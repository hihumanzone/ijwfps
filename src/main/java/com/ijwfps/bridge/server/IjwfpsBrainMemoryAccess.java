package com.ijwfps.bridge.server;

import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemorySlot;
import org.jspecify.annotations.Nullable;

/**
 * Bridge exposing direct {@link MemorySlot} lookup on {@link net.minecraft.world.entity.ai.Brain}
 * without wrapping in {@link java.util.Optional} (RFC-026).
 */
public interface IjwfpsBrainMemoryAccess {
    <T> @Nullable MemorySlot<T> ijwfps$getMemorySlot(MemoryModuleType<T> type);
}
