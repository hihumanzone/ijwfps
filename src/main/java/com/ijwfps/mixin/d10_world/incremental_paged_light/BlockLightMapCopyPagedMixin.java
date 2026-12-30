package com.ijwfps.mixin.d10_world.incremental_paged_light;

import com.ijwfps.bridge.v5.IjwfpsPagedLightMapAccess;
import com.ijwfps.bridge.v5.PagedLightSentinel;
import com.ijwfps.core.v5.PagedCowLongMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.DataLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces {@code Long2ObjectOpenHashMap.clone()} in {@code BlockDataLayerStorageMap.copy()} with
 * an {@code O(1)} {@link PagedCowLongMap#snapshot()} publication ({@code V5-RFC-003}).
 */
@Mixin(targets = "net.minecraft.world.level.lighting.BlockLightSectionStorage$BlockDataLayerStorageMap")
public abstract class BlockLightMapCopyPagedMixin {
    @Redirect(
            method = "copy()Lnet/minecraft/world/level/lighting/BlockLightSectionStorage$BlockDataLayerStorageMap;",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lit/unimi/dsi/fastutil/longs/Long2ObjectOpenHashMap;clone()Lit/unimi/dsi/fastutil/longs/Long2ObjectOpenHashMap;"))
    private Long2ObjectOpenHashMap<DataLayer> ijwfps$skipBlockMapClone(Long2ObjectOpenHashMap<DataLayer> map) {
        if (this instanceof IjwfpsPagedLightMapAccess access && access.ijwfps$isPagedActive()) {
            return PagedLightSentinel.EMPTY_SNAPSHOT_MAP;
        }
        return map.clone();
    }

    @Inject(
            method = "copy()Lnet/minecraft/world/level/lighting/BlockLightSectionStorage$BlockDataLayerStorageMap;",
            at = @At("RETURN"))
    private void ijwfps$attachBlockPagedSnapshot(CallbackInfoReturnable<Object> cir) {
        if (this instanceof IjwfpsPagedLightMapAccess src
                && src.ijwfps$isPagedActive()
                && cir.getReturnValue() instanceof IjwfpsPagedLightMapAccess dst) {
            PagedCowLongMap<DataLayer> paged = src.ijwfps$pagedMap();
            if (paged != null) {
                dst.ijwfps$installPagedSnapshot(paged.snapshot());
            }
        }
    }
}
