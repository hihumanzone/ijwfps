package com.ijwfps.mixin.d4_render.direct_buffer_access;

import com.ijwfps.bridge.render.QuadParticleStorageAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Pure read-only bridge exposing direct primitive array views on
 * {@code QuadParticleRenderState$Storage} for {@code compat.sodium.quad_particle_batch}.
 */
@Mixin(targets = "net.minecraft.client.renderer.state.level.QuadParticleRenderState$Storage")
public abstract class QuadParticleStorageAccessMixin implements QuadParticleStorageAccess {
    @Shadow
    private float[] floatValues;

    @Shadow
    private int[] intValues;

    @Shadow
    private int currentParticleIndex;

    @Override
    public float[] ijwfps$floatValues() {
        return this.floatValues;
    }

    @Override
    public int[] ijwfps$intValues() {
        return this.intValues;
    }

    @Override
    public int ijwfps$count() {
        return this.currentParticleIndex;
    }
}
