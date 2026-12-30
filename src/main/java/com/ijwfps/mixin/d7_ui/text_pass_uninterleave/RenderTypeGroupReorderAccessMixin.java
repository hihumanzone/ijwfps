package com.ijwfps.mixin.d7_ui.text_pass_uninterleave;

import com.ijwfps.bridge.v5.IjwfpsRenderGroupAccess;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Exposes {@code canReorder} on {@link RenderTypeFeatureRenderer.Group} ({@code V5-RFC-007}). */
@Mixin(RenderTypeFeatureRenderer.Group.class)
public abstract class RenderTypeGroupReorderAccessMixin implements IjwfpsRenderGroupAccess {
    @Shadow
    @Final
    private boolean canReorder;

    @Override
    public boolean ijwfps$canReorder() {
        return this.canReorder;
    }
}
