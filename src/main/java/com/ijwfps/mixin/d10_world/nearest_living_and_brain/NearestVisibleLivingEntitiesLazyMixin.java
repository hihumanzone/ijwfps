package com.ijwfps.mixin.d10_world.nearest_living_and_brain;

import com.ijwfps.core.server.IjwfpsLazyLineOfSightPredicate;
import it.unimi.dsi.fastutil.objects.Object2BooleanOpenHashMap;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces eager {@link Object2BooleanOpenHashMap} allocation in
 * {@link NearestVisibleLivingEntities} constructor with a lazy {@link IjwfpsLazyLineOfSightPredicate}
 * (RFC-026).
 */
@Mixin(NearestVisibleLivingEntities.class)
public abstract class NearestVisibleLivingEntitiesLazyMixin {
    @Unique
    private static final Object2BooleanOpenHashMap<LivingEntity> IJWFPS_DUMMY_MAP = new Object2BooleanOpenHashMap<>(0);

    @Shadow
    @Final
    @Mutable
    private Predicate<LivingEntity> lineOfSightTest;

    @Redirect(
            method =
                    "<init>(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/List;)V",
            at = @At(value = "NEW", target = "(I)Lit/unimi/dsi/fastutil/objects/Object2BooleanOpenHashMap;"))
    private Object2BooleanOpenHashMap<LivingEntity> ijwfps$skipEagerLosMap(int expectedSize) {
        return IJWFPS_DUMMY_MAP;
    }

    @Inject(
            method =
                    "<init>(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/List;)V",
            at = @At("RETURN"))
    private void ijwfps$installLazyLosPredicate(
            ServerLevel level, LivingEntity body, List<LivingEntity> nearbyEntities, CallbackInfo ci) {
        this.lineOfSightTest = new IjwfpsLazyLineOfSightPredicate(level, body, nearbyEntities.size());
    }
}
