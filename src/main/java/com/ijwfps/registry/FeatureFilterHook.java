package com.ijwfps.registry;

/**
 * Production no-op feature filter hook.
 *
 * <p>Release builds compile ONLY this constant-false implementation (zero system-property reads,
 * zero test toggles). The {@code benchJar} Gradle task substitutes {@code src/bench}'s
 * ablation implementation at packaging time for automated ON/OFF benchmarking.
 */
final class FeatureFilterHook {
    private FeatureFilterHook() {}

    static boolean isDisabledByHarness(String featureId, String domainCode) {
        return false;
    }
}
