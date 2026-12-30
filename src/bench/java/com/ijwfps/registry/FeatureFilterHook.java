package com.ijwfps.registry;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Build-time-only ablation filter compiled exclusively into {@code benchJar}.
 * Never packaged into release JARs built by {@code ./gradlew build}.
 *
 * <p>Supported JVM properties:
 * <ul>
 *   <li>{@code -Dijwfps.disable=id1,prefix.*} — disables matching features (and DAG dependents).</li>
 *   <li>{@code -Dijwfps.only=id1,prefix.*} — enables only matching features (plus their DAG check).</li>
 * </ul>
 */
final class FeatureFilterHook {
    private static final Logger LOGGER = LoggerFactory.getLogger("IJWFPS-Bench");
    private static final List<String> DISABLE_PATTERNS = parseList(System.getProperty("ijwfps.disable", ""));
    private static final List<String> ONLY_PATTERNS = parseList(System.getProperty("ijwfps.only", ""));

    static {
        if (!DISABLE_PATTERNS.isEmpty() || !ONLY_PATTERNS.isEmpty()) {
            LOGGER.info("IJWFPS benchJar ablation active (only={}, disable={})", ONLY_PATTERNS, DISABLE_PATTERNS);
        }
    }

    private FeatureFilterHook() {}

    static boolean isDisabledByHarness(String featureId, String domainCode) {
        if (!ONLY_PATTERNS.isEmpty() && !matchesAny(ONLY_PATTERNS, featureId, domainCode)) {
            return true;
        }
        return matchesAny(DISABLE_PATTERNS, featureId, domainCode);
    }

    private static boolean matchesAny(List<String> patterns, String featureId, String domainCode) {
        for (String p : patterns) {
            if ("*".equals(p)) {
                return true;
            }
            if (p.endsWith(".*")) {
                String prefix = p.substring(0, p.length() - 2);
                if (!prefix.isEmpty() && (featureId.startsWith(prefix + ".") || domainCode.equalsIgnoreCase(prefix))) {
                    return true;
                }
            } else if (p.equals(featureId)) {
                return true;
            }
        }
        return false;
    }

    private static List<String> parseList(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String tok : raw.split("[,;|]")) {
            String trimmed = tok.trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
        return List.copyOf(out);
    }
}
