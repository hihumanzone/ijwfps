package com.ijwfps.mixin.audio;

import java.util.List;
import java.util.stream.Stream;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Eliminates Stream pipeline creation inside {@code SoundEngine.tickInGameSound}.
 */
@Mixin(SoundEngine.class)
public abstract class SoundEngineMixin {
    @Shadow
    @Final
    private List<TickableSoundInstance> queuedTickableSounds;

    @Shadow
    public abstract SoundEngine.PlayResult play(SoundInstance sound);

    @Redirect(
            method = "tickInGameSound",
            at = @At(value = "INVOKE", target = "Ljava/util/List;stream()Ljava/util/stream/Stream;"))
    private Stream<TickableSoundInstance> ijwfps$drainQueuedTickableSoundsWithoutStream(
            List<TickableSoundInstance> list) {
        for (int i = 0, n = list.size(); i < n; i++) {
            TickableSoundInstance sound = list.get(i);
            if (sound.canPlaySound()) {
                this.play(sound);
            }
        }
        return Stream.empty();
    }
}
