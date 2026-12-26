package com.ijwfps.mixin.d10_world.nearest_living_and_brain;

import com.ijwfps.bridge.server.IjwfpsBrainMemoryAccess;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemorySlot;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Exposes {@link Brain#getMemorySlotIfPresent} so {@link BehaviorBuilderPureMemoryFastMixin} can
 * test {@link MemorySlot#value()} directly without allocating {@link java.util.Optional} (RFC-026).
 */
@Mixin(Brain.class)
public abstract class BrainMemorySlotAccessMixin implements IjwfpsBrainMemoryAccess {
    @Shadow
    private @Nullable <T> MemorySlot<T> getMemorySlotIfPresent(MemoryModuleType<T> type) {
        throw new AssertionError();
    }

    @Override
    public <T> @Nullable MemorySlot<T> ijwfps$getMemorySlot(MemoryModuleType<T> type) {
        return this.getMemorySlotIfPresent(type);
    }
}
