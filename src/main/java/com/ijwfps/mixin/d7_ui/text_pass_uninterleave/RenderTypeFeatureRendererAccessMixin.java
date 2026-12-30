package com.ijwfps.mixin.d7_ui.text_pass_uninterleave;

import com.ijwfps.bridge.v5.IjwfpsRenderGroupAccess;
import com.ijwfps.bridge.v5.IjwfpsRenderTypeRendererAccess;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Exposes whether the active {@link RenderTypeFeatureRenderer.Group} permits draw reordering
 * ({@code V5-RFC-007}).
 */
@Mixin(RenderTypeFeatureRenderer.class)
public abstract class RenderTypeFeatureRendererAccessMixin implements IjwfpsRenderTypeRendererAccess {
    @Shadow
    private RenderTypeFeatureRenderer.@Nullable Group currentGroup;

    @Override
    public boolean ijwfps$isCurrentGroupReorderable() {
        return this.currentGroup instanceof IjwfpsRenderGroupAccess acc && acc.ijwfps$canReorder();
    }
}
