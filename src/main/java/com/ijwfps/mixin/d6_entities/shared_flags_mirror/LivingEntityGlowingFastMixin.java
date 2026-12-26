package com.ijwfps.mixin.d6_entities.shared_flags_mirror;

import com.ijwfps.bridge.entity.EntitySharedFlagsAccess;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Eliminates double {@code level().isClientSide()} checks, {@code SynchedEntityData} lookup, and
 * empty-map {@code HashMap.containsKey(MobEffects.GLOWING)} checks in
 * {@link LivingEntity#isCurrentlyGlowing()}.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityGlowingFastMixin extends Entity {
    @Shadow
    @Final
    private Map<Holder<MobEffect>, MobEffectInstance> activeEffects;

    protected LivingEntityGlowingFastMixin(EntityType<?> entityType, Level level) {
        super(entityType, level);
    }

    @WrapMethod(method = "isCurrentlyGlowing")
    private boolean ijwfps$isCurrentlyGlowingFast(Operation<Boolean> original) {
        if (this.level().isClientSide()) {
            return (((EntitySharedFlagsAccess) this).ijwfps$sharedFlags() & (1 << FLAG_GLOWING)) != 0;
        }
        return (!this.activeEffects.isEmpty() && this.activeEffects.containsKey(MobEffects.GLOWING))
                || super.isCurrentlyGlowing();
    }
}
