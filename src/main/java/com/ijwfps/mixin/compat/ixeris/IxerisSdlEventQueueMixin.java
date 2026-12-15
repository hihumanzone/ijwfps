package com.ijwfps.mixin.compat.ixeris;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentLinkedQueue;
import me.decce.ixeris.core.Ixeris;
import me.decce.ixeris.core.sdl.SdlEventQueue;
import me.decce.ixeris.core.sdl.state_caching.SdlStateCache;
import me.decce.ixeris.core.threading.RenderThreadDispatcher;
import me.decce.ixeris.core.util.MemoryHelper;
import org.lwjgl.sdl.SDLEvents;
import org.lwjgl.sdl.SDL_Event;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Eliminates Ixeris's per-frame {@code SDL_Event.malloc()/free()} churn (~1.9 GB / 15s) by probing
 * into a reusable scratch struct and pooling event nodes across poll/read cycles, and skips
 * {@code ConcurrentLinkedQueue.addAll(polled)} ({@code ArrayList$Itr}) on empty/single-event frames.
 */
@Mixin(value = SdlEventQueue.class, remap = false)
public abstract class IxerisSdlEventQueueMixin {
    @Unique
    private static final int MAX_POOLED_EVENTS = 64;

    @Shadow
    @Final
    private ConcurrentLinkedQueue<SDL_Event> events;

    @Shadow
    @Final
    private ArrayList<SDL_Event> polled;

    @Unique
    private final SDL_Event ijwfps$probeEvent = SDL_Event.malloc();

    @Unique
    private final ConcurrentLinkedQueue<SDL_Event> ijwfps$freeEvents = new ConcurrentLinkedQueue<>();

    /**
     * @author IJWFPS
     * @reason Probes SDL events into a persistent native scratch struct and reuses pooled event buffers on non-empty polls.
     */
    @Overwrite
    public boolean pollEvent() {
        SDL_Event probe = this.ijwfps$probeEvent;
        if (!SDLEvents.SDL_PollEvent(probe)) {
            return false;
        }
        SDL_Event event = this.ijwfps$freeEvents.poll();
        if (event == null) {
            event = SDL_Event.malloc();
        }
        MemoryUtil.memCopy(probe.address(), event.address(), SDL_Event.SIZEOF);
        switch (event.type()) {
            case 518, 522, 523 -> Ixeris.forceReconfigureSwapchain = true;
            case 770 -> {
                ByteBuffer originalText = event.edit().text();
                if (originalText != null) {
                    event.edit().text(MemoryHelper.copyString(originalText));
                }
            }
            case 771 -> {
                ByteBuffer originalText = event.text().text();
                if (originalText != null) {
                    event.text().text(MemoryHelper.copyString(originalText));
                }
            }
            case 4096, 4097 -> {
                ByteBuffer originalData = event.drop().data();
                if (originalData != null) {
                    event.drop().data(MemoryHelper.copyString(originalData));
                }
                ByteBuffer originalSource = event.drop().source();
                if (originalSource != null) {
                    event.drop().source(MemoryHelper.copyString(originalSource));
                }
            }
        }
        this.polled.add(event);
        return true;
    }

    /**
     * @author IJWFPS
     * @reason Skips addAll()/ArrayList$Itr allocation on empty frames and single-event frames.
     */
    @Overwrite
    public void flush() {
        SdlStateCache.refreshWindowFlags();
        int count = this.polled.size();
        if (count == 0) {
            return;
        }
        if (count == 1) {
            this.events.offer(this.polled.get(0));
            this.polled.clear();
            return;
        }
        this.events.addAll(this.polled);
        this.polled.clear();
    }

    /**
     * @author IJWFPS
     * @reason Recycles drained SDL_Event structs back to a bounded pool instead of freeing native memory every frame.
     */
    @Overwrite
    public boolean readEvent(long eventAddr) {
        SDL_Event ret = this.events.poll();
        if (ret == null) {
            return false;
        }
        MemoryUtil.memCopy(ret.address(), eventAddr, SDL_Event.SIZEOF);
        switch (ret.type()) {
            case 770 -> ijwfps$freeLaterIfNonNull(ret.edit().text());
            case 771 -> ijwfps$freeLaterIfNonNull(ret.text().text());
            case 4096, 4097 -> {
                ijwfps$freeLaterIfNonNull(ret.drop().data());
                ijwfps$freeLaterIfNonNull(ret.drop().source());
            }
        }
        if (this.ijwfps$freeEvents.size() < MAX_POOLED_EVENTS) {
            this.ijwfps$freeEvents.offer(ret);
        } else {
            ret.free();
        }
        return true;
    }

    @Unique
    private static void ijwfps$freeLaterIfNonNull(ByteBuffer buffer) {
        if (buffer != null) {
            RenderThreadDispatcher.runLater(() -> MemoryUtil.memFree(buffer));
        }
    }
}
