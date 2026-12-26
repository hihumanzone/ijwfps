package com.ijwfps.mixin.d5_meshing.blockstate_dispatch_cache;

import com.ijwfps.core.chunk.BlockDispatchCache;
import java.util.Collection;
import net.minecraft.core.Holder;
import net.minecraft.tags.TagKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Bumps {@link BlockDispatchCache} tag epoch whenever registry tags are bound or reloaded so cached
 * {@code #moreculling:dont_cull} bits immediately reflect datapack tag changes.
 */
@Mixin(Holder.Reference.class)
public abstract class HolderReferenceTagEpochMixin<T> {
    @Inject(method = "bindTags", at = @At("RETURN"))
    private void ijwfps$bumpTagEpoch(Collection<TagKey<T>> tags, CallbackInfo ci) {
        BlockDispatchCache.onTagsBound();
    }
}
