package com.ijwfps.mixin.d7_ui.item_render_state_pool;

import com.ijwfps.bridge.render.TrackingItemStatePoolAccess;
import java.util.List;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Exposes full reset (both layer states and {@code modelIdentityElements}) on pooled
 * {@link TrackingItemStackRenderState} instances.
 */
@Mixin(TrackingItemStackRenderState.class)
public abstract class TrackingItemStackRenderStateMixin extends ItemStackRenderState
        implements TrackingItemStatePoolAccess {
    @Shadow
    @Final
    private List<Object> modelIdentityElements;

    @Override
    public void ijwfps$resetPooled() {
        this.clear();
        this.modelIdentityElements.clear();
    }
}
