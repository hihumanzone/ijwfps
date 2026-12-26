package com.ijwfps.mixin.d7_ui.item_render_state_pool;

import com.ijwfps.core.collections.SafeListKeyMap;
import net.minecraft.client.gui.render.DynamicAtlasAllocator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Snapshots mutable {@link java.util.List} keys ONLY on cache miss inside
 * {@link DynamicAtlasAllocator#getOrAllocate}, keeping 99.9% cache-hit lookups zero-allocation
 * while preventing key corruption when pooled {@code TrackingItemStackRenderState} lists are
 * cleared at end-of-frame.
 */
@Mixin(DynamicAtlasAllocator.class)
public abstract class DynamicAtlasAllocatorKeyCopyMixin {
    @ModifyArg(
            method = "getOrAllocate",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"),
            index = 0)
    private Object ijwfps$snapshotKeyOnMiss(Object key) {
        return SafeListKeyMap.snapshotKeyIfList(key);
    }
}
