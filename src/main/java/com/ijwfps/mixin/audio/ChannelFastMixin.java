package com.ijwfps.mixin.audio;

import com.ijwfps.core.audio.IjwfpsChannelPoolAccess;
import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.OpenAlUtil;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.lwjgl.openal.AL10;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Eliminates {@code float[3]} array allocations in {@link Channel#setSelfPosition(Vec3)} via
 * {@link AL10#alSource3f} and implements full OpenAL source state reset for channel pooling
 * ({@code V3-F4}).
 */
@Mixin(Channel.class)
public abstract class ChannelFastMixin implements IjwfpsChannelPoolAccess {
    @Shadow
    @Final
    private static Logger LOGGER;

    @Shadow
    @Final
    private int source;

    @Shadow
    @Final
    private AtomicBoolean initialized;

    @Shadow
    private int streamingBufferSize;

    @Shadow
    private @Nullable AudioStream stream;

    @Shadow
    protected abstract int removeProcessedBuffers();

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

    @Override
    public boolean ijwfps$resetForReuse() {
        if (!this.initialized.get()) {
            return false;
        }
        AL10.alSourceStop(this.source);
        if (OpenAlUtil.checkALError("Stop")) {
            return false;
        }
        if (this.stream != null) {
            try {
                this.stream.close();
            } catch (IOException ex) {
                LOGGER.error("Failed to close audio stream", ex);
            }
            this.removeProcessedBuffers();
            this.stream = null;
        }
        // Detach any bound buffer and reset every mutable AL source parameter to defaults.
        AL10.alSourcei(this.source, AL10.AL_BUFFER, 0);
        AL10.alSourcei(this.source, AL10.AL_LOOPING, AL10.AL_FALSE);
        AL10.alSourcei(this.source, AL10.AL_SOURCE_RELATIVE, AL10.AL_FALSE);
        AL10.alSourcef(this.source, AL10.AL_GAIN, 1.0F);
        AL10.alSourcef(this.source, AL10.AL_PITCH, 1.0F);
        AL10.alSourcef(this.source, AL10.AL_REFERENCE_DISTANCE, 1.0F);
        AL10.alSourcef(this.source, AL10.AL_ROLLOFF_FACTOR, 1.0F);
        AL10.alSourcef(this.source, AL10.AL_MAX_DISTANCE, Float.MAX_VALUE);
        AL10.alSource3f(this.source, AL10.AL_POSITION, 0.0F, 0.0F, 0.0F);
        this.streamingBufferSize = 16384;
        return !OpenAlUtil.checkALError("Reset channel");
    }
}
