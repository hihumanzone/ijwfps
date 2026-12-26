package com.ijwfps.registry;

/**
 * Holds the resolved startup feature state produced by {@link IjwfpsMixinPlugin} for concise
 * entrypoint reporting without introducing any runtime lookup overhead.
 */
public final class IjwfpsRuntime {
    private static volatile FeatureResolver.ResolutionResult resolution;

    private IjwfpsRuntime() {}

    static void setResolution(FeatureResolver.ResolutionResult result) {
        resolution = result;
    }

    public static FeatureResolver.ResolutionResult resolution() {
        return resolution;
    }
}
