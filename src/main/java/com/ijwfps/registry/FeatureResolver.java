package com.ijwfps.registry;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;

/**
 * Deterministic DAG feature resolver enforcing V4 Section 8.2/8.3 rules:
 * <ol>
 *   <li>Hard mod presence ({@code requiresMods}), conflicts ({@code conflictsWith}), and verified
 *       version ranges ({@code supportedModRanges}) — cannot be force-enabled by overrides.</li>
 *   <li>External {@code custom."ijwfps:overrides"} ({@code false} always wins).</li>
 *   <li>Build-time harness filter (constant {@code false} in release builds; active in {@code benchJar}).</li>
 *   <li>Transitive DAG dependency cascade ({@code dependsOn}).</li>
 * </ol>
 */
public final class FeatureResolver {
    public static final String MIXIN_PACKAGE_PREFIX = "com.ijwfps.mixin.";

    private FeatureResolver() {}

    public record ResolutionResult(
            Set<String> enabledFeatures,
            Map<String, String> disabledReasons,
            Map<String, String> mixinToFeature,
            List<String> warnings,
            List<String> overrideLogs) {

        public ResolutionResult {
            enabledFeatures = Collections.unmodifiableSet(new LinkedHashSet<>(enabledFeatures));
            disabledReasons = Collections.unmodifiableMap(new LinkedHashMap<>(disabledReasons));
            mixinToFeature = Collections.unmodifiableMap(new HashMap<>(mixinToFeature));
            warnings = List.copyOf(warnings);
            overrideLogs = List.copyOf(overrideLogs);
        }

        public boolean isFeatureEnabled(String featureId) {
            return this.enabledFeatures.contains(featureId);
        }

        public boolean isMixinEnabled(String mixinClassName) {
            String rel = mixinClassName.startsWith(MIXIN_PACKAGE_PREFIX)
                    ? mixinClassName.substring(MIXIN_PACKAGE_PREFIX.length())
                    : mixinClassName;
            String featureId = this.mixinToFeature.get(rel);
            if (featureId == null) {
                return false;
            }
            return this.enabledFeatures.contains(featureId);
        }
    }

    /**
     * Validates structural invariants of a feature catalog: unique IDs, unique mixins, valid
     * {@code dependsOn} targets, and zero cycles.
     */
    public static void validateCatalog(Collection<FeatureDef> features) {
        Map<String, FeatureDef> byId = new LinkedHashMap<>();
        Map<String, String> mixinOwners = new HashMap<>();
        for (FeatureDef f : features) {
            if (byId.put(f.id(), f) != null) {
                throw new IllegalStateException("Duplicate IJWFPS feature id: " + f.id());
            }
            for (String m : f.mixins()) {
                String prev = mixinOwners.put(m, f.id());
                if (prev != null) {
                    throw new IllegalStateException(
                            "Mixin '" + m + "' owned by multiple features: " + prev + " and " + f.id());
                }
            }
        }
        for (FeatureDef f : features) {
            for (String dep : f.dependsOn()) {
                if (!byId.containsKey(dep)) {
                    throw new IllegalStateException(
                            "Feature '" + f.id() + "' depends on unknown feature '" + dep + "'");
                }
            }
        }
        // 3-color cycle detection (0=unvisited, 1=visiting, 2=done)
        Map<String, Integer> color = new HashMap<>();
        for (FeatureDef f : features) {
            if (color.getOrDefault(f.id(), 0) == 0) {
                dfsCycleCheck(f.id(), byId, color);
            }
        }
    }

    private static void dfsCycleCheck(String id, Map<String, FeatureDef> byId, Map<String, Integer> color) {
        color.put(id, 1);
        for (String dep : byId.get(id).dependsOn()) {
            int c = color.getOrDefault(dep, 0);
            if (c == 1) {
                throw new IllegalStateException(
                        "Cycle detected in IJWFPS feature DAG involving '" + id + "' -> '" + dep + "'");
            }
            if (c == 0) {
                dfsCycleCheck(dep, byId, color);
            }
        }
        color.put(id, 2);
    }

    public static ResolutionResult resolve(
            Collection<FeatureDef> features, ModEnvironment env, ExternalOverrideReader.OverrideSet overrides) {
        return resolve(features, env, overrides, (id, dom) -> FeatureFilterHook.isDisabledByHarness(id, dom.code()));
    }

    public static ResolutionResult resolve(
            Collection<FeatureDef> features,
            ModEnvironment env,
            ExternalOverrideReader.OverrideSet overrides,
            BiPredicate<String, Domain> harnessDisabled) {
        validateCatalog(features);

        Map<String, String> disabledReasons = new LinkedHashMap<>();
        Map<String, String> mixinToFeature = new HashMap<>();
        List<String> warnings = new ArrayList<>(overrides.warnings());
        List<String> overrideLogs = new ArrayList<>();

        for (FeatureDef f : features) {
            for (String m : f.mixins()) {
                mixinToFeature.put(m, f.id());
            }

            // 1a. Hard requiresMods
            String missingMod = null;
            for (String req : f.requiresMods()) {
                if (!env.isModLoaded(req)) {
                    missingMod = req;
                    break;
                }
            }
            if (missingMod != null) {
                disabledReasons.put(f.id(), "requires mod '" + missingMod + "'");
                continue;
            }

            // 1b. Hard conflictsWith
            String conflictMod = null;
            for (String conf : f.conflictsWith()) {
                if (env.isModLoaded(conf)) {
                    conflictMod = conf;
                    break;
                }
            }
            if (conflictMod != null) {
                disabledReasons.put(f.id(), "conflicts with mod '" + conflictMod + "'");
                continue;
            }

            // 1c. Hard supportedModRanges (auto-disable on breaking companion update)
            String rangeFail = checkSupportedModRanges(f, env, warnings);
            if (rangeFail != null) {
                disabledReasons.put(f.id(), rangeFail);
                continue;
            }

            // 2. External custom."ijwfps:overrides" (false wins over conflicting true)
            List<String> disablers = overrides.disablingModsFor(f);
            if (!disablers.isEmpty()) {
                String modsList = String.join(", ", disablers);
                disabledReasons.put(f.id(), "disabled via ijwfps:overrides by [" + modsList + "]");
                overrideLogs.add(
                        "Feature '" + f.id() + "' disabled via custom.\"ijwfps:overrides\" by [" + modsList + "]");
                continue;
            }

            // 3. Build-time harness ablation hook (always false in production JARs)
            if (harnessDisabled.test(f.id(), f.domain())) {
                disabledReasons.put(f.id(), "disabled by benchJar ablation harness");
            }
        }

        // 4. Transitive DAG cascade until fixed point
        boolean changed;
        do {
            changed = false;
            for (FeatureDef f : features) {
                if (disabledReasons.containsKey(f.id())) {
                    continue;
                }
                for (String dep : f.dependsOn()) {
                    if (disabledReasons.containsKey(dep)) {
                        disabledReasons.put(f.id(), "dependency '" + dep + "' disabled");
                        changed = true;
                        break;
                    }
                }
            }
        } while (changed);

        Set<String> enabled = new LinkedHashSet<>();
        for (FeatureDef f : features) {
            if (!disabledReasons.containsKey(f.id())) {
                enabled.add(f.id());
            }
        }

        // Warn about unknown override patterns only for visibility (never fails)
        Set<String> loggedUnused = new HashSet<>();
        for (String unused : ExternalOverrideReader.unusedPatterns(overrides, features)) {
            if (loggedUnused.add(unused)) {
                warnings.add("External ijwfps:overrides pattern matched no features: " + unused);
            }
        }

        return new ResolutionResult(enabled, disabledReasons, mixinToFeature, warnings, overrideLogs);
    }

    private static String checkSupportedModRanges(FeatureDef feature, ModEnvironment env, List<String> warnings) {
        for (Map.Entry<String, String> entry : feature.supportedModRanges().entrySet()) {
            String modId = entry.getKey();
            String rangeStr = entry.getValue();
            if (!env.isModLoaded(modId)) {
                continue;
            }
            Optional<Version> verOpt = env.getModVersion(modId);
            if (verOpt.isEmpty()) {
                String msg = "Auto-disabled '"
                        + feature.id()
                        + "' because loaded mod '"
                        + modId
                        + "' version could not be read (verified range '"
                        + rangeStr
                        + "')";
                warnings.add(msg);
                return "mod '" + modId + "' version unreadable";
            }
            Version ver = verOpt.get();
            try {
                VersionPredicate pred = VersionPredicate.parse(rangeStr);
                if (!pred.test(ver)) {
                    String msg = "Auto-disabled '"
                            + feature.id()
                            + "' because mod '"
                            + modId
                            + "' version "
                            + ver.getFriendlyString()
                            + " is outside verified range '"
                            + rangeStr
                            + "'";
                    warnings.add(msg);
                    return "mod '" + modId + "' version " + ver.getFriendlyString() + " outside '" + rangeStr + "'";
                }
            } catch (VersionParsingException e) {
                String msg = "Auto-disabled '"
                        + feature.id()
                        + "' due to invalid supportedModRange '"
                        + rangeStr
                        + "' for mod '"
                        + modId
                        + "'";
                warnings.add(msg);
                return "invalid supportedModRange for '" + modId + "'";
            }
        }
        return null;
    }
}
