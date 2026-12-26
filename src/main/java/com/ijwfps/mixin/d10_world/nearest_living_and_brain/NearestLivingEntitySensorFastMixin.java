package com.ijwfps.mixin.d10_world.nearest_living_and_brain;

import com.ijwfps.core.server.EntityDistanceSort;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities;
import net.minecraft.world.entity.ai.sensing.NearestLivingEntitySensor;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces {@code List.sort(Comparator.comparingDouble(entity::distanceToSqr))} in
 * {@link NearestLivingEntitySensor#doTick} with {@link EntityDistanceSort#sortByDistance}
 * (RFC-026).
 */
@Mixin(NearestLivingEntitySensor.class)
public abstract class NearestLivingEntitySensorFastMixin<T extends LivingEntity> {
    @Inject(
            method = "doTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;)V",
            at = @At("HEAD"),
            cancellable = true)
    private void ijwfps$doTickSchwartzianSort(ServerLevel level, T entity, CallbackInfo ci) {
        double followRange = entity.getAttributeValue(Attributes.FOLLOW_RANGE);
        AABB box = entity.getBoundingBox().inflate(followRange, followRange, followRange);
        List<LivingEntity> entities =
                level.getEntitiesOfClass(LivingEntity.class, box, other -> other != entity && other.isAlive());
        EntityDistanceSort.sortByDistance(entities, entity);
        Brain<?> brain = entity.getBrain();
        brain.setMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES, entities);
        brain.setMemory(
                MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES,
                new NearestVisibleLivingEntities(level, entity, entities));
        ci.cancel();
    }
}
