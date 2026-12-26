package com.ijwfps.registry;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.CustomValue;

/**
 * Reads Lithium-style {@code custom."ijwfps:overrides"} entries from loaded mods'
 * {@code fabric.mod.json} metadata.
 *
 * <p>Resolution semantics (V4 Plan Section 8.2):
 * <ul>
 *   <li>Supports exact feature IDs (e.g. {@code "vulkan.checkpoints"}), prefix wildcards
 *       (e.g. {@code "worldgen.*"}, {@code "compat.sodium.*"}), domain wildcards
 *       (e.g. {@code "d3.*"}), and global wildcard ({@code "*"}).</li>
 *   <li>Fail-safe precedence: any {@code false} override beats conflicting {@code true} overrides.</li>
 *   <li>Malformed metadata logs a {@code WARN} and never crashes startup.</li>
 * </ul>
 */
public final class ExternalOverrideReader {
    public static final String CUSTOM_KEY = "ijwfps:overrides";

    private ExternalOverrideReader() {}

    public record OverrideEntry(String sourceModId, String pattern, boolean enabled) {}

    public record OverrideSet(List<OverrideEntry> entries, List<String> warnings) {
        public static final OverrideSet EMPTY = new OverrideSet(List.of(), List.of());

        public OverrideSet {
            entries = List.copyOf(entries);
            warnings = List.copyOf(warnings);
        }

        /**
         * Returns the ordered set of mod IDs that explicitly disabled the given feature.
         * Fail-safe: if any mod requests {@code false}, it wins over any other mod's {@code true}.
         */
        public List<String> disablingModsFor(FeatureDef feature) {
            Set<String> disablers = null;
            for (OverrideEntry entry : this.entries) {
                if (!entry.enabled() && matchesPattern(entry.pattern(), feature)) {
                    if (disablers == null) {
                        disablers = new LinkedHashSet<>();
                    }
                    disablers.add(entry.sourceModId());
                }
            }
            return disablers == null ? List.of() : List.copyOf(disablers);
        }
    }

    public static boolean matchesPattern(String pattern, FeatureDef feature) {
        if (pattern == null || pattern.isBlank()) {
            return false;
        }
        String p = pattern.trim();
        if ("*".equals(p)) {
            return true;
        }
        if (p.endsWith(".*")) {
            String prefix = p.substring(0, p.length() - 2);
            if (prefix.isEmpty()) {
                return false;
            }
            return feature.id().startsWith(prefix + ".")
                    || feature.domain().code().equalsIgnoreCase(prefix);
        }
        return p.equals(feature.id());
    }

    public static OverrideSet fromFabricLoader() {
        return fromModContainers(FabricLoader.getInstance().getAllMods());
    }

    public static OverrideSet fromModContainers(Collection<ModContainer> containers) {
        List<OverrideEntry> entries = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        for (ModContainer container : containers) {
            String modId = container.getMetadata().getId();
            CustomValue raw = container.getMetadata().getCustomValue(CUSTOM_KEY);
            if (raw == null) {
                continue;
            }
            if (raw.getType() != CustomValue.CvType.OBJECT) {
                warnings.add("Ignoring malformed custom.\""
                        + CUSTOM_KEY
                        + "\" in mod '"
                        + modId
                        + "': expected JSON object, got "
                        + raw.getType());
                continue;
            }
            CustomValue.CvObject obj = raw.getAsObject();
            for (Map.Entry<String, CustomValue> e : obj) {
                String pattern = e.getKey();
                CustomValue val = e.getValue();
                if (pattern == null || pattern.isBlank()) {
                    warnings.add("Ignoring blank override key in mod '" + modId + "'");
                    continue;
                }
                if (val == null || val.getType() != CustomValue.CvType.BOOLEAN) {
                    String got = val == null ? "null" : val.getType().name();
                    warnings.add("Ignoring malformed ijwfps:overrides entry '"
                            + pattern
                            + "' in mod '"
                            + modId
                            + "': expected boolean, got "
                            + got);
                    continue;
                }
                entries.add(new OverrideEntry(modId, pattern.trim(), val.getAsBoolean()));
            }
        }
        return new OverrideSet(entries, warnings);
    }

    /**
     * Pure Java parser for unit/property tests (accepts arbitrary object values to test malformed handling).
     */
    public static OverrideSet fromRawMaps(Map<String, Object> modIdToRawOverrides) {
        if (modIdToRawOverrides == null || modIdToRawOverrides.isEmpty()) {
            return OverrideSet.EMPTY;
        }
        List<OverrideEntry> entries = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        for (Map.Entry<String, Object> modEntry : modIdToRawOverrides.entrySet()) {
            String modId = modEntry.getKey();
            Object raw = modEntry.getValue();
            if (raw == null) {
                continue;
            }
            if (!(raw instanceof Map<?, ?> rawMap)) {
                warnings.add("Ignoring malformed custom.\""
                        + CUSTOM_KEY
                        + "\" in mod '"
                        + modId
                        + "': expected map, got "
                        + raw.getClass().getSimpleName());
                continue;
            }
            for (Map.Entry<?, ?> e : rawMap.entrySet()) {
                if (!(e.getKey() instanceof String pattern) || pattern.isBlank()) {
                    warnings.add("Ignoring blank/non-string override key in mod '" + modId + "'");
                    continue;
                }
                Object val = e.getValue();
                if (!(val instanceof Boolean boolVal)) {
                    String got = val == null ? "null" : val.getClass().getSimpleName();
                    warnings.add("Ignoring malformed ijwfps:overrides entry '"
                            + pattern
                            + "' in mod '"
                            + modId
                            + "': expected boolean, got "
                            + got);
                    continue;
                }
                entries.add(new OverrideEntry(modId, pattern.trim(), boolVal));
            }
        }
        return new OverrideSet(entries, warnings);
    }

    public static List<String> unusedPatterns(OverrideSet overrides, Collection<FeatureDef> features) {
        if (overrides.entries().isEmpty()) {
            return Collections.emptyList();
        }
        List<String> unused = new ArrayList<>();
        for (OverrideEntry entry : overrides.entries()) {
            boolean matchedAny = false;
            for (FeatureDef f : features) {
                if (matchesPattern(entry.pattern(), f)) {
                    matchedAny = true;
                    break;
                }
            }
            if (!matchedAny) {
                unused.add(entry.sourceModId() + ":" + entry.pattern());
            }
        }
        return List.copyOf(unused);
    }
}
