package com.ijwfps.mixin.d10_world.nearest_item_min_scan;

import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.sensing.NearestItemSensor;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces {@code List.sort(Comparator.comparingDouble) + Stream.filter(...).findFirst()} in
 * {@link NearestItemSensor#doTick(ServerLevel, Mob)} with a single-pass O(N) minimum-distance scan
 * that prunes items farther than {@code bestDistSq} (initially {@code 1024.0}) before calling
 * {@link Mob#wantsToPickUp} and {@link Mob#hasLineOfSight} (RFC-022).
 *
 * <p>Preserves exact vanilla tie-breaking: uses strict {@code distSq < bestDistSq} in section
 * visitation order, matching stable {@code TimSort} + {@code findFirst()}.
 */
@Mixin(NearestItemSensor.class)
public abstract class NearestItemSensorFastMixin {
    @Unique
    private static final double IJWFPS_MAX_DIST_SQ = 32.0 * 32.0;

    @Inject(
            method = "doTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Mob;)V",
            at = @At("HEAD"),
            cancellable = true)
    private void ijwfps$doTickSinglePass(ServerLevel level, Mob body, CallbackInfo ci) {
        Brain<?> brain = body.getBrain();
        List<ItemEntity> items = level.getEntitiesOfClass(
                ItemEntity.class, body.getBoundingBox().inflate(32.0, 16.0, 32.0), item -> true);
        int size = items.size();
        if (size == 0) {
            brain.setMemory(MemoryModuleType.NEAREST_VISIBLE_WANTED_ITEM, Optional.empty());
            ci.cancel();
            return;
        }
        Vec3 bodyPos = body.position();
        double bx = bodyPos.x;
        double by = bodyPos.y;
        double bz = bodyPos.z;
        ItemEntity best = null;
        double bestDistSq = IJWFPS_MAX_DIST_SQ;
        for (int i = 0; i < size; i++) {
            ItemEntity item = items.get(i);
            Vec3 itemPos = item.position();
            double dx = bx - itemPos.x;
            double dy = by - itemPos.y;
            double dz = bz - itemPos.z;
            double distSq = dx * dx + dy * dy + dz * dz;
            if (!(distSq < bestDistSq)) {
                continue;
            }
            if (body.wantsToPickUp(level, item.getItem()) && body.hasLineOfSight(item)) {
                best = item;
                bestDistSq = distSq;
            }
        }
        brain.setMemory(MemoryModuleType.NEAREST_VISIBLE_WANTED_ITEM, Optional.ofNullable(best));
        ci.cancel();
    }
}
