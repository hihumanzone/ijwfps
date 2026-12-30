package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.ijwfps.registry.ExternalOverrideReader;
import com.ijwfps.registry.FeatureDef;
import com.ijwfps.registry.FeatureRegistry;
import com.ijwfps.registry.FeatureResolver;
import com.ijwfps.registry.ModEnvironment;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

final class RegistryAndHygieneTest {
    @Test
    void registryMatchesMixinsJsonOneToOneWithNoOrphansOrCycles() throws IOException {
        List<FeatureDef> all = FeatureRegistry.all();
        FeatureResolver.validateCatalog(all);

        Set<String> declaredInJson = new LinkedHashSet<>();
        try (InputStream is = RegistryAndHygieneTest.class.getResourceAsStream("/ijwfps.mixins.json")) {
            assertNotNull(is, "ijwfps.mixins.json must be present on classpath");
            JsonObject root = JsonParser.parseReader(new InputStreamReader(is, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            assertEquals("com.ijwfps.mixin", root.get("package").getAsString());
            assertEquals(
                    "com.ijwfps.registry.IjwfpsMixinPlugin", root.get("plugin").getAsString());
            for (String section : List.of("mixins", "client", "server")) {
                if (!root.has(section)) {
                    continue;
                }
                JsonArray arr = root.getAsJsonArray(section);
                for (JsonElement el : arr) {
                    assertTrue(declaredInJson.add(el.getAsString()), "Duplicate mixin in json: " + el);
                }
            }
        }

        Set<String> declaredInRegistry = new LinkedHashSet<>();
        for (FeatureDef f : all) {
            for (String m : f.mixins()) {
                assertTrue(declaredInRegistry.add(m), "Duplicate mixin in FeatureRegistry: " + m);
            }
        }

        assertEquals(declaredInJson, declaredInRegistry, "ijwfps.mixins.json and FeatureRegistry must match 1:1");
        assertEquals(188, declaredInRegistry.size());
    }

    @Test
    void supportedModRangesMatchCurrentStackAndAutoDisableOnBreakingUpgrade() {
        ModEnvironment currentStack = ModEnvironment.ofVersions(Map.of(
                "sodium", "0.9.4+mc26.4",
                "moreculling", "1.10.0-beta.1",
                "lithium", "0.27.1+mc26.4",
                "modernfix", "5.29.1-build.2+mc26.4.1",
                "entityculling", "1.12.3",
                "fabric-renderer-api-v1", "18.0.6+d014d2f6ed"));

        FeatureResolver.ResolutionResult ok =
                FeatureResolver.resolve(FeatureRegistry.all(), currentStack, ExternalOverrideReader.OverrideSet.EMPTY);
        assertTrue(ok.warnings().isEmpty(), "Current companion stack should emit 0 warnings: " + ok.warnings());
        assertTrue(ok.isFeatureEnabled("compat.sodium.entity_batch"));
        assertTrue(ok.isFeatureEnabled("compat.sodium.matrix_rotate_zyx"));
        assertTrue(ok.isFeatureEnabled("compat.sodium.multi_quad_batch"));
        assertTrue(ok.isFeatureEnabled("compat.sodium.quad_metadata_fast"));
        assertTrue(ok.isFeatureEnabled("compat.sodium.directional_visgraph"));
        assertTrue(ok.isFeatureEnabled("compat.fabric.block_model_fast_path"));
        assertTrue(ok.isFeatureEnabled("compat.moreculling.fast_shape_cache"));
        assertTrue(ok.isFeatureEnabled("compat.moreculling.dispatch_cache"));
        assertTrue(ok.isFeatureEnabled("compat.lithium.compound_tag_small_map"));
        assertTrue(ok.isFeatureEnabled("compat.lithium.palette_array_access"));
        assertTrue(ok.isFeatureEnabled("ai.nearest_item_min_scan"));
        assertTrue(ok.isFeatureEnabled("world.entity_block_effects_fast"));
        assertTrue(ok.isFeatureEnabled("ai.pathfinder_zero_alloc"));
        assertTrue(ok.isFeatureEnabled("ai.nearest_living_and_brain"));
        assertTrue(ok.isFeatureEnabled("lighting.propagation_fast_path"));
        assertTrue(ok.isFeatureEnabled("server.chunk_cache_spatial"));
        assertTrue(ok.isFeatureEnabled("io.chunk_serialize_direct_nbt"));
        assertTrue(ok.isFeatureEnabled("worldgen.aquifer_column_cache"));
        assertTrue(ok.isFeatureEnabled("worldgen.ore_vein_and_density_pool"));
        assertTrue(ok.isFeatureEnabled("worldgen.biome_and_rtree_soa"));
        assertTrue(ok.isFeatureEnabled("worldgen.terrain_material_rules"));
        assertTrue(ok.isFeatureEnabled("assets.font_reload_lazy_fix"));
        assertTrue(ok.isFeatureEnabled("assets.texture_mipmap_copy_fast"));
        assertTrue(ok.isFeatureEnabled("render.staged_direct_write"));
        assertFalse(ok.isFeatureEnabled("render.vanilla_chunk_draw"));
        assertFalse(ok.isFeatureEnabled("world.simple_bit_storage"));

        ModEnvironment upgradedSodium = ModEnvironment.ofVersions(Map.of(
                "sodium", "0.10.0+mc26.4",
                "moreculling", "1.10.0-beta.1",
                "lithium", "0.27.1+mc26.4",
                "fabric-renderer-api-v1", "19.0.0"));

        FeatureResolver.ResolutionResult guarded = FeatureResolver.resolve(
                FeatureRegistry.all(), upgradedSodium, ExternalOverrideReader.OverrideSet.EMPTY);
        assertFalse(guarded.isFeatureEnabled("compat.sodium.entity_batch"));
        assertFalse(guarded.isFeatureEnabled("compat.sodium.matrix_rotate_zyx"));
        assertFalse(guarded.isFeatureEnabled("compat.sodium.multi_quad_batch"));
        assertFalse(guarded.isFeatureEnabled("compat.sodium.quad_metadata_fast"));
        assertFalse(guarded.isFeatureEnabled("compat.sodium.directional_visgraph"));
        assertFalse(guarded.isFeatureEnabled("compat.fabric.block_model_fast_path"));
        assertFalse(guarded.isFeatureEnabled("compat.moreculling.fast_shape_cache"));
        assertTrue(guarded.isFeatureEnabled("compat.moreculling.dispatch_cache"));
        assertTrue(guarded.isFeatureEnabled("compat.lithium.compound_tag_small_map"));
        assertTrue(guarded.isFeatureEnabled("compat.lithium.palette_array_access"));
        assertTrue(guarded.isFeatureEnabled("vulkan.render_pass"));
        assertFalse(guarded.warnings().isEmpty(), "Breaking Sodium/FRAPI range mismatch must log WARN");
    }

    @Test
    void externalOverridesHandlePrecedenceWildcardsCascadeAndMalformedData() {
        ModEnvironment env = ModEnvironment.ofVersions(Map.of(
                "sodium", "0.9.4+mc26.4",
                "lithium", "0.27.1+mc26.4"));

        Map<String, Object> raw = new LinkedHashMap<>();
        Map<String, Object> modA = new LinkedHashMap<>();
        modA.put("render.direct_buffer_access", false);
        modA.put("worldgen.*", false);
        modA.put("render.vanilla_chunk_draw", true); // cannot force-enable conflict!
        modA.put("malformed_num", 42);
        raw.put("mod_a", modA);

        Map<String, Object> modB = new LinkedHashMap<>();
        modB.put("worldgen.perlin_noise", true); // false from mod_a must still win!
        modB.put("d7.*", false);
        raw.put("mod_b", modB);
        raw.put("mod_broken", "not_a_map");

        ExternalOverrideReader.OverrideSet overrides = ExternalOverrideReader.fromRawMaps(raw);
        FeatureResolver.ResolutionResult res = FeatureResolver.resolve(FeatureRegistry.all(), env, overrides);

        // False wins over true
        assertFalse(res.isFeatureEnabled("worldgen.perlin_noise"));
        assertFalse(res.isFeatureEnabled("worldgen.climate_rtree"));
        // Domain wildcard works
        assertFalse(res.isFeatureEnabled("ui.gui_renderer_cache"));
        // Hard conflict cannot be force-enabled
        assertFalse(res.isFeatureEnabled("render.vanilla_chunk_draw"));
        // Transitive DAG cascade from render.direct_buffer_access -> sodium consumers
        assertFalse(res.isFeatureEnabled("render.direct_buffer_access"));
        assertFalse(res.isFeatureEnabled("compat.sodium.entity_batch"));
        assertFalse(res.isFeatureEnabled("compat.sodium.baked_model_encoder"));
        assertFalse(res.isFeatureEnabled("compat.sodium.baked_glyph_fast"));
        assertFalse(res.isFeatureEnabled("compat.sodium.multi_quad_batch"));
        // Unrelated features stay enabled
        assertTrue(res.isFeatureEnabled("vulkan.checkpoints"));
        assertTrue(res.isFeatureEnabled("compat.lithium.compound_tag_small_map"));
        // Malformed entries logged as warnings without crashing
        assertTrue(res.warnings().size() >= 2, "Expected warnings for malformed overrides: " + res.warnings());
        assertTrue(res.overrideLogs().stream().anyMatch(s -> s.contains("mod_a")));
    }

    @Test
    void productionClassesContainZeroBenchHooksOrToggleProperties() throws IOException {
        String mainDirProp = System.getProperty("ijwfps.mainClassesDir", "");
        assertFalse(mainDirProp.isBlank(), "ijwfps.mainClassesDir system property must be configured");

        List<String> violations = new ArrayList<>();
        boolean sawFilterHook = false;
        for (String entry : mainDirProp.split(java.io.File.pathSeparator)) {
            Path root = Path.of(entry);
            if (!Files.isDirectory(root)) {
                continue;
            }
            try (Stream<Path> walk = Files.walk(root)) {
                List<Path> classFiles =
                        walk.filter(p -> p.toString().endsWith(".class")).toList();
                for (Path cf : classFiles) {
                    byte[] bytes = Files.readAllBytes(cf);
                    ClassReader cr = new ClassReader(bytes);
                    String className = cr.getClassName();
                    if ("com/ijwfps/registry/FeatureFilterHook".equals(className)) {
                        sawFilterHook = true;
                    }
                    cr.accept(
                            new ClassVisitor(Opcodes.ASM9) {
                                @Override
                                public MethodVisitor visitMethod(
                                        int access, String name, String desc, String sig, String[] ex) {
                                    return new MethodVisitor(Opcodes.ASM9) {
                                        @Override
                                        public void visitLdcInsn(Object value) {
                                            if (value instanceof String s
                                                    && (s.contains("ijwfps.disable") || s.contains("ijwfps.only"))) {
                                                violations.add(className + "::" + name + " contains bench key " + s);
                                            }
                                        }

                                        @Override
                                        public void visitMethodInsn(
                                                int op, String owner, String mName, String mDesc, boolean itf) {
                                            if ("com/ijwfps/registry/FeatureFilterHook".equals(className)
                                                    && "java/lang/System".equals(owner)
                                                    && "getProperty".equals(mName)) {
                                                violations.add("Production FeatureFilterHook calls System.getProperty");
                                            }
                                        }
                                    };
                                }
                            },
                            0);
                }
            }
        }
        assertTrue(sawFilterHook, "Must inspect compiled production FeatureFilterHook");
        assertTrue(violations.isEmpty(), "Production bytecode hygiene violations: " + violations);
    }
}
