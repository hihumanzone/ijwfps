package com.ijwfps.mixin.d10_world.nearest_living_and_brain;

import com.ijwfps.bridge.server.IjwfpsBrainMemoryAccess;
import com.mojang.datafixers.kinds.Const;
import com.mojang.datafixers.kinds.IdF;
import com.mojang.datafixers.kinds.K1;
import com.mojang.datafixers.util.Unit;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.declarative.MemoryAccessor;
import net.minecraft.world.entity.ai.behavior.declarative.MemoryCondition;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemorySlot;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Bypasses {@link Brain#getMemoryInternal}'s {@link Optional#ofNullable} wrapper in
 * {@code BehaviorBuilder$PureMemory$1#tryTrigger} for {@link MemoryCondition.Present} and
 * {@link MemoryCondition.Absent} checks (RFC-026).
 */
@Mixin(targets = "net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder$PureMemory$1")
public abstract class BehaviorBuilderPureMemoryFastMixin<E extends LivingEntity, F extends K1, Value> {
    @Shadow
    @Final
    private MemoryCondition<F, Value> val$condition;

    @SuppressWarnings("unchecked")
    @Inject(
            method =
                    "tryTrigger(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;J)Lnet/minecraft/world/entity/ai/behavior/declarative/MemoryAccessor;",
            at = @At("HEAD"),
            cancellable = true)
    private void ijwfps$tryTriggerDirectSlot(
            ServerLevel level, E body, long gameTime, CallbackInfoReturnable<@Nullable MemoryAccessor<F, Value>> cir) {
        Brain<?> brain = body.getBrain();
        MemoryCondition<F, Value> cond = this.val$condition;
        MemoryModuleType<Value> memory = cond.memory();
        MemorySlot<Value> slot = ((IjwfpsBrainMemoryAccess) brain).ijwfps$getMemorySlot(memory);
        if (slot == null) {
            cir.setReturnValue(null);
            return;
        }
        Value val = slot.value();
        if (cond instanceof MemoryCondition.Present<?>) {
            if (val == null) {
                cir.setReturnValue(null);
            } else {
                cir.setReturnValue((MemoryAccessor<F, Value>) new MemoryAccessor<>(brain, memory, IdF.create(val)));
            }
            return;
        }
        if (cond instanceof MemoryCondition.Absent<?>) {
            if (val != null) {
                cir.setReturnValue(null);
            } else {
                cir.setReturnValue(
                        (MemoryAccessor<F, Value>) new MemoryAccessor<>(brain, memory, Const.create(Unit.INSTANCE)));
            }
            return;
        }
        cir.setReturnValue(cond.createAccessor(brain, Optional.ofNullable(val)));
    }
}
