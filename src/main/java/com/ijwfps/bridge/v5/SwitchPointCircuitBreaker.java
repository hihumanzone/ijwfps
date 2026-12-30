package com.ijwfps.bridge.v5;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.SwitchPoint;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Zero-overhead HotSpot {@link SwitchPoint}-backed circuit breaker for V5 fast paths.
 *
 * <p>When a guarded {@link MethodHandle} is stored in a {@code static final} field, HotSpot C2
 * folds the {@link SwitchPoint} check away completely until {@link #trip(String)} invalidates it
 * (causing a single one-time deoptimization to the fallback path).
 */
public final class SwitchPointCircuitBreaker {
    private static final MethodHandle TRUE_CONST = MethodHandles.constant(boolean.class, Boolean.TRUE);
    private static final MethodHandle FALSE_CONST = MethodHandles.constant(boolean.class, Boolean.FALSE);

    private final String featureId;
    private final SwitchPoint switchPoint;
    private final MethodHandle isEnabledHandle;
    private final AtomicBoolean tripped = new AtomicBoolean(false);
    private volatile String tripReason;

    public SwitchPointCircuitBreaker(String featureId) {
        this.featureId = Objects.requireNonNull(featureId, "featureId");
        this.switchPoint = new SwitchPoint();
        this.isEnabledHandle = this.switchPoint.guardWithTest(TRUE_CONST, FALSE_CONST);
    }

    public String featureId() {
        return featureId;
    }

    /** Returns a guarded {@code () -> boolean} handle that evaluates to {@code true} until tripped. */
    public MethodHandle isEnabledHandle() {
        return isEnabledHandle;
    }

    /** Wraps {@code fastPath} and {@code fallbackPath} with this breaker's {@link SwitchPoint}. */
    public MethodHandle guard(MethodHandle fastPath, MethodHandle fallbackPath) {
        Objects.requireNonNull(fastPath, "fastPath");
        Objects.requireNonNull(fallbackPath, "fallbackPath");
        return switchPoint.guardWithTest(fastPath, fallbackPath);
    }

    /**
     * Permanently trips the breaker, invalidating the {@link SwitchPoint} globally across all
     * threads. Returns {@code true} only on the first trip.
     */
    public boolean trip(String reason) {
        if (tripped.compareAndSet(false, true)) {
            this.tripReason = reason == null ? "unspecified" : reason;
            SwitchPoint.invalidateAll(new SwitchPoint[] {this.switchPoint});
            return true;
        }
        return false;
    }

    public boolean isTripped() {
        return tripped.get();
    }

    public String tripReason() {
        return tripReason;
    }

    public boolean isFastPathActive() {
        try {
            return (boolean) isEnabledHandle.invokeExact();
        } catch (Throwable t) {
            return false;
        }
    }
}
