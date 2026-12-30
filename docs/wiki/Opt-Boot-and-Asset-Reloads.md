# Boot & Asset Reloads (Domain D1)

Domain **D1** targets cold startup and live resource reloads (`F3 + T`). Even with `ModernFix` installed, vanilla Minecraft still ran an eager 65,536-codepoint font warm-up loop and allocated heavy temporary queues/buffers during texture mipmapping, alpha solidification, and panorama copying.

## Features on This Page (`2` Features · `6` Client Mixins)

| Feature ID | Risk | RFC | Active on 17-Mod Stack | Summary |
|---|---|---|---|---|
| [`assets.font_reload_lazy_fix`](#assetsfont_reload_lazy_fix) | `R2` | `RFC-037` | Active | Keeps `ModernFix` `LazyGlyphProvider` truly lazy across font reload `prepare`/`apply` + static Unihex table |
| [`assets.texture_mipmap_copy_fast`](#assetstexture_mipmap_copy_fast) | `R1` | `RFC-038` | Active | Row-cached `alphaTestCoverage`, flat-queue `TextureUtil.solidify`, and `memCopy` `NativeImage.copyRect` |

---

## `assets.font_reload_lazy_fix`

> **Quick Summary (Plain English):** Stops Minecraft from decompressing and scanning tens of thousands of unused Unicode font glyphs every time the game boots or reloads resource packs—preserving `ModernFix`'s lazy font loading end-to-end and pre-allocating small Unihex glyph metadata records.

| Property | Value |
|---|---|
| **Feature ID** | `assets.font_reload_lazy_fix` |
| **Domain / Risk Band** | `D1` (`d1`) · `R2` (`RFC-037`) |
| **Environment** | Client only |
| **Companion Conditions** | Always active (interoperates seamlessly with `ModernFix` `LazyGlyphProvider`) |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
During resource reload `prepare()`, `FontManager.finalizeProviderLoading` loops across all 65,536 BMP codepoints calling `getGlyph()` on every provider as a warm-up. Then, during `apply()` on the main Render thread, `FontSet.selectProviders` iterates every provider's `getSupportedGlyphs()` and fetches every glyph again solely to populate `glyphsByWidth`—a lookup table only ever read by `FontSet.getRandomGlyph()` when rendering `§k` obfuscated text. Meanwhile, `UnihexProvider.Glyph.info()` allocates a fresh anonymous `GlyphInfo` object every time it is queried.

### Why That Is Slow
Phase 1 JEP 520 profiling on `W12_startup_reload` identified font loading as the **#1 reload bottleneck**: `16` calls to `FontManager.finalizeProviderLoading` took **`679.3 ms`**, causing `8.35%` monitor contention inside `ModernFix`'s `LazyGlyphProvider.getGlyphProvider` (forcing eager Unihex decompression across parallel workers), `3.29%` serial Render-thread time in `FontSet.selectProviders`, and `14.3 MiB` of `UnihexProvider$Glyph.info` allocations.

### How IJWFPS Improves It
1. **Skips Redundant 65K Warm-Up:** `FontManagerFinalizeFastMixin` skips the throwaway 65,536-codepoint loop (still prepending the fallback provider) whenever all providers are pure in-memory (`BitmapProvider`, `UnihexProvider`, `SpaceProvider`, `AllMissingGlyphProvider`) or `ModernFix`'s `LazyGlyphProvider`.
2. **Defers `glyphsByWidth` Until First `§k` Render:** `FontSetSelectFastMixin` skips eager `glyphsByWidth` population during `selectProviders` when all selected providers are lazy-safe, building the width table lazily on the first `FontSet.getRandomGlyph()` call. This keeps `ModernFix` `LazyGlyphProvider` genuinely lazy across both `prepare()` and `apply()`.
3. **Static Unihex `GlyphInfo` Table:** `UnihexGlyphInfoFastMixin` and `UnihexGlyphInfoTable` return pre-allocated immutable `FixedUnihexGlyphInfo` singletons from a static `GlyphInfo[33]` array for glyph widths `0..32`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d1_boot/font_reload_lazy_fix/FontManagerFinalizeFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d1_boot/font_reload_lazy_fix/FontManagerFinalizeFastMixin.java) (`@Inject(HEAD, cancellable=true)` on `FontManager#finalizeProviderLoading`)
  - [`src/main/java/com/ijwfps/mixin/d1_boot/font_reload_lazy_fix/FontSetSelectFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d1_boot/font_reload_lazy_fix/FontSetSelectFastMixin.java) (`@Overwrite selectProviders`, `@Inject(HEAD)` on `getRandomGlyph`, `resetTextures`, `close`)
  - [`src/main/java/com/ijwfps/mixin/d1_boot/font_reload_lazy_fix/UnihexGlyphInfoFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d1_boot/font_reload_lazy_fix/UnihexGlyphInfoFastMixin.java) (`@Overwrite UnihexProvider$Glyph#info`)
- **Core Helpers:** [`src/main/java/com/ijwfps/core/assets/UnihexGlyphInfoTable.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/assets/UnihexGlyphInfoTable.java)
- **Vanilla Parity & Safety Guards:**
  - `TrueTypeGlyphProvider` and any unknown/modded `GlyphProvider` fall back cleanly to vanilla's eager warm-up and eager `selectProviders` scan.
  - `resetTextures()` and `close()` clear deferred provider lists so zero old font providers leak across `F3 + T` reloads.
  - First `§k` render populates `glyphsByWidth` identically to vanilla. Widths outside `0..32` allocate a fresh `FixedUnihexGlyphInfo` with exact vanilla advance (`width / 2 + 1`), `0.5F` shadow, and `0.5F` bold offset.
- **Covering Tests:** [`src/test/java/com/ijwfps/M5FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M5FeaturesParityTest.java) (`rfc037UnihexGlyphInfoTableMatchesVanilla`), Layer 5A `2×` live `F3 + T` reload verification.

</details>

### Measured Impact
- **M5 Isolated LOO (`W12_startup_reload`, `n = 2`):** **`+8.13%` faster reload (`WIN_99`)** (`669.25 → 614.83 ms`, 95% KJ CI `[+7.26%, +9.00%]`), cold boot **`-224 ms`**, reload allocations **`-52.3 MiB` (`-25.9%`)**, worker CPU **`-16.9%`**.
- **Final V4 Release (`W12_startup_reload`, `n = 5`, `STACK_NO_IJW → STACK_V4`):** First reload `700.4 → 655.6 ms` (`-6.4%`), reload allocations **`207.6 → 164.6 MiB` (`-20.7%`)**, reload worker CPU **`-23.3%`**.

---

## `assets.texture_mipmap_copy_fast`

> **Quick Summary (Plain English):** Speeds up image processing during startup and resource reloads—calculating cutout alpha coverage, filling transparent pixel colors for clean mipmaps, and copying atlas/panorama regions using direct native memory operations with zero temporary allocations.

| Property | Value |
|---|---|
| **Feature ID** | `assets.texture_mipmap_copy_fast` |
| **Domain / Risk Band** | `D1` (`d1`) · `R1` (`RFC-038`) |
| **Environment** | Client only |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
During texture atlas stitching and mipmap generation:
1. `MipmapGenerator.alphaTestCoverage` reads every pixel's alpha 4× via `getPixel`, converts to float, and runs all 16 bilinear subsamples per 2×2 cell—even when all four corner pixels are completely opaque or completely transparent.
2. `TextureUtil.solidify` runs a flood-fill over transparent pixels using `IntArrayFIFOQueue` (repeatedly growing/shrinking) plus two separate `int[]` arrays and per-pixel `getPixelABGR`/`setPixelABGR` bounds checks.
3. `NativeImage.copyRect` copies pixels one integer at a time inside nested loops with repeated format/bounds checks (`6.29M` per-pixel checks on panorama images).

### Why That Is Slow
Phase 1 JEP 520 profiling on `W12_startup_reload` measured `18,994` calls to `alphaTestCoverage` (`76.0 ms`, `2.78%` self / `6.08%` incl), `TextureUtil.solidify` (`2.02%` self + `19.6 MiB` `IntArrayFIFOQueue` churn), and `NativeImage.copyRect` (`60.9 ms`, `1.77%` self).

### How IJWFPS Improves It
`TextureFastOps` uses bounded thread-local scratch buffers (capped at `4,096`-pixel rows / `65,536` pixels) and direct LWJGL `MemoryUtil` access on RGBA `NativeImage` buffers:
1. **Row-Cached `alphaTestCoverage`:** Reads alpha bytes once per row via a 256-entry `alphaLut` (keyed by `Float.floatToRawIntBits(alphaScale)`) and short-circuits fully transparent (`coverage += 0`) or fully opaque (`coverage += 1.0F`) 2×2 cells using a conservative 2-ULP float guard before running the 16-subsample loop.
2. **Flat-Queue `solidify`:** Uses a single `nearestAbgr[]` array (where non-zero encodes visited, since opaque seeds have non-zero alpha) plus a flat pre-sized `int[]` queue, with instant fast paths for all-transparent (`MemoryUtil.memSet`) and all-opaque images.
3. **Bulk `memCopy` `copyRect`:** Copies full-width non-flipped regions with a single `MemoryUtil.memCopy`, and sub-rects or vertically flipped (`swapY`) copies row-by-row with `MemoryUtil.memCopy`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d1_boot/texture_mipmap_copy_fast/MipmapGeneratorFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d1_boot/texture_mipmap_copy_fast/MipmapGeneratorFastMixin.java) (`@Inject(HEAD, cancellable=true)` on `MipmapGenerator#alphaTestCoverage`)
  - [`src/main/java/com/ijwfps/mixin/d1_boot/texture_mipmap_copy_fast/TextureUtilSolidifyFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d1_boot/texture_mipmap_copy_fast/TextureUtilSolidifyFastMixin.java) (`@Inject(HEAD, cancellable=true)` on `TextureUtil#solidify`)
  - [`src/main/java/com/ijwfps/mixin/d1_boot/texture_mipmap_copy_fast/NativeImageCopyRectFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d1_boot/texture_mipmap_copy_fast/NativeImageCopyRectFastMixin.java) (`@Inject(HEAD, cancellable=true)` on `NativeImage#copyRect`)
- **Core Helpers:** [`src/main/java/com/ijwfps/core/assets/TextureFastOps.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/assets/TextureFastOps.java)
- **Vanilla Parity & Safety Guards:**
  - All three hooks require `format == NativeImage.Format.RGBA && pixels != 0L` (non-RGBA or closed images fall back to vanilla).
  - `alphaTestCoverage` applies conservative 2-ULP min/max bounds (`Math.nextDown`/`Math.nextUp`), verified 0-ULP bit-exact (`Float.floatToRawIntBits`).
  - `solidify` seeds opaque pixels in exact `(x outer, y inner)` order and visits 4-neighbors in exact `{+1,0}, {-1,0}, {0,+1}, {0,-1}` order for pixel-exact equidistant tie-breaking.
  - `copyRect` validates bounds upfront and falls back cleanly to vanilla whenever `swapX == true` or source/target rectangles overlap on the same `NativeImage`.
- **Covering Tests:** [`src/test/java/com/ijwfps/M5FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M5FeaturesParityTest.java) (`rfc038AlphaTestCoverageMatchesVanillaBitExact` — 400 `jqwik` tries; `rfc038SolidifyMatchesVanillaBitExact` — 400 `jqwik` tries; `rfc038CopyRectMatchesVanillaBitExact` — 200 `jqwik` tries).

</details>

### Measured Impact
- **JMH Microbenchmarks (`M5MicroBenchmarks`, `-prof gc`):**
  - `solidify16`: `2.805 → 0.635 µs/op` (**`4.42×` faster**, `6,280 → 0 B/op`)
  - `copyRect256`: `20.371 → 3.952 µs/op` (**`5.15×` faster**, `0 B/op`)
  - `alphaTestCoverage16`: `4.497 → 2.497 µs/op` (**`1.80×` faster**, `0 B/op`)
- **M5 Isolated LOO (`W12_startup_reload`, `n = 2`):** **`-73%` (`3.7×`) texture-reload JFR CPU samples** (`11.0 → 3.0`), **`-10.5%`** reload worker CPU (wall-clock `+0.22%` within noise on 24-core host because texture prep runs off the critical path; retained at `R1`).

---

## `boot.parallel_mipmaps_and_atlas_upload`

> **Quick Summary (Plain English):** Generates sprite mipmaps and packs static atlas sprites in parallel on background reload workers, then uploads each mip level directly from one contiguous staging buffer instead of creating and blitting thousands of temporary GPU textures on the main thread.

| Property | Value |
|---|---|
| **Feature ID** | `boot.parallel_mipmaps_and_atlas_upload` |
| **Domain / Risk Band** | `D1` (`d1`) · `R3` (**`V5-RFC-011`**, V5 Milestone M4) |
| **Environment** | Client only |
| **Companion Conditions** | Always active; exact-class allowlist automatically falls back for custom `SpriteContents` subclasses |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
`SpriteLoader.stitch` calls `increaseMipLevel` serially for every sprite in one async task, and `TextureAtlas.uploadInitialContents` allocates a temporary `GpuTexture`, uploads every mip, creates texture views, draws `ANIMATE_SPRITE_BLIT`, and destroys the temporary texture for every single static sprite synchronously on the main thread.

### Why That Is Slow
Serial mipmap generation leaves worker cores idle during boot/reload, and creating/blitting/destroying ~2,000 temporary GPU textures + ~10,000 views/draws stalls the main thread for hundreds of milliseconds per reload.

### How IJWFPS Improves It
`FastAtlasBuilder` partitions `SpriteLoader.stitch` mipmap generation into dynamic work-stealing chunks (batch size 8) across the reload `Executor`, immediately pre-packs all eligible static sprites across all mip levels (`0..maxMipLevel`) in parallel into one contiguous OS-zeroed off-heap `PrepackedAtlas` buffer with bit-exact `CLAMP_TO_EDGE + NEAREST` padding borders (still off the main thread!), and uploads each mip level on the main thread via 1 `CommandEncoder.writeToTexture` call (`5` calls total) before freeing the buffer deterministically in `finally` and calling `uploadAnimationFrames()`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d1_boot/parallel_atlas/SpriteLoaderParallelMipmapMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d1_boot/parallel_atlas/SpriteLoaderParallelMipmapMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d1_boot/parallel_atlas/TextureAtlasDirectUploadMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d1_boot/parallel_atlas/TextureAtlasDirectUploadMixin.java)
- **Engine:** [`FastAtlasBuilder.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/engine/assets/FastAtlasBuilder.java) (guarded by `SwitchPointCircuitBreaker` and `Cleaner` safety net).

</details>
