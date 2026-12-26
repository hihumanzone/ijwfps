package com.ijwfps.mixin.d7_ui.item_render_state_pool;

import com.ijwfps.core.collections.SafeListKeyMap;
import java.util.Map;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.pip.OversizedItemRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces {@code GuiRenderer.oversizedItemRenderers} with a {@link SafeListKeyMap} that snapshots
 * mutable {@link java.util.List} keys on cache miss only, protecting oversized item renderers from
 * pooled {@code TrackingItemStackRenderState} resets without targeting synthetic lambda names.
 */
@Mixin(GuiRenderer.class)
public abstract class GuiRendererOversizedKeyCopyMixin {
    @Shadow
    @Final
    @Mutable
    private Map<Object, OversizedItemRenderer> oversizedItemRenderers;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ijwfps$wrapOversizedMap(CallbackInfo ci) {
        this.oversizedItemRenderers = new SafeListKeyMap<>();
    }
}
