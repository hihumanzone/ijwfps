package com.ijwfps.mixin.audio;

import com.mojang.blaze3d.audio.Channel;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.openal.AL10;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Eliminates {@code float[3]} array allocations in {@link Channel#setSelfPosition(Vec3)} via
 * {@link AL10#alSource3f} ({@code V3-F4}).
 */
@Mixin(Channel.class)
public abstract class ChannelFastMixin {
    @Shadow
    @Final
    private int source;

    /**
     * @author IJWFPS
     * @reason Avoids per-call float[3] allocation using AL10.alSource3f (V3-F4).
     */
    @Overwrite
    public void setSelfPosition(Vec3 position) {
        AL10.alSource3f(
            this.source,
            AL10.AL_POSITION,
            (float) position.x,
            (float) position.y,
            (float) position.z
        );
    }
}
