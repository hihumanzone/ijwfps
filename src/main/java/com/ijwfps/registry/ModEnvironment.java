package com.ijwfps.registry;

import java.util.Map;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;

/**
 * Abstraction over loaded Fabric mods and versions so {@link FeatureResolver} can be tested
 * deterministically in JUnit/jqwik without booting Fabric Loader.
 */
public interface ModEnvironment {
    boolean isModLoaded(String modId);

    Optional<Version> getModVersion(String modId);

    static ModEnvironment fromFabricLoader() {
        FabricLoader loader = FabricLoader.getInstance();
        return new ModEnvironment() {
            @Override
            public boolean isModLoaded(String modId) {
                return loader.isModLoaded(modId);
            }

            @Override
            public Optional<Version> getModVersion(String modId) {
                return loader.getModContainer(modId).map(c -> c.getMetadata().getVersion());
            }
        };
    }

    static ModEnvironment ofVersions(Map<String, String> modIdToVersion) {
        return new ModEnvironment() {
            @Override
            public boolean isModLoaded(String modId) {
                return modIdToVersion.containsKey(modId);
            }

            @Override
            public Optional<Version> getModVersion(String modId) {
                String raw = modIdToVersion.get(modId);
                if (raw == null) {
                    return Optional.empty();
                }
                try {
                    return Optional.of(Version.parse(raw));
                } catch (VersionParsingException e) {
                    return Optional.empty();
                }
            }
        };
    }

    static ModEnvironment fromContainers(Iterable<ModContainer> containers) {
        java.util.Map<String, Version> map = new java.util.HashMap<>();
        for (ModContainer c : containers) {
            map.put(c.getMetadata().getId(), c.getMetadata().getVersion());
        }
        return new ModEnvironment() {
            @Override
            public boolean isModLoaded(String modId) {
                return map.containsKey(modId);
            }

            @Override
            public Optional<Version> getModVersion(String modId) {
                return Optional.ofNullable(map.get(modId));
            }
        };
    }
}
