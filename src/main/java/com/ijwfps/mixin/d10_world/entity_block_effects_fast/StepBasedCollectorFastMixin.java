package com.ijwfps.mixin.d10_world.entity_block_effects_fast;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.InsideBlockEffectType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Guards {@link InsideBlockEffectApplier.StepBasedCollector#flushStep()} and
 * {@link InsideBlockEffectApplier.StepBasedCollector#applyAndClear(Entity)} behind a single
 * pending-effects flag so normal ticks with zero inside-block effects skip all EnumMap/ArrayList
 * iterations and iterator allocations (RFC-024).
 */
@Mixin(InsideBlockEffectApplier.StepBasedCollector.class)
public abstract class StepBasedCollectorFastMixin {
    @Shadow
    @Final
    private List<Consumer<Entity>> finalEffects;

    @Shadow
    private int lastStep;

    @Unique
    private boolean ijwfps$hasStepEffects;

    @Inject(method = "apply", at = @At("HEAD"))
    private void ijwfps$markApply(InsideBlockEffectType type, CallbackInfo ci) {
        this.ijwfps$hasStepEffects = true;
    }

    @Inject(method = "runBefore", at = @At("HEAD"))
    private void ijwfps$markBefore(InsideBlockEffectType type, Consumer<Entity> effect, CallbackInfo ci) {
        this.ijwfps$hasStepEffects = true;
    }

    @Inject(method = "runAfter", at = @At("HEAD"))
    private void ijwfps$markAfter(InsideBlockEffectType type, Consumer<Entity> effect, CallbackInfo ci) {
        this.ijwfps$hasStepEffects = true;
    }

    @Inject(method = "flushStep", at = @At("HEAD"), cancellable = true)
    private void ijwfps$skipEmptyFlush(CallbackInfo ci) {
        if (!this.ijwfps$hasStepEffects) {
            ci.cancel();
            return;
        }
        this.ijwfps$hasStepEffects = false;
    }

    @Inject(method = "applyAndClear", at = @At("HEAD"), cancellable = true)
    private void ijwfps$skipEmptyApply(Entity entity, CallbackInfo ci) {
        if (!this.ijwfps$hasStepEffects && (this.finalEffects == null || this.finalEffects.isEmpty())) {
            this.lastStep = -1;
            ci.cancel();
        }
    }
}
