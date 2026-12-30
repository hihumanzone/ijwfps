package com.ijwfps.engine.entity;

import com.ijwfps.registry.IjwfpsRuntime;

/**
 * Runtime feature flags for Milestone M5 entity CPU optimizations ({@code V5-RFC-013}).
 */
public final class EntityFastPathConfig {
    private static final boolean FAST_PATH_ENABLED = resolve("render.entity_pose_and_normal_fastpath");

    private EntityFastPathConfig() {}

    private static boolean resolve(String id) {
        var res = IjwfpsRuntime.resolution();
        return res == null || res.isFeatureEnabled(id);
    }

    public static boolean isEnabled() {
        return FAST_PATH_ENABLED;
    }
}
