package com.ijwfps.mixin.audio;

import com.ijwfps.core.audio.IjwfpsChannelPoolAccess;
import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.Library;
import java.util.ArrayDeque;
import java.util.Set;
import net.minecraft.util.DevUtil;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Pools up to 16 stopped OpenAL {@link Channel} handles per {@code CountingChannelPool} instead
 * of calling {@code alDeleteSources}/{@code alGenSources} on every sound completion and playback
 * ({@code V3-F4}).
 */
@Mixin(Library.CountingChannelPool.class)
public abstract class LibraryChannelPoolMixin {
    @Unique
    private static final int MAX_IDLE_CHANNELS = 16;

    @Shadow
    @Final
    private int limit;

    @Shadow
    @Final
    private Set<Channel> activeChannels;

    @Unique
    private final ArrayDeque<Channel> ijwfps$idleChannels = new ArrayDeque<>(MAX_IDLE_CHANNELS);

    /**
     * @author IJWFPS
     * @reason Reuses pooled OpenAL channels cleanly while enforcing pool limit (V3-F4).
     */
    @Overwrite
    public @Nullable Channel acquire() {
        if (this.activeChannels.size() >= this.limit) {
            if (DevUtil.IS_RUNNING_IN_IDE) {
                Library.LOGGER.warn("Maximum sound pool size {} reached", this.limit);
            }
            return null;
        }
        Channel channel;
        synchronized (this.ijwfps$idleChannels) {
            channel = this.ijwfps$idleChannels.pollFirst();
        }
        if (channel == null) {
            channel = Channel.create();
        }
        if (channel != null) {
            this.activeChannels.add(channel);
        }
        return channel;
    }

    /**
     * @author IJWFPS
     * @reason Resets and retains stopped OpenAL channels up to budget instead of deleting native sources (V3-F4).
     */
    @Overwrite
    public boolean release(Channel channel) {
        if (!this.activeChannels.remove(channel)) {
            return false;
        }
        boolean pooled = false;
        synchronized (this.ijwfps$idleChannels) {
            if (this.ijwfps$idleChannels.size() < MAX_IDLE_CHANNELS
                && this.activeChannels.size() + this.ijwfps$idleChannels.size() < this.limit
                && ((IjwfpsChannelPoolAccess) (Object) channel).ijwfps$resetForReuse()) {
                this.ijwfps$idleChannels.addLast(channel);
                pooled = true;
            }
        }
        if (!pooled) {
            channel.destroy();
        }
        return true;
    }

    /**
     * @author IJWFPS
     * @reason Destroys both active and pooled idle OpenAL channels on shutdown/reload (V3-F4).
     */
    @Overwrite
    public void cleanup() {
        this.activeChannels.forEach(Channel::destroy);
        this.activeChannels.clear();
        synchronized (this.ijwfps$idleChannels) {
            Channel idle;
            while ((idle = this.ijwfps$idleChannels.pollFirst()) != null) {
                idle.destroy();
            }
        }
    }
}
