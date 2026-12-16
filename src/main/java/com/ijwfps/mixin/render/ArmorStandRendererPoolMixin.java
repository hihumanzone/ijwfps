package com.ijwfps.mixin.render;

import com.ijwfps.core.render.IjwfpsRenderFrameArena;
import net.minecraft.client.renderer.entity.ArmorStandRenderer;
import net.minecraft.client.renderer.entity.state.ArmorStandRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * Reuses reset {@link ArmorStandRenderState} instances from {@link IjwfpsRenderFrameArena} during
 * active render frames ({@code V3-B3}).
 */
@Mixin(ArmorStandRenderer.class)
public abstract class ArmorStandRendererPoolMixin {
    /**
     * @author IJWFPS
     * @reason Acquire reset pooled ArmorStandRenderState within renderFrame scope.
     */
    @Overwrite
    public ArmorStandRenderState createRenderState() {
        return IjwfpsRenderFrameArena.acquireArmorStandState();
    }
}
