package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.ijwfps.registry.Domain;
import com.ijwfps.registry.FeatureDef;
import com.ijwfps.registry.FeatureRegistry;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Automated Docs-as-Code verification enforcing strict 1:1 parity between {@link FeatureRegistry},
 * {@code ijwfps.mixins.json}, {@code fabric.mod.json}, and {@code docs/wiki/*.md}.
 */
final class WikiSyncHygieneTest {
    private static final Path WIKI_DIR = Path.of("docs/wiki");
    private static final Pattern FEATURE_HEADING = Pattern.compile("(?m)^## `([a-z0-9_.]+)`$");
    private static final Pattern INDEX_ROW_LINK =
            Pattern.compile("\\[`([a-z0-9_.]+)`\\]\\((Opt-[A-Za-z0-9-]+)#([a-z0-9_]+)\\)");
    private static final Pattern MARKDOWN_LINK = Pattern.compile("\\[[^\\]]+\\]\\(([^)\\s]+)\\)");
    private static final Pattern FENCED_CODE_BLOCK = Pattern.compile("(?s)```.*?```");
    private static final Pattern INLINE_CODE_LINK = Pattern.compile("`[^`\\r\\n]*\\]\\([^`\\r\\n]*`");
    private static final Pattern SOURCE_PATH =
            Pattern.compile("(?<![A-Za-z0-9_/-])(src/(?:main|test)/java/com/ijwfps/[A-Za-z0-9_./-]+\\.java)");

    private static Map<Domain, String> domainToWikiPage() {
        Map<Domain, String> map = new EnumMap<>(Domain.class);
        map.put(Domain.D1_BOOT_ASSETS, "Opt-Boot-and-Asset-Reloads.md");
        map.put(Domain.D2_CLIENT_LOOP, "Opt-Client-Loop-and-Scheduling.md");
        map.put(Domain.D3_VULKAN_BACKEND, "Opt-RenderPearl-Vulkan-Backend.md");
        map.put(Domain.D4_RENDER_PIPELINE, "Opt-Core-Rendering-and-Staging.md");
        map.put(Domain.D5_MESHING_CULLING, "Opt-Terrain-Meshing-and-Culling.md");
        map.put(Domain.D6_ENTITIES_PARTICLES, "Opt-Entities-and-Particles.md");
        map.put(Domain.D7_UI_TEXT, "Opt-UI-HUD-Text-and-Fonts.md");
        map.put(Domain.D9_SERVER_TICK, "Opt-Server-World-AI-and-Lighting.md");
        map.put(Domain.D10_WORLD_MECHANICS, "Opt-Server-World-AI-and-Lighting.md");
        map.put(Domain.D11_WORLDGEN, "Opt-Worldgen-Noise-and-Biomes.md");
        map.put(Domain.D12_NET_IO, "Opt-Serialization-NBT-and-IO.md");
        return map;
    }

    @Test
    void everyRegisteredFeatureAndMixinIsDocumentedWithZeroPhantoms() throws IOException {
        assertTrue(Files.isDirectory(WIKI_DIR), "docs/wiki directory must exist");
        Map<Domain, String> domainPages = domainToWikiPage();

        Map<String, String> pageContent = new LinkedHashMap<>();
        try (Stream<Path> walk = Files.list(WIKI_DIR)) {
            for (Path p :
                    walk.filter(f -> f.toString().endsWith(".md")).sorted().toList()) {
                pageContent.put(p.getFileName().toString(), Files.readString(p, StandardCharsets.UTF_8));
            }
        }

        // 1. Collect all feature headings across Opt-*.md pages
        Map<String, String> documentedFeaturesToPage = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : pageContent.entrySet()) {
            if (!entry.getKey().startsWith("Opt-")) {
                continue;
            }
            Matcher m = FEATURE_HEADING.matcher(entry.getValue());
            while (m.find()) {
                String fid = m.group(1);
                String prev = documentedFeaturesToPage.put(fid, entry.getKey());
                assertTrue(prev == null, "Duplicate wiki heading for feature '" + fid + "' in " + entry.getKey());
            }
        }

        // 2. Verify 1:1 match with FeatureRegistry.all() and correct domain page + mixin citations
        Set<String> registryIds = new LinkedHashSet<>();
        List<String> errors = new ArrayList<>();
        for (FeatureDef f : FeatureRegistry.all()) {
            registryIds.add(f.id());
            String expectedPage = domainPages.get(f.domain());
            if (expectedPage == null) {
                errors.add("No wiki page mapped for domain " + f.domain() + " (feature " + f.id() + ")");
                continue;
            }
            String actualPage = documentedFeaturesToPage.get(f.id());
            if (!expectedPage.equals(actualPage)) {
                errors.add("Feature '" + f.id() + "' expected in " + expectedPage + " but found in " + actualPage);
                continue;
            }
            String content = pageContent.get(expectedPage);
            for (String mixin : f.mixins()) {
                String mixinPath = "src/main/java/com/ijwfps/mixin/" + mixin.replace('.', '/') + ".java";
                if (!content.contains(mixinPath)) {
                    errors.add("Missing mixin citation '" + mixinPath + "' in " + expectedPage + " for " + f.id());
                }
            }
        }

        // 3. Ensure no retired / phantom feature IDs remain in Opt-*.md
        for (Map.Entry<String, String> e : documentedFeaturesToPage.entrySet()) {
            if (!registryIds.contains(e.getKey())) {
                errors.add("Phantom/retired feature heading '" + e.getKey() + "' in " + e.getValue());
            }
        }

        // 4. Verify Feature-Index.md lists exact 70 features with valid page & GitHub anchor slugs
        String indexContent = pageContent.get("Feature-Index.md");
        assertTrue(indexContent != null, "Feature-Index.md must exist");
        Map<String, String> indexedFeatures = new LinkedHashMap<>();
        Matcher im = INDEX_ROW_LINK.matcher(indexContent);
        while (im.find()) {
            String fid = im.group(1);
            String slug = im.group(2);
            String anchor = im.group(3);
            indexedFeatures.put(fid, slug + ".md#" + anchor);
            String expectedAnchor = fid.replace(".", "");
            if (!expectedAnchor.equals(anchor)) {
                errors.add("Feature-Index.md anchor mismatch for " + fid + ": got #" + anchor + ", expected #"
                        + expectedAnchor);
            }
        }
        assertEquals(registryIds, indexedFeatures.keySet(), "Feature-Index.md must match FeatureRegistry 1:1");
        for (FeatureDef f : FeatureRegistry.all()) {
            String expected = domainPages.get(f.domain()) + "#" + f.id().replace(".", "");
            assertEquals(expected, indexedFeatures.get(f.id()), "Wrong target link in Feature-Index.md for " + f.id());
        }

        assertTrue(errors.isEmpty(), "Wiki feature/mixin parity errors:\n" + String.join("\n", errors));
    }

    @Test
    void allWikiLinksSourcePathsAndManifestMetadataAreValid() throws IOException {
        Set<String> validSlugs = new LinkedHashSet<>();
        Map<String, String> pageContent = new LinkedHashMap<>();
        try (Stream<Path> walk = Files.list(WIKI_DIR)) {
            for (Path p :
                    walk.filter(f -> f.toString().endsWith(".md")).sorted().toList()) {
                String fname = p.getFileName().toString();
                validSlugs.add(fname.substring(0, fname.length() - 3));
                pageContent.put(fname, Files.readString(p, StandardCharsets.UTF_8));
            }
        }

        List<String> errors = new ArrayList<>();
        for (Map.Entry<String, String> entry : pageContent.entrySet()) {
            String file = entry.getKey();
            String text = entry.getValue();

            // Check internal wiki links resolve to an existing flat slug (ignoring code examples)
            String linkScanText = INLINE_CODE_LINK
                    .matcher(FENCED_CODE_BLOCK.matcher(text).replaceAll(""))
                    .replaceAll("");
            Matcher lm = MARKDOWN_LINK.matcher(linkScanText);
            while (lm.find()) {
                String target = lm.group(1);
                if (target.startsWith("http://") || target.startsWith("https://") || target.startsWith("#")) {
                    continue;
                }
                String slug = target.contains("#") ? target.substring(0, target.indexOf('#')) : target;
                if (slug.endsWith(".md") || slug.contains("/")) {
                    errors.add(file + ": non-flat GitHub Wiki link '" + target + "'");
                } else if (!validSlugs.contains(slug)) {
                    errors.add(file + ": broken internal wiki link '" + target + "'");
                }
            }

            // Check every cited Java source path exists on disk
            Matcher sm = SOURCE_PATH.matcher(text);
            while (sm.find()) {
                String srcRel = sm.group(1);
                if (!Files.isRegularFile(Path.of(srcRel))) {
                    errors.add(file + ": cited source file does not exist: " + srcRel);
                }
            }
        }

        // Verify Compatibility page documents all declared breaks & verified SemVer ranges
        String compat = pageContent.get("Compatibility-and-Recommended-Stack.md");
        assertTrue(compat != null, "Compatibility-and-Recommended-Stack.md must exist");
        try (InputStream is = WikiSyncHygieneTest.class.getResourceAsStream("/fabric.mod.json")) {
            assertTrue(is != null, "fabric.mod.json must be readable");
            JsonObject modJson = JsonParser.parseReader(new InputStreamReader(is, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            JsonObject breaks = modJson.getAsJsonObject("breaks");
            for (String brokenMod : breaks.keySet()) {
                if (!compat.contains("`" + brokenMod + "`")) {
                    errors.add("Compatibility wiki page missing declared breaks entry: " + brokenMod);
                }
            }
        }
        for (String range : List.of(
                FeatureRegistry.SODIUM_VERIFIED_RANGE,
                FeatureRegistry.MORECULLING_VERIFIED_RANGE,
                FeatureRegistry.LITHIUM_VERIFIED_RANGE,
                FeatureRegistry.MODERNFIX_VERIFIED_RANGE,
                FeatureRegistry.FRAPI_VERIFIED_RANGE)) {
            if (!compat.contains(range)) {
                errors.add("Compatibility wiki page missing verified range: " + range);
            }
        }

        assertTrue(errors.isEmpty(), "Wiki link/path/manifest errors:\n" + String.join("\n", errors));
    }
}
