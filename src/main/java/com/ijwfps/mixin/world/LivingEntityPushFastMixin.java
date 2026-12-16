package com.ijwfps.mixin.world;

import java.util.List;
import java.util.RandomAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Eliminates {@code ArrayList.iterator()} allocations in {@link LivingEntity#pushEntities()}
 * when the level returns a {@link RandomAccess} entity list ({@code V3-E5}).
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityPushFastMixin extends Entity {
    protected LivingEntityPushFastMixin(EntityType<?> entityType, Level level) {
        super(entityType, level);
    }

    @Shadow
    protected abstract void doPush(Entity entity);

    /**
     * @author IJWFPS
     * @reason Indexed loops eliminate per-mob iterator allocations during push checks (V3-E5).
     */
    @Overwrite
    protected void pushEntities() {
        List<Entity> pushable = this.level().getPushableEntities(this, this.getBoundingBox());
        if (pushable.isEmpty()) {
            return;
        }
        int count = pushable.size();
        boolean randomAccess = pushable instanceof RandomAccess;

        if (this.level() instanceof ServerLevel serverLevel) {
            int maxCramming = serverLevel.getGameRules().get(GameRules.MAX_ENTITY_CRAMMING);
            if (maxCramming > 0 && count > maxCramming - 1 && this.random.nextInt(4) == 0) {
                int nonPassengers = 0;
                if (randomAccess) {
                    for (int i = 0; i < count; i++) {
                        if (!pushable.get(i).isPassenger()) {
                            nonPassengers++;
                        }
                    }
                } else {
                    for (Entity entity : pushable) {
                        if (!entity.isPassenger()) {
                            nonPassengers++;
                        }
                    }
                }
                if (nonPassengers > maxCramming - 1) {
                    this.hurtServer(serverLevel, this.damageSources().cramming(), 6.0F);
                }
            }
        }

        if (randomAccess) {
            for (int i = 0; i < count; i++) {
                this.doPush(pushable.get(i));
            }
        } else {
            for (Entity entity : pushable) {
                this.doPush(entity);
            }
        }
    }
}
