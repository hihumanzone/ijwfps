package com.ijwfps.mixin.d7_ui.item_render_state_pool;

import com.ijwfps.core.render.IjwfpsRenderFrameArena;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Acquires {@link TrackingItemStackRenderState} from the bounded Render-thread frame arena
 * inside {@code GuiGraphicsExtractor.item(...)}, eliminating per-slot per-frame
 * {@code ItemStackRenderState}/{@code LayerRenderState}/{@code Matrix4f} allocations.
 */
@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiGraphicsExtractorItemPoolMixin {
    @Redirect(
            method =
                    "item(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;III)V",
            at = @At(value = "NEW", target = "()Lnet/minecraft/client/renderer/item/TrackingItemStackRenderState;"))
    private TrackingItemStackRenderState ijwfps$acquirePooledItemState() {
        return IjwfpsRenderFrameArena.acquireTrackingItemState();
    }
}
