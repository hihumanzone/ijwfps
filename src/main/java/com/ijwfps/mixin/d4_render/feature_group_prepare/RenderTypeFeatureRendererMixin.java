package com.ijwfps.mixin.d4_render.feature_group_prepare;

import com.ijwfps.core.collections.SingleItemIterator;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Fixes the vanilla O(N^2) loop inside {@code RenderTypeFeatureRenderer.prepareGroup} that re-requested
 * index counts for every previously prepared group each time a new group was added.
 */
@Mixin(RenderTypeFeatureRenderer.class)
public abstract class RenderTypeFeatureRendererMixin {
    @Unique
    private SingleItemIterator<Object> ijwfps$singleGroupIterator;

    @Redirect(
            method = "prepareGroup",
            at = @At(value = "INVOKE", target = "Ljava/util/List;iterator()Ljava/util/Iterator;", ordinal = 0))
    private Iterator<?> ijwfps$iterateNewestGroupOnly(List<?> groups) {
        int size = groups.size();
        if (size == 0) {
            return groups.iterator();
        }
        if (this.ijwfps$singleGroupIterator == null) {
            this.ijwfps$singleGroupIterator = new SingleItemIterator<>();
        }
        return this.ijwfps$singleGroupIterator.reset(groups.get(size - 1));
    }
}
