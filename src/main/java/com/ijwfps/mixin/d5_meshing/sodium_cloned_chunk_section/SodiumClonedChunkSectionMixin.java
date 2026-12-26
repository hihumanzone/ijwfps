package com.ijwfps.mixin.d5_meshing.sodium_cloned_chunk_section;

import com.ijwfps.bridge.chunk.IjwfpsPalettedContainerAccess;
import com.ijwfps.bridge.chunk.IjwfpsUniformContainer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.caffeinemc.mods.sodium.client.world.cloned.ClonedChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Replaces full {@code PalettedContainer.copy()} clones inside Sodium's {@link ClonedChunkSection}
 * with a lightweight immutable {@link IjwfpsUniformContainer} snapshot whenever the source
 * section currently contains only a single value (e.g., uniform air, stone, water, or biomes).
 */
@Mixin(value = ClonedChunkSection.class, remap = false)
public abstract class SodiumClonedChunkSectionMixin {
    @SuppressWarnings("unchecked")
    @WrapOperation(
            method = "<init>",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/caffeinemc/mods/sodium/client/world/PalettedContainerROExtension;clone(Lnet/minecraft/world/level/chunk/PalettedContainerRO;)Lnet/minecraft/world/level/chunk/PalettedContainerRO;"))
    private static <T> PalettedContainerRO<T> ijwfps$cloneUniformFast(
            PalettedContainerRO<T> container, Operation<PalettedContainerRO<T>> original) {
        if (container instanceof IjwfpsPalettedContainerAccess<?> access) {
            IjwfpsPalettedContainerAccess<T> typed = (IjwfpsPalettedContainerAccess<T>) access;
            T uniform = typed.ijwfps$tryGetSingleValue();
            if (uniform != null) {
                return new IjwfpsUniformContainer<>(uniform, typed.ijwfps$strategy());
            }
        }
        return original.call(container);
    }
}
