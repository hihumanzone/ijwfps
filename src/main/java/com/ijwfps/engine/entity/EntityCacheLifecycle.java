package com.ijwfps.engine.entity;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.jspecify.annotations.Nullable;

/**
 * Zero-dependency invalidation and per-frame epoch hub for Milestone M5 entity systems
 * ({@code V5-RFC-013}, {@code V5-RFC-015}).
 *
 * <p>Avoids importing Sodium or Vulkan classes from vanilla-compatible lifecycle mixins so
 * vanilla-only and OpenGL fallback modes never trigger {@code NoClassDefFoundError}.
 */
public final class EntityCacheLifecycle {
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    private static @Nullable Object lastFrameContext;
    private static int frameEpoch = 1;

    private EntityCacheLifecycle() {}

    public static void registerInvalidationListener(Runnable listener) {
        LISTENERS.add(listener);
    }

    /** Advances the monotonic per-frame epoch whenever a new {@code FeatureFrameContext} begins. */
    public static void syncFrame(@Nullable Object frameContext) {
        if (frameContext != null && frameContext != lastFrameContext) {
            lastFrameContext = frameContext;
            int next = frameEpoch + 1;
            frameEpoch = next == 0 ? 1 : next;
        }
    }

    public static int frameEpoch() {
        return frameEpoch;
    }

    public static void invalidateAll() {
        lastFrameContext = null;
        int next = frameEpoch + 1;
        frameEpoch = next == 0 ? 1 : next;
        ItemBoundingBoxCache.invalidateAll();
        for (Runnable r : LISTENERS) {
            try {
                r.run();
            } catch (Throwable ignored) {
            }
        }
    }
}
