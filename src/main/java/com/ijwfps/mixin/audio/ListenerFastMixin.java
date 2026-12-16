package com.ijwfps.mixin.audio;

import com.mojang.blaze3d.audio.Listener;
import com.mojang.blaze3d.audio.ListenerTransform;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.openal.AL10;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Reuses a persistent {@code float[6]} orientation buffer in {@link Listener#update()} to avoid
 * per-frame float array allocations ({@code V3-F4}).
 */
@Mixin(Listener.class)
public abstract class ListenerFastMixin {
    @Shadow
    private ListenerTransform transform;

    @Unique
    private final float[] ijwfps$orientation = new float[6];

    /**
     * @author IJWFPS
     * @reason Reuses scratch float[6] orientation array across audio updates (V3-F4).
     */
    @Overwrite
    public void update() {
        Vec3 pos = this.transform.position();
        Vec3 forward = this.transform.forward();
        Vec3 up = this.transform.up();
        AL10.alListener3f(AL10.AL_POSITION, (float) pos.x, (float) pos.y, (float) pos.z);
        float[] orient = this.ijwfps$orientation;
        orient[0] = (float) forward.x;
        orient[1] = (float) forward.y;
        orient[2] = (float) forward.z;
        orient[3] = (float) up.x();
        orient[4] = (float) up.y();
        orient[5] = (float) up.z();
        AL10.alListenerfv(AL10.AL_ORIENTATION, orient);
    }
}
