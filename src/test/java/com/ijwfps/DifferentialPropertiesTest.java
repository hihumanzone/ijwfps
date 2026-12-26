package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.core.collections.IjwfpsSmallTagMap;
import com.ijwfps.core.math.XoroshiroFastMath;
import com.ijwfps.registry.ExternalOverrideReader;
import com.ijwfps.registry.FeatureDef;
import com.ijwfps.registry.FeatureRegistry;
import com.ijwfps.registry.FeatureResolver;
import com.ijwfps.registry.ModEnvironment;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;

/**
 * Layer-1 automated differential property suite (jqwik with automatic counterexample shrinking).
 */
final class DifferentialPropertiesTest {
    @Property(tries = 400)
    void xoroshiroFastMathIsBitExactAgainstVanilla(
            @ForAll long seedLo,
            @ForAll long seedHi,
            @ForAll @IntRange(min = -30_000_000, max = 30_000_000) int x,
            @ForAll @IntRange(min = -2048, max = 2048) int y,
            @ForAll @IntRange(min = -30_000_000, max = 30_000_000) int z) {
        var factory = new XoroshiroRandomSource.XoroshiroPositionalRandomFactory(seedLo, seedHi);
        float expected = factory.at(x, y, z).nextFloat();
        float actual = XoroshiroFastMath.nextFloatAt(seedLo, seedHi, x, y, z);
        assertEquals(Float.floatToRawIntBits(expected), Float.floatToRawIntBits(actual));
    }

    @Property(tries = 250)
    void smallTagMapMatchesHashMapAcrossArbitraryMutationTraces(
            @ForAll @Size(min = 1, max = 30) List<@IntRange(min = 0, max = 12) Integer> keyIds,
            @ForAll @Size(min = 1, max = 30) List<@IntRange(min = 0, max = 3) Integer> opCodes) {
        IjwfpsSmallTagMap actual = new IjwfpsSmallTagMap();
        HashMap<String, Tag> expected = new HashMap<>();

        int steps = Math.min(keyIds.size(), opCodes.size());
        for (int i = 0; i < steps; i++) {
            String key = "k" + keyIds.get(i);
            int op = opCodes.get(i);
            switch (op) {
                case 0, 1 -> {
                    IntTag val = IntTag.valueOf(i * 31 + keyIds.get(i));
                    assertEquals(expected.put(key, val), actual.put(key, val));
                }
                case 2 -> assertEquals(expected.remove(key), actual.remove(key));
                default -> {
                    Map<String, Tag> shallow = IjwfpsSmallTagMap.shallowCopy(actual);
                    Map<String, Tag> deep = IjwfpsSmallTagMap.deepCopyTags(actual);
                    assertEquals(expected, shallow);
                    assertEquals(expected, deep);
                    assertEquals(expected.hashCode(), shallow.hashCode());
                }
            }
            assertEquals(expected.size(), actual.size());
            assertEquals(expected.isEmpty(), actual.isEmpty());
            assertEquals(expected, actual);
            assertEquals(actual, expected);
            assertEquals(expected.hashCode(), actual.hashCode());
        }
    }

    @Property(tries = 200)
    void featureResolverAlwaysUpgradesSafetyInvariants(
            @ForAll boolean hasSodium,
            @ForAll boolean sodiumBreakingVersion,
            @ForAll boolean hasMoreCulling,
            @ForAll boolean hasLithium,
            @ForAll boolean hasIris,
            @ForAll @IntRange(min = 0, max = 38) int disabledIdx) {
        Map<String, String> versions = new LinkedHashMap<>();
        if (hasSodium) {
            versions.put("sodium", sodiumBreakingVersion ? "0.10.0+mc26.4" : "0.9.4+mc26.4");
        }
        if (hasMoreCulling) {
            versions.put("moreculling", "1.10.0-beta.1");
        }
        if (hasLithium) {
            versions.put("lithium", "0.27.1+mc26.4");
        }
        if (hasIris) {
            versions.put("iris", "1.10.0");
        }

        List<FeatureDef> all = FeatureRegistry.all();
        String targetId = all.get(disabledIdx).id();
        Map<String, Object> rawOverrides = Map.of(
                "probe_false", Map.of(targetId, false),
                "probe_true", Map.of(targetId, true));

        ModEnvironment env = ModEnvironment.ofVersions(versions);
        FeatureResolver.ResolutionResult res =
                FeatureResolver.resolve(all, env, ExternalOverrideReader.fromRawMaps(rawOverrides));

        // 1. False override ALWAYS wins over conflicting true
        assertFalse(res.isFeatureEnabled(targetId));

        // 2. Every enabled feature satisfies requiresMods, conflictsWith, and transitive dependsOn
        for (FeatureDef f : all) {
            if (!res.isFeatureEnabled(f.id())) {
                continue;
            }
            for (String req : f.requiresMods()) {
                assertTrue(env.isModLoaded(req), f.id() + " enabled without required mod " + req);
            }
            for (String conf : f.conflictsWith()) {
                assertFalse(env.isModLoaded(conf), f.id() + " enabled despite conflicting mod " + conf);
            }
            for (String dep : f.dependsOn()) {
                assertTrue(res.isFeatureEnabled(dep), f.id() + " enabled with disabled dependency " + dep);
            }
            if (hasSodium && sodiumBreakingVersion && f.supportedModRanges().containsKey("sodium")) {
                assertFalse(true, f.id() + " should have auto-disabled on out-of-range Sodium 0.10.0");
            }
        }
    }
}
