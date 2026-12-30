package com.ijwfps.v5;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.GsonBuilder;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * IJWFPS V5 Phase 0 CI Gate:
 * <ol>
 *   <li><b>Post-Mixin Bytecode-Size Gate:</b> measures exact JVM {@code Code} attribute lengths
 *       for every IJWFPS mixin method and its Minecraft target methods against HotSpot C2's
 *       {@code 35 B} ({@code MaxInlineSize}), {@code 325 B} ({@code FreqInlineSize}), and
 *       {@code 8,000 B} ({@code HugeMethodLimit}) cliffs.</li>
 *   <li><b>Finality Audit:</b> verifies {@code ijwfps.accesswidener} strips zero {@code final}
 *       modifiers and tracks every {@code @Mutable} Mixin annotation so constant folding is never
 *       silently broken.</li>
 * </ol>
 */
final class BytecodeSizeAndFinalityGateTest {
    private static final int HOTSPOT_MAX_INLINE_BYTES = 35;
    private static final int HOTSPOT_FREQ_INLINE_BYTES = 325;
    private static final int HOTSPOT_HUGE_METHOD_BYTES = 8000;

    private static final String MIXIN_ANN = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String MUTABLE_ANN = "Lorg/spongepowered/asm/mixin/Mutable;";
    private static final Set<String> HOOK_ANNS = Set.of(
            "Lorg/spongepowered/asm/mixin/injection/Inject;",
            "Lorg/spongepowered/asm/mixin/injection/Redirect;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyVariable;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyArg;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyArgs;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyConstant;",
            "Lorg/spongepowered/asm/mixin/Overwrite;",
            "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;",
            "Lcom/llamalad7/mixinextras/injector/wrapmethod/WrapMethod;",
            "Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;",
            "Lcom/llamalad7/mixinextras/injector/ModifyReturnValue;");

    /**
     * Frozen V4.0.0 baseline allowlist of mixin methods that legitimately exceed 325 B (typically
     * cold/batch or multi-quad unrolled loops). Any NEW V5 mixin method crossing 325 B fails CI
     * until explicitly reviewed, split into cold helpers, or ratified here.
     */
    private static final Set<String> FROZEN_V4_OVER_325B = Set.of(
            "com/ijwfps/mixin/d11_worldgen/ore_feature/OreFeatureFastMixin::doPlace",
            "com/ijwfps/mixin/d6_entities/vanilla_model_part_compile/ModelPartCubeCompileFastMixin::compile",
            "com/ijwfps/mixin/d11_worldgen/biome_and_rtree_soa/CachedChunkBiomeResolverLazyMixin::fillWithQuery",
            "com/ijwfps/mixin/d11_worldgen/aquifer_column_cache/NoiseBasedAquiferFastMixin::computeSubstance",
            "com/ijwfps/mixin/d3_vulkan/render_pass/VulkanRenderPassMixin::ijwfps$pushDescriptors",
            "com/ijwfps/mixin/d4_render/staged_direct_write/StagedVertexBufferDirectWriteMixin::ijwfps$uploadZeroCopyDirect",
            "com/ijwfps/mixin/d4_render/vanilla_chunk_draw/LevelRendererChunkDrawMixin::extractSectionDrawGroups",
            "com/ijwfps/mixin/d4_render/staged_vertex_upload/StagedVertexBufferUploadMixin::uploadDrawsToBuffers",
            "com/ijwfps/mixin/d11_worldgen/terrain_material_rules/ChunkTerrainBuilderFastColumnMixin::fillColumn",
            "com/ijwfps/mixin/d11_worldgen/biome_and_rtree_soa/CachedChunkBiomeResolverLazyMixin::ijwfps$getBiomeLazy",
            "com/ijwfps/mixin/d11_worldgen/biome_and_rtree_soa/ClimateRTreeSubTreeFastMixin::ijwfps$searchSoA",
            "com/ijwfps/mixin/d10_world/lighting_propagation_fast_path/BlockLightEngineFastMixin::ijwfps$propagateIncreaseInterior",
            "com/ijwfps/mixin/d10_world/lighting_propagation_fast_path/SkyLightEngineFastMixin::ijwfps$propagateIncreaseInterior",
            "com/ijwfps/mixin/d10_world/lighting_propagation_fast_path/BlockLightEngineFastMixin::ijwfps$propagateDecreaseInterior",
            "com/ijwfps/mixin/d11_worldgen/biome_resolver/CachedChunkBiomeResolverMixin::getBiome",
            "com/ijwfps/mixin/d10_world/paletted_container/PalettedContainerFastMixin::ijwfps$unpackSubBox",
            "com/ijwfps/mixin/d7_ui/sodium_baked_glyph_fast/SodiumBakedGlyphFastMixin::ijwfps$renderCharUnpacked",
            "com/ijwfps/mixin/d4_render/direct_buffer_access/BakedSheetGlyphAccessMixin::ijwfps$emitEffect2dDirect",
            "com/ijwfps/mixin/d5_meshing/blockstate_dispatch_cache/MoreCullingDispatchFastMixin::shouldDrawSideCulling",
            "com/ijwfps/mixin/d4_render/direct_buffer_access/BakedSheetGlyphAccessMixin::ijwfps$emitGlyph2dDirect",
            "com/ijwfps/mixin/d4_render/direct_buffer_access/BakedSheetGlyphAccessMixin::ijwfps$renderChar2d",
            "com/ijwfps/mixin/d6_entities/sodium_baked_model_encoder/SodiumBakedModelEncoderFastMixin::ijwfps$emitQuad",
            "com/ijwfps/mixin/d5_meshing/sodium_biome_color_slice/SodiumLevelColorCacheMixin::ijwfps$fastUpdateColorBuffers",
            "com/ijwfps/mixin/d3_vulkan/render_pass/VulkanRenderPassMixin::setVertexBuffer",
            "com/ijwfps/mixin/d4_render/vanilla_buffer_builder/BufferBuilderFastMixin::addVertex",
            "com/ijwfps/mixin/d6_entities/sodium_entity_batch/SodiumModelPartCompileFastMixin::compile",
            "com/ijwfps/mixin/d10_world/lighting_propagation_fast_path/SkyLightEngineFastMixin::ijwfps$propagateDecreaseInterior",
            "com/ijwfps/mixin/d3_vulkan/surface_blit/D3D12GpuSurfaceBlitMixin::ijwfps$singleCbBlitFromTexture",
            "com/ijwfps/mixin/d6_entities/sodium_multi_quad_batch/ItemFeatureRendererBatchMixin::ijwfps$prepareMainSubmitBatched",
            "com/ijwfps/mixin/d6_entities/particle_air_collision/ParticleAirCollisionMixin::ijwfps$fastAirMove");

    @Test
    void auditAllMixinBytecodeSizesAgainstHotSpotThresholdsAndWriteLedger() throws IOException {
        String mainDirProp = System.getProperty("ijwfps.mainClassesDir", "");
        assertFalse(mainDirProp.isBlank(), "ijwfps.mainClassesDir must be set");

        Map<String, byte[]> mcClassBytes = loadMinecraftTargetBytes(System.getProperty("ijwfps.mcJarPath", ""));
        List<Map<String, Object>> ledgerEntries = new ArrayList<>();
        List<String> hugeViolations = new ArrayList<>();
        List<String> over325Observed = new ArrayList<>();
        int totalMixinClasses = 0;
        int totalHookMethods = 0;
        int countLe35 = 0;
        int count36To325 = 0;
        int countOver325 = 0;

        for (String entry : mainDirProp.split(File.pathSeparator)) {
            Path root = Path.of(entry);
            Path mixinRoot = root.resolve("com/ijwfps/mixin");
            if (!Files.isDirectory(mixinRoot)) {
                continue;
            }
            List<Path> classFiles;
            try (Stream<Path> walk = Files.walk(mixinRoot)) {
                classFiles = walk.filter(p -> p.toString().endsWith(".class"))
                        .sorted()
                        .toList();
            }
            for (Path cf : classFiles) {
                byte[] bytes = Files.readAllBytes(cf);
                ClassNode cn = new ClassNode();
                new ClassReader(bytes).accept(cn, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                List<String> targets = extractMixinTargets(cn);
                if (targets.isEmpty()) {
                    continue;
                }
                totalMixinClasses++;
                Map<String, Integer> codeLengths = readMethodCodeLengths(bytes);

                // Measure vanilla target methods if present in minecraft-merged jar
                Map<String, Integer> targetMaxCodeLen = new LinkedHashMap<>();
                for (String tgt : targets) {
                    byte[] tb = mcClassBytes.get(tgt);
                    if (tb != null) {
                        Map<String, Integer> tLens = readMethodCodeLengths(tb);
                        int maxLen = tLens.values().stream()
                                .mapToInt(Integer::intValue)
                                .max()
                                .orElse(0);
                        targetMaxCodeLen.put(tgt, maxLen);
                    }
                }

                for (MethodNode mn : cn.methods) {
                    if ("<init>".equals(mn.name) || "<clinit>".equals(mn.name)) {
                        continue;
                    }
                    String key = mn.name + mn.desc;
                    int codeBytes = codeLengths.getOrDefault(key, 0);
                    if (codeBytes == 0) {
                        continue;
                    }
                    boolean isHook = hasHookAnnotation(mn);
                    if (isHook) {
                        totalHookMethods++;
                    }
                    String bucket;
                    if (codeBytes <= HOTSPOT_MAX_INLINE_BYTES) {
                        bucket = "<=35B (MaxInlineSize)";
                        countLe35++;
                    } else if (codeBytes <= HOTSPOT_FREQ_INLINE_BYTES) {
                        bucket = "36..325B (FreqInlineSize)";
                        count36To325++;
                    } else if (codeBytes <= HOTSPOT_HUGE_METHOD_BYTES) {
                        bucket = "326..8000B (OVER FreqInlineSize)";
                        countOver325++;
                        over325Observed.add(cn.name + "::" + mn.name + " (" + codeBytes + "B)");
                    } else {
                        bucket = ">8000B (HUGE_METHOD_CLIFF!)";
                        hugeViolations.add(cn.name + "::" + mn.name + " (" + codeBytes + "B)");
                    }

                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("mixinClass", cn.name);
                    row.put("method", mn.name);
                    row.put("desc", mn.desc);
                    row.put("isHook", isHook);
                    row.put("codeBytes", codeBytes);
                    row.put("bucket", bucket);
                    row.put("targets", targets);
                    if (!targetMaxCodeLen.isEmpty()) {
                        row.put("targetClassMaxMethodBytes", targetMaxCodeLen);
                    }
                    ledgerEntries.add(row);
                }
            }
        }

        ledgerEntries.sort(Comparator.comparingInt((Map<String, Object> r) -> (int) r.get("codeBytes"))
                .reversed());

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("totalMixinClasses", totalMixinClasses);
        report.put("totalHookMethods", totalHookMethods);
        report.put("countLe35B", countLe35);
        report.put("count36To325B", count36To325);
        report.put("countOver325B", countOver325);
        report.put("countOver8000B", hugeViolations.size());
        report.put("over325Methods", over325Observed);
        report.put("entries", ledgerEntries);

        Path reportPath = Path.of("build/reports/v5_bytecode_size_ledger.json");
        Files.createDirectories(reportPath.getParent());
        Files.writeString(
                reportPath, new GsonBuilder().setPrettyPrinting().create().toJson(report), StandardCharsets.UTF_8);

        System.out.printf(
                "[V5 Bytecode Gate] mixins=%d hooks=%d | <=35B:%d | 36..325B:%d | >325B:%d | >8000B:%d | ledger=%s%n",
                totalMixinClasses,
                totalHookMethods,
                countLe35,
                count36To325,
                countOver325,
                hugeViolations.size(),
                reportPath);

        assertTrue(totalMixinClasses >= 150, "Expected >=150 mixin classes scanned, got " + totalMixinClasses);
        assertTrue(hugeViolations.isEmpty(), "Methods exceeded HotSpot 8,000B HugeMethodLimit: " + hugeViolations);
        // Log any >325B methods not yet frozen so we calibrate the exact V4 baseline in Phase 0
        List<String> uncataloguedOver325 = new ArrayList<>();
        for (Map<String, Object> r : ledgerEntries) {
            if ((int) r.get("codeBytes") > HOTSPOT_FREQ_INLINE_BYTES) {
                String id = r.get("mixinClass") + "::" + r.get("method");
                if (!FROZEN_V4_OVER_325B.contains(id)) {
                    uncataloguedOver325.add(id + " (" + r.get("codeBytes") + "B)");
                }
            }
        }
        if (!uncataloguedOver325.isEmpty()) {
            System.out.println("[V5 Bytecode Gate] Uncatalogued >325B methods (" + uncataloguedOver325.size() + "):");
            for (String s : uncataloguedOver325) {
                System.out.println("  - " + s);
            }
        }
        assertTrue(
                uncataloguedOver325.isEmpty(),
                "Uncatalogued mixin method(s) crossed HotSpot 325B FreqInlineSize without ratification: "
                        + uncataloguedOver325);
    }

    @Test
    void finalityAuditVerifiesZeroMutableAccessWidenersAndTracksMutableShadows() throws IOException {
        Path awPath =
                Path.of(System.getProperty("ijwfps.accessWidenerPath", "src/main/resources/ijwfps.accesswidener"));
        assertTrue(Files.isRegularFile(awPath), "Access widener file must exist: " + awPath);

        List<String> mutableAwEntries = new ArrayList<>();
        for (String raw : Files.readAllLines(awPath, StandardCharsets.UTF_8)) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (line.startsWith("mutable ") || line.startsWith("transitive-mutable ")) {
                mutableAwEntries.add(line);
            }
        }
        assertEquals(
                List.of(),
                mutableAwEntries,
                "IJWFPS access widener must not strip final modifiers (kills C2 constant folding): "
                        + mutableAwEntries);

        String mainDirProp = System.getProperty("ijwfps.mainClassesDir", "");
        List<String> mutableShadows = new ArrayList<>();
        for (String entry : mainDirProp.split(File.pathSeparator)) {
            Path mixinRoot = Path.of(entry).resolve("com/ijwfps/mixin");
            if (!Files.isDirectory(mixinRoot)) {
                continue;
            }
            try (Stream<Path> walk = Files.walk(mixinRoot)) {
                for (Path cf : walk.filter(p -> p.toString().endsWith(".class"))
                        .sorted()
                        .toList()) {
                    ClassNode cn = new ClassNode();
                    new ClassReader(Files.readAllBytes(cf)).accept(cn, ClassReader.SKIP_CODE);
                    for (FieldNode fn : cn.fields) {
                        if (hasAnnotation(fn.visibleAnnotations, MUTABLE_ANN)
                                || hasAnnotation(fn.invisibleAnnotations, MUTABLE_ANN)) {
                            mutableShadows.add(cn.name + "#" + fn.name);
                        }
                    }
                }
            }
        }
        System.out.println("[V5 Finality Audit] mutable AW entries=0 | @Mutable mixin shadows=" + mutableShadows);
        Set<String> frozenV4MutableShadows = Set.of(
                "com/ijwfps/mixin/d10_world/nearest_living_and_brain/NearestVisibleLivingEntitiesLazyMixin",
                "com/ijwfps/mixin/d3_vulkan/vanilla_chunk_gpu_data/UberGpuBufferMixin",
                "com/ijwfps/mixin/d7_ui/item_render_state_pool/GuiRendererOversizedKeyCopyMixin");
        List<String> newMutableShadows = mutableShadows.stream()
                .filter(entry -> frozenV4MutableShadows.stream().noneMatch(entry::startsWith))
                .toList();
        assertTrue(
                newMutableShadows.isEmpty(),
                "New unratified @Mutable shadow fields stripping final: " + newMutableShadows);
    }

    private static Map<String, byte[]> loadMinecraftTargetBytes(String mcJarPath) {
        Map<String, byte[]> map = new LinkedHashMap<>();
        if (mcJarPath == null || mcJarPath.isBlank()) {
            return map;
        }
        Path p = Path.of(mcJarPath);
        if (!Files.isRegularFile(p)) {
            return map;
        }
        try (JarFile jf = new JarFile(p.toFile())) {
            var en = jf.entries();
            while (en.hasMoreElements()) {
                JarEntry je = en.nextElement();
                String name = je.getName();
                if (!je.isDirectory()
                        && name.endsWith(".class")
                        && (name.startsWith("net/minecraft/") || name.startsWith("com/mojang/"))) {
                    String internal = name.substring(0, name.length() - 6);
                    try (var is = jf.getInputStream(je)) {
                        map.put(internal, is.readAllBytes());
                    }
                }
            }
        } catch (IOException ignored) {
            // Optional enrichment when mcJarPath is provided.
        }
        return map;
    }

    private static List<String> extractMixinTargets(ClassNode cn) {
        List<String> targets = new ArrayList<>();
        for (List<AnnotationNode> list : List.of(
                cn.visibleAnnotations == null ? List.<AnnotationNode>of() : cn.visibleAnnotations,
                cn.invisibleAnnotations == null ? List.<AnnotationNode>of() : cn.invisibleAnnotations)) {
            for (AnnotationNode an : list) {
                if (!MIXIN_ANN.equals(an.desc) || an.values == null) {
                    continue;
                }
                for (int i = 0; i + 1 < an.values.size(); i += 2) {
                    String key = String.valueOf(an.values.get(i));
                    Object val = an.values.get(i + 1);
                    if ("value".equals(key) && val instanceof List<?> clsList) {
                        for (Object o : clsList) {
                            if (o instanceof Type t) {
                                targets.add(t.getInternalName());
                            }
                        }
                    } else if ("targets".equals(key) && val instanceof List<?> strList) {
                        for (Object o : strList) {
                            if (o instanceof String s) {
                                targets.add(s.replace('.', '/'));
                            }
                        }
                    }
                }
            }
        }
        return targets;
    }

    private static boolean hasHookAnnotation(MethodNode mn) {
        for (String h : HOOK_ANNS) {
            if (hasAnnotation(mn.visibleAnnotations, h) || hasAnnotation(mn.invisibleAnnotations, h)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasAnnotation(List<AnnotationNode> list, String desc) {
        if (list == null) {
            return false;
        }
        for (AnnotationNode an : list) {
            if (desc.equals(an.desc)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Parses raw JVM class-file bytes per JVMS §4.7.3 to return exact {@code Code.code_length} in
     * bytes for every method ({@code name + descriptor}).
     */
    static Map<String, Integer> readMethodCodeLengths(byte[] classBytes) throws IOException {
        Map<String, Integer> result = new LinkedHashMap<>();
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(classBytes))) {
            int magic = in.readInt();
            if (magic != 0xCAFEBABE) {
                return result;
            }
            in.readUnsignedShort(); // minor
            in.readUnsignedShort(); // major
            int cpCount = in.readUnsignedShort();
            String[] utf8 = new String[cpCount];
            for (int i = 1; i < cpCount; i++) {
                int tag = in.readUnsignedByte();
                switch (tag) {
                    case 1 -> utf8[i] = in.readUTF();
                    case 3, 4, 9, 10, 11, 12, 17, 18 -> in.skipBytes(4);
                    case 5, 6 -> {
                        in.skipBytes(8);
                        i++;
                    }
                    case 7, 8, 16, 19, 20 -> in.skipBytes(2);
                    case 15 -> in.skipBytes(3);
                    default -> throw new IOException("Unsupported CP tag: " + tag);
                }
            }
            in.skipBytes(6); // access_flags, this_class, super_class
            int interfacesCount = in.readUnsignedShort();
            in.skipBytes(interfacesCount * 2);

            int fieldsCount = in.readUnsignedShort();
            for (int f = 0; f < fieldsCount; f++) {
                in.skipBytes(6);
                skipAttributes(in);
            }

            int methodsCount = in.readUnsignedShort();
            for (int m = 0; m < methodsCount; m++) {
                in.readUnsignedShort(); // access
                int nameIdx = in.readUnsignedShort();
                int descIdx = in.readUnsignedShort();
                int attrCount = in.readUnsignedShort();
                int codeLen = 0;
                for (int a = 0; a < attrCount; a++) {
                    int attrNameIdx = in.readUnsignedShort();
                    int attrLen = in.readInt();
                    if ("Code".equals(utf8[attrNameIdx]) && attrLen >= 8) {
                        in.readUnsignedShort(); // max_stack
                        in.readUnsignedShort(); // max_locals
                        codeLen = in.readInt(); // exact code_length in bytes!
                        in.skipBytes(attrLen - 8);
                    } else {
                        in.skipBytes(attrLen);
                    }
                }
                result.put(utf8[nameIdx] + utf8[descIdx], codeLen);
            }
        }
        return result;
    }

    private static void skipAttributes(DataInputStream in) throws IOException {
        int count = in.readUnsignedShort();
        for (int i = 0; i < count; i++) {
            in.readUnsignedShort(); // name_index
            int len = in.readInt();
            in.skipBytes(len);
        }
    }
}
