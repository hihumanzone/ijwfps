package com.ijwfps.mixin.world;

import com.ijwfps.core.entity.IjwfpsEntityFlagBridge;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Eliminates duplicate virtual {@code level().isClientSide()} and {@code SynchedEntityData.get()}
 * lookups inside {@link LivingEntity#isCurrentlyGlowing()}.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityGlowingFastMixin {
    @Shadow
    public boolean hasEffect(Holder<MobEffect> effect) {
        return false;
    }

    /**
     * @author IJWFPS
     * @reason Short-circuit client entities to cached glowing bit via direct field checks.
     */
    @Overwrite
    public boolean isCurrentlyGlowing() {
        Entity self = (Entity) (Object) this;
        if (self.level.isClientSide) {
            return ((IjwfpsEntityFlagBridge) self).ijwfps$clientGlowingFlag();
        }
        return this.hasEffect(MobEffects.GLOWING) || self.hasGlowingTag;
    }
}
