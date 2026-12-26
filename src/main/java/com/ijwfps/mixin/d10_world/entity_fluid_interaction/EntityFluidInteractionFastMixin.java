package com.ijwfps.mixin.d10_world.entity_fluid_interaction;

import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import net.minecraft.world.entity.EntityFluidInteraction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Eliminates {@code ArrayList$Itr} heap allocations across {@link EntityFluidInteraction} methods
 * for dry entities (empty {@code fluidTrackers}) using a non-destructive {@code @Redirect} to
 * {@link Collections#emptyIterator()} — zero {@code @Overwrite}s, zero {@code CallbackInfo}
 * allocation, and 100% vanilla behavior when trackers are present.
 */
@Mixin(EntityFluidInteraction.class)
public abstract class EntityFluidInteractionFastMixin {
    @Redirect(
            method = {
                "getOrCreateTrackerFor",
                "applyCurrentsTo",
                "getFluidPos",
                "getFluidHeight",
                "isInFluid(Lnet/minecraft/tags/TagKey;)Z",
                "isInFluid(Lnet/minecraft/resources/ResourceKey;)Z",
                "isInFluid()Z",
                "isEyeInFluid(Lnet/minecraft/tags/TagKey;)Z",
                "isEyeInFluid(Lnet/minecraft/resources/ResourceKey;)Z",
                "forEnteredFluids",
                "getFluidsToJumpIn",
                "getDrag",
                "getFallDistanceMultiplier"
            },
            at = @At(value = "INVOKE", target = "Ljava/util/List;iterator()Ljava/util/Iterator;"))
    private Iterator<?> ijwfps$emptyIteratorFastPath(List<?> list) {
        return list.isEmpty() ? Collections.emptyIterator() : list.iterator();
    }
}
