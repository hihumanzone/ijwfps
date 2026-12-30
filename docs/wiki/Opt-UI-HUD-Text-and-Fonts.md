# UI, HUD, Text & Fonts (Domain D7)

Domain **D7** targets Minecraft's heaviest CPU and heap-allocation hotspots in HUD overlays, F3 debug screens, glowing signs, tooltips, and inventory item grids.

Its flagship optimization—[`ui.text_outline_single_pass`](#uitext_outline_single_pass) (`RFC-003`), paired with [`ui.font_ascii_cache`](#uifont_ascii_cache) and [`ui.glyph_pose_scratch`](#uiglyph_pose_scratch)—delivers IJWFPS's largest single measured speedup: **`+131.3%` FPS on `W4_text_f3`** (`182.5 → 422.3 FPS` vs. the 16-mod stack, `+152.1%` vs. Vanilla, **`-66.7%` render allocations**) with **`0` differing pixels (`0.000000` NVIDIA FLIP)** against vanilla rendering.

## Features on This Page (`6` Features · `17` Client Mixins)

| Feature ID | Risk | Era / RFC | Active on 17-Mod Stack | Summary |
|---|---|---|---|---|
| [`ui.gui_renderer_cache`](#uigui_renderer_cache) | `R2` | V2/V3 Foundation | Active | Single-entry identity cache for compiled pipelines and full `GpuBuffer.slice()` inside `executeDrawRange` |
| [`compat.sodium.baked_glyph_fast`](#compatsodiumbaked_glyph_fast) | `R2` | V2/V3 Foundation | Active (`sodium 0.9.x`) | Direct whole-glyph `BufferBuilder` emission at `renderChar`/`renderEffect` (eliminates `1.66 GiB` `CallbackInfo`) |
| [`ui.font_ascii_cache`](#uifont_ascii_cache) | `R1` | **`RFC-001`** (M1) | Active | Identity short-circuit on `FontDescription.equals` + reload-cleared `BakedGlyph[256]` ASCII L1 cache |
| [`ui.glyph_pose_scratch`](#uiglyph_pose_scratch) | `R1` | **`RFC-002`** (M1) | Active | Direct 2D `Matrix3x2fc` GUI glyph emission (zero `Matrix4f` alloc) + reusable `GuiRenderer.prepareText` visitor |
| [`ui.text_outline_single_pass`](#uitext_outline_single_pass) | `R2` | **`RFC-003`** (M1) | Active | Single-pass `FormattedCharSequence` decode + batched direct 8× sign outline emission (`+90.5%` isolated FPS) |
| [`ui.item_render_state_pool`](#uiitem_render_state_pool) | `R2` | **`RFC-004`** (M1) | Active | Frame-scoped pool for `TrackingItemStackRenderState` with key-copy-on-miss `SafeListKeyMap` (`-8.8%` GUI allocs) |

---

## `ui.gui_renderer_cache`

> **Quick Summary (Plain English):** Caches the last compiled render pipeline and full vertex buffer slice during each GUI draw range so back-to-back UI batches sharing the same pipeline or buffer skip redundant lookups and wrapper allocations.

| Property | Value |
|---|---|
| **Feature ID** | `ui.gui_renderer_cache` |
| **Domain / Risk Band** | `D7` (`d7`) · `R2` (V2/V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
Inside `GuiRenderer.executeDrawRange`, every draw call in `executeDraw` calls `RenderSystem.getCompiledPipeline(pipeline, subpass)` and `vertexBuffer.slice()` even across consecutive GUI batches sharing the exact same `RenderPipeline`, `Subpass`, and `GpuBuffer`.

### Why That Is Slow
Repeats backend compiled-pipeline lookups and allocates fresh transient `GpuBufferSlice` objects on every GUI draw batch.

### How IJWFPS Improves It
Stores five single-entry identity-cache fields (`lastPipeline`, `lastSubpass`, `lastCompiledPipeline`, `lastVertexBuffer`, `lastVertexSlice`) on `GuiRenderer`, returning immediately on pointer equality (`==`) and clearing all five fields at both `HEAD` and `RETURN` of `executeDrawRange`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d7_ui/gui_renderer_cache/GuiRendererMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/gui_renderer_cache/GuiRendererMixin.java) (`@Inject(HEAD/RETURN)` on `executeDrawRange`, `@Redirect`s on `getCompiledPipeline` and `slice` inside `executeDraw`)
- **Vanilla Parity & Safety Guards:**
  - Cache lifetime is strictly confined to a single `executeDrawRange` invocation—all 5 fields are nulled at entry and exit so closed/recreated `GpuBuffer`s or reloaded pipelines are never retained across passes or frames.
  - Non-destructive `@Redirect`s.
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java), [`src/test/java/com/ijwfps/DifferentialPropertiesTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/DifferentialPropertiesTest.java).

</details>

### Measured Impact
- **Jointly Measured (V3/V4 UI Baseline):** Contributes jointly to V4 release `W4_gui_tooltip` (`638.9 → 944.5 FPS`, `+47.8%`, `1%` low `+64.0%`, render allocs `-23.1%`) and `W4_text_f3` (`182.5 → 422.3 FPS`, `+131.3%`).

---

## `compat.sodium.baked_glyph_fast`

> **Quick Summary (Plain English):** Intercepts glyph and underline/strikethrough rendering one level above Sodium's per-quad hook so a bold shadowed character reserves all 1–4 quads straight into `BufferBuilder` in one call—eliminating over 1.6 GiB of `CallbackInfo` allocations.

| Property | Value |
|---|---|
| **Feature ID** | `compat.sodium.baked_glyph_fast` |
| **Domain / Risk Band** | `D7` (`d7`) · `R2` (V2/V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Requires `sodium` (`>=0.9.0 <0.10.0`) |
| **Dependencies (`dependsOn`)** | [`render.direct_buffer_access`](Opt-Core-Rendering-and-Staging#renderdirect_buffer_access) |

### How Vanilla / Companion Mods Behave
`BakedSheetGlyph.renderChar` emits 1–4 quads (shadow, bold shadow, main, bold main) by calling `BakedSheetGlyph.render(...)` per quad; `renderEffect` calls `buildEffect(...)` 1–2 times. Sodium's `BakedGlyphMixin` injects cancellably at `HEAD` of `render` and `buildEffect`, converting `VertexConsumer`, pushing `MemoryStack`, writing 1 quad, and calling `writer.sodium$push` separately for each quad.

### Why That Is Slow
In the V3 profiling study (`V3_PERFORMANCE_REPORT.md`), Sodium's cancellable `@Inject` on `BakedSheetGlyph.render` allocated **`1,661.2 MB`** of `CallbackInfo` (`94.6%` of all `1,755.3 MB` Tour `CallbackInfo`), plus up to `4×` `VertexConsumerUtils.convertOrLog`, `MemoryStack` `ThreadLocal.get`, and staging copies per bold shadowed character.

### How IJWFPS Improves It
Overwrites the upstream callers `renderChar` and `renderEffect` (bypassing `render()`/`buildEffect()` and Sodium's cancellable hooks). Resolves `VertexBufferWriter` once, computes total quads (`1–4` chars, `1–2` effects; `112` bytes/quad), and emits directly into `ByteBufferBuilder` via a single `ijwfps$reserveRawDirect(vertCount, GlyphVertex.FORMAT)` call—falling back cleanly to a single cached `RenderThreadStack` push or plain `VertexConsumer.addVertex` for wrapped consumers.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d7_ui/sodium_baked_glyph_fast/SodiumBakedGlyphFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/sodium_baked_glyph_fast/SodiumBakedGlyphFastMixin.java) (`priority = 1100`, `@Overwrite renderChar`, `@Overwrite renderEffect`)
- **Core Helpers & Bridges:** `RenderThreadStack`, `DirectBufferBuilderAccess`.
- **Vanilla Parity & Safety Guards:**
  - Exact parity for italic shear (`shearTop`/`shearBottom`), bold thickness (`0.1F`), `zFighter = flat ? 0.0F : 0.001F`, shadow depth (`0.03F`), and `ColorARGB.toABGR`.
  - Falls back cleanly whenever `ijwfps$reserveRawDirect` returns `0L`; strictly version-gated to `sodium >=0.9.0 <0.10.0`.
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java), golden frame `golden_w4_text.png` (`0` differing pixels).

</details>

### Measured Impact
- **V3 Profiling (`V3_PERFORMANCE_REPORT.md`):** Eliminated **`1,661.2 MB`** of `BakedSheetGlyph.render` `CallbackInfo` allocations (`94.6%` of Tour `CallbackInfo`).
- **Final V4 Release:** Remains active for external `renderChar`/`renderEffect` callers while [`ui.glyph_pose_scratch`](#uiglyph_pose_scratch) and [`ui.text_outline_single_pass`](#uitext_outline_single_pass) handle GUI and `TextFeatureRenderer` hot paths directly.

---

## `ui.font_ascii_cache`

> **Quick Summary (Plain English):** Adds an instant 256-entry L1 lookup table for standard ASCII characters on each font set (cleared automatically on resource reloads) and checks font identity by pointer before running `Identifier.equals`.

| Property | Value |
|---|---|
| **Feature ID** | `ui.font_ascii_cache` |
| **Domain / Risk Band** | `D7` (`d7`) · `R1` (**`RFC-001`**, Milestone M1) |
| **Environment** | Client only |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
Every font lookup checks `FontDescription.equals(Object)` (running full `Identifier.equals` even on singleton `FontDescription.DEFAULT`), then `FontSet.Source.getGlyph(int)` walks a 2-level `CodepointMap`, `SelectedGlyphs`, and bimorphic `DelayedBake` / `Supplier.get()`.

### Why That Is Slow
Baseline JFR on `W4_text_f3` measured `FontSet$Source.getGlyph` at **`5.78%` self CPU** plus `Font.getGlyph` at `1.33%` self (`6.97%` inclusive) across `260,400` `TextFeatureRenderer.renderText` calls per 3 seconds.

### How IJWFPS Improves It
1. **Identity Short-Circuit:** Checks `instance == other` ahead of `FontDescription.equals` inside `FontManager$CachedFontProvider.glyphs`.
2. **Reload-Safe 256-Entry ASCII Array:** Attaches two `BakedGlyph[256]` tables (`1 KiB` each) from `FontSet` onto `anyGlyphs` and `nonFishyGlyphs` (`FontSet.Source`). Codepoints `0..255` (`(codepoint & ~0xFF) == 0`) hit in `O(1)`, and `FontSetAsciiCache.ijwfps$getAsciiCached(int)` lets [`ui.text_outline_single_pass`](#uitext_outline_single_pass) read them directly with zero `CallbackInfoReturnable`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d7_ui/font_ascii_cache/CachedFontProviderMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/font_ascii_cache/CachedFontProviderMixin.java) (`@WrapOperation` on `FontDescription.equals`)
  - [`src/main/java/com/ijwfps/mixin/d7_ui/font_ascii_cache/FontSetAsciiMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/font_ascii_cache/FontSetAsciiMixin.java) (`<init>` attach, `resetTextures` clear)
  - [`src/main/java/com/ijwfps/mixin/d7_ui/font_ascii_cache/FontSetSourceAsciiMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/font_ascii_cache/FontSetSourceAsciiMixin.java) (`FontSetAsciiCache`, `getGlyph` HEAD/RETURN)
- **Bridges:** [`src/main/java/com/ijwfps/bridge/render/FontSetAsciiCache.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/FontSetAsciiCache.java)
- **Vanilla Parity & Safety Guards:**
  - Both arrays are zeroed via `Arrays.fill(..., null)` at `HEAD` of `FontSet.resetTextures()`, covering `F3 + T` reloads as well as Force Unicode and Japanese Variants toggles.
  - Non-ASCII / negative codepoints bypass untouched to vanilla `CodepointMap`; null glyph returns are never cached; zero `@Overwrite`s.
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java), Layer 3A `golden_w4_text.png` (`0` diff pixels), Layer 5A `2×` reload.

</details>

### Measured Impact
- **M1 Isolated LOO (`M1_GATE4_REPORT.md`, `W4_text_f3`):** Saved **`-9 MiB/s`** render allocations on its own (`556 → 547 MiB/s`) and acts as the `O(1)` lookup foundation consumed directly by [`ui.text_outline_single_pass`](#uitext_outline_single_pass) in M1 Gate 4 (`+111.67%` Avg FPS, `-65.7%` allocs on `W4_text_f3`).

---

## `ui.glyph_pose_scratch`

> **Quick Summary (Plain English):** Renders 2D HUD and GUI text directly from its 2D `Matrix3x2fc` pose instead of allocating a fresh 4×4 `Matrix4f` for every character, and reuses a single glyph visitor across `GuiRenderer.prepareText`.

| Property | Value |
|---|---|
| **Feature ID** | `ui.glyph_pose_scratch` |
| **Domain / Risk Band** | `D7` (`d7`) · `R1` (**`RFC-002`**, Milestone M1) |
| **Environment** | Client only |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | [`render.direct_buffer_access`](Opt-Core-Rendering-and-Staging#renderdirect_buffer_access) |

### How Vanilla Behaves
`GlyphRenderState.buildVertices` allocates `new Matrix4f().mul(this.pose)` on every single GUI character or underline/strikethrough effect to promote a 2D `Matrix3x2fc` into a 4×4 `Matrix4f`, then runs full 3D matrix multiplications. `GuiRenderer.prepareText()` also allocates an anonymous `Font.GlyphVisitor` and capturing consumer per text state.

### Why That Is Slow
Baseline JFR on `W4_text_f3` measured **`396.8 MiB/trial`** of `Matrix4f` allocations inside `GlyphRenderState.buildVertices` alone (more than half of the `782.2 MiB` total `Matrix4f` churn), plus wasted 3D matrix math where Z components are zero.

### How IJWFPS Improves It
1. **Direct 2D `Matrix3x2fc` Emission:** Marks `BakedSheetGlyph$GlyphInstance` and `EffectInstance` with `SafePoseRenderable`. `GlyphRenderState.buildVertices` routes `SafePoseRenderable` instances straight into `BakedSheetGlyphAccessMixin.ijwfps$renderChar2d` / `ijwfps$renderEffect2d`—computing 2D affine transforms directly from `m00..m21` and writing 24-byte `POSITION_TEX_COLOR` (or 28-byte `POSITION_TEX_LIGHTMAP_COLOR`) quads directly into `BufferBuilder` in one reservation (`0` `Matrix4f` allocation).
2. **Reusable Visitor:** `GuiRenderer.prepareText()` reuses a single `ReusableGuiGlyphVisitor` (implementing both `Font.GlyphVisitor` and `Consumer<GuiTextRenderState>`) and nulls references immediately when `prepareText()` ends.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d7_ui/glyph_pose_scratch/BakedSheetGlyphInstance2dMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/glyph_pose_scratch/BakedSheetGlyphInstance2dMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d7_ui/glyph_pose_scratch/BakedSheetEffectInstance2dMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/glyph_pose_scratch/BakedSheetEffectInstance2dMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d7_ui/glyph_pose_scratch/GlyphRenderStateMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/glyph_pose_scratch/GlyphRenderStateMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d7_ui/glyph_pose_scratch/GuiRendererPrepareTextMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/glyph_pose_scratch/GuiRendererPrepareTextMixin.java)
- **Core Helpers & Bridges:** [`src/main/java/com/ijwfps/core/render/ReusableGuiGlyphVisitor.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/render/ReusableGuiGlyphVisitor.java), [`src/main/java/com/ijwfps/bridge/render/SafePoseRenderable.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/SafePoseRenderable.java), `DirectVertexFormats`, `RenderThreadStack`, `BakedSheetGlyphFastAccess`, `DirectBufferBuilderAccess`.
- **Vanilla Parity & Safety Guards:**
  - Custom modded `TextRenderable`s do not implement `SafePoseRenderable`, so vanilla still allocates a fresh `Matrix4f` for them (safe if a mod retains the matrix).
  - `BakedSheetEffectInstance2dMixin` passes `flat = false` to preserve vanilla `EffectInstance` depth parity.
  - `ReusableGuiGlyphVisitor.clearRefs()` clears `currentPose` and `currentScissor` at the end of `prepareText()` to prevent GC retention.
- **Covering Tests:** [`src/test/java/com/ijwfps/M1FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M1FeaturesParityTest.java) (`rfc002Glyph2dTransformMatchesVanillaMatrix4f` — 300 `jqwik` tries).

</details>

### Measured Impact
- **M1 Isolated LOO (`M1_GATE4_REPORT.md`):**
  - **`W4_gui_tooltip` (`n = 3` paired):** `866.31 → 878.78 FPS` (**`+1.44% [+0.06%, +2.97%]`, `WIN_95`**).
  - **`W4_text_f3`:** `413.2 → 429.0 FPS` (**`+3.8%` FPS**, `1%` low `125.7 → 137.6`, **`+9.5%`**).

---

## `ui.text_outline_single_pass`

> **Quick Summary (Plain English):** Decodes glowing sign and world text **once** instead of 9 separate times, eliminates `Style.withColor` / `TextColor.fromRgb` / `GlyphInstance` allocations, and writes all 8 outline passes plus the main text pass straight into `BufferBuilder` in two bulk reservations—nearly doubling dense-text FPS with zero pixel differences.

| Property | Value |
|---|---|
| **Feature ID** | `ui.text_outline_single_pass` |
| **Domain / Risk Band** | `D7` (`d7`) · `R2` (**`RFC-003`**, Milestone M1) |
| **Environment** | Client only |
| **Companion Conditions** | Always active (preserves `ImmediatelyFast`'s `fast_text_lookup` redirect) |
| **Dependencies (`dependsOn`)** | [`render.direct_buffer_access`](Opt-Core-Rendering-and-Staging#renderdirect_buffer_access) |

### How Vanilla Behaves
`TextFeatureRenderer.renderText` builds intermediate `PreparedTextBuilder` lists of `GlyphInstance` and effect objects. When `outlineColor != 0` (such as glowing signs), `Font.prepare8xTextOutline` decodes the `FormattedCharSequence` **8 separate times** (9× total including the main pass), allocating `Style.withColor(outlineColor)`, `TextColor.fromRgb(outlineColor)`, `GlyphInstance`, and discarded underline/strikethrough effects on every character of every pass.

### Why That Is Slow
Baseline JEP 520 on `W4_text_f3` measured `260,400` calls/3s to `TextFeatureRenderer.renderText` (**`1,744.7 ms` = `58.2%` of the Render thread!**) and `Font.prepare8xTextOutline` (`1,119.7 ms` = `37.3%`), allocating **`5,606.7 MiB`** in `Style.withColor`, **`5,566.3 MiB`** in `BakedSheetGlyph.createGlyph`, **`2,627.8 MiB`** in `TextColor.fromRgb`, and `1,548.6 MiB` in `Arrays.copyOf`.

### How IJWFPS Improves It
1. **Single-Pass Direct Emitter (`TextFeatureFastEmitter`):** Decodes `FormattedCharSequence` **once** into a Render-thread primitive SoA `Scratch` buffer (leveraging `FontSetAsciiCache` + last-font identity cache), hoists all 12 affine `Matrix4f` coefficients once per string, and for single-sheet runs (`>99%` of ASCII signs) reserves raw `POSITION_TEX_LIGHTMAP_COLOR` vertex memory **once** for all 8 outline passes (`(quadsPerPass × 8) << 2`) and **once** for the main pass (`totalQuads << 2`), writing vertices straight into `ByteBufferBuilder` via `DirectVertexFormats.putWorldGlyphVertex`.
2. **Direct Caller Fast Path (`FontOutlineFastPath`):** For external callers invoking `Font.prepare8xTextOutline` directly, decodes once into a reusable `Collector`, pre-sizes the glyph list (`count × 8`), and feeds `PreparedTextBuilderFastAccess.ijwfps$acceptOutlineChar` without allocating `Style.withColor`, `TextColor.fromRgb`, or discarded effects.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d7_ui/text_outline_single_pass/FontFastOutlineMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/text_outline_single_pass/FontFastOutlineMixin.java) (`@Inject(HEAD, cancellable=true)` on `prepare8xTextOutline`)
  - [`src/main/java/com/ijwfps/mixin/d7_ui/text_outline_single_pass/PreparedTextBuilderFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/text_outline_single_pass/PreparedTextBuilderFastMixin.java) (`PreparedTextBuilderFastAccess`)
  - [`src/main/java/com/ijwfps/mixin/d7_ui/text_outline_single_pass/TextFeatureGlyphRendererMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/text_outline_single_pass/TextFeatureGlyphRendererMixin.java) (`GlyphRendererAccess`)
  - [`src/main/java/com/ijwfps/mixin/d7_ui/text_outline_single_pass/TextFeatureRendererFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/text_outline_single_pass/TextFeatureRendererFastMixin.java) (`@Inject(HEAD, cancellable=true)` on `renderText`)
- **Core Helpers:**
  - [`src/main/java/com/ijwfps/core/render/TextFeatureFastEmitter.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/render/TextFeatureFastEmitter.java)
  - [`src/main/java/com/ijwfps/core/render/FontOutlineFastPath.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/render/FontOutlineFastPath.java)
- **Bridges:**
  - [`src/main/java/com/ijwfps/bridge/render/FontFastAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/FontFastAccess.java)
  - [`src/main/java/com/ijwfps/bridge/render/PreparedTextBuilderFastAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/PreparedTextBuilderFastAccess.java)
  - [`src/main/java/com/ijwfps/bridge/render/GlyphRendererAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/GlyphRendererAccess.java)
  - [`src/main/java/com/ijwfps/bridge/render/TextFeatureBuilderAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/TextFeatureBuilderAccess.java)
- **Vanilla Parity & Safety Guards:**
  - **Thread & reentrancy guards:** Off-thread or reentrant calls return `false` to vanilla; `try/finally` calls `clearRefs()` so font atlases never pin across reloads.
  - **`§k` obfuscated text:** `TextFeatureFastEmitter` aborts to vanilla on obfuscated codepoints; `FontOutlineFastPath` replays vanilla's exact 8-pass RNG sequence while still skipping `Style.withColor`.
  - **Custom glyphs & `ImmediatelyFast`:** Non-`BakedSheetGlyph` custom glyphs abort cleanly to vanilla; acquires `VertexConsumer` exclusively through `TextFeatureRenderer.getVertexBuilder`, preserving `ImmediatelyFast`'s `fast_text_lookup` redirect.
  - **Exact pass order & alpha:** Emits all 8 outline offsets `(-1,-1)..(1,1)` under `DisplayMode.NORMAL`, then switches to `DisplayMode.POLYGON_OFFSET` for main glyphs and effects.
- **Covering Tests:** [`src/test/java/com/ijwfps/M1FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M1FeaturesParityTest.java) (`rfc003TextAndShadowColorMathMatchesVanilla`), Layer 3A golden frame `golden_w4_text.png` (**`0` differing pixels / `0.000000` FLIP** across 100 glowing signs / ~6,400 outlined characters).

</details>

### Measured Impact
- **M1 Isolated LOO (`M1_GATE4_REPORT.md`, `W4_text_f3`):** **`225.2 → 429.0 FPS` (`+90.5%` isolated FPS!)**, `1%` low `90.4 → 137.6` (**`+52.2%`**), render allocs `1,709 → 547 MiB/s` (**`-68.0%`**).
- **Final V4 Release (`W4_text_f3`, `n = 5`, `STACK_NO_IJW → STACK_V4`):** **`182.5 → 422.3 FPS` (`+131.3% [+121.9%, +139.5%]`, `WIN_99`)**, `+152.1%` vs. Vanilla (`167.5 FPS`), `1%` low `72.3 → 134.4` (`+86.0%`), render allocs `1,641.6 → 547.1 MiB/s` (`-66.7%`).

---

## `ui.item_render_state_pool`

> **Quick Summary (Plain English):** Reuses up to 512 GUI item render-state objects per frame from IJWFPS's frame arena instead of allocating fresh `TrackingItemStackRenderState` graphs for every hotbar and inventory slot every frame, while safely snapshotting cache keys only on atlas misses.

| Property | Value |
|---|---|
| **Feature ID** | `ui.item_render_state_pool` |
| **Domain / Risk Band** | `D7` (`d7`) · `R2` (**`RFC-004`**, Milestone M1) |
| **Environment** | Client only |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | [`render.frame_arena`](Opt-Core-Rendering-and-Staging#renderframe_arena) |

### How Vanilla Behaves
`GuiGraphicsExtractor.item(...)` allocates a fresh `TrackingItemStackRenderState` (plus its internal `LayerRenderState[]`, `LayerRenderState`, `Matrix4f`, and `ArrayList modelIdentityElements`) for every rendered GUI item slot every frame, and uses `modelIdentityElements` as a map key in `DynamicAtlasAllocator` and `GuiRenderer.oversizedItemRenderers`.

### Why That Is Slow
Baseline JFR on `W4_gui_tooltip` measured `ItemStackRenderState.<init>` (`464.9 MiB/trial`) + `LayerRenderState.<init>` (`302.7 MiB/trial`) = `~768 MiB/trial` (`6.5%` of all allocations; `5,047.4 MiB` in V3 Tour), driving GC pauses and `1%` low dips in inventory/GUI screens.

### How IJWFPS Improves It
Pools up to `512` `TrackingItemStackRenderState` objects inside [`IjwfpsRenderFrameArena`](Opt-Core-Rendering-and-Staging#renderframe_arena) (initial `64`, doubling up to `512`, shrinking after `300` low-utilization frames). On `99.9%` atlas/oversized-item cache hits, maps probe with the pooled `List` at zero allocation; only on a genuine cache miss does `SafeListKeyMap` / `DynamicAtlasAllocatorKeyCopyMixin` copy the key via `new ArrayList<>(list)`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d7_ui/item_render_state_pool/GuiGraphicsExtractorItemPoolMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/item_render_state_pool/GuiGraphicsExtractorItemPoolMixin.java) (`@Redirect` on `NEW TrackingItemStackRenderState`)
  - [`src/main/java/com/ijwfps/mixin/d7_ui/item_render_state_pool/TrackingItemStackRenderStateMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/item_render_state_pool/TrackingItemStackRenderStateMixin.java) (`TrackingItemStatePoolAccess` reset)
  - [`src/main/java/com/ijwfps/mixin/d7_ui/item_render_state_pool/DynamicAtlasAllocatorKeyCopyMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/item_render_state_pool/DynamicAtlasAllocatorKeyCopyMixin.java) (`@ModifyArg` on `Map.put` key)
  - [`src/main/java/com/ijwfps/mixin/d7_ui/item_render_state_pool/GuiRendererOversizedKeyCopyMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/item_render_state_pool/GuiRendererOversizedKeyCopyMixin.java) (installs `SafeListKeyMap`)
- **Core Helpers & Bridges:** `IjwfpsRenderFrameArena`, `SafeListKeyMap`, `TrackingItemStatePoolAccess`.
- **Vanilla Parity & Safety Guards:**
  - **Key-copy-on-miss safety:** `SafeListKeyMap` overrides `put`, `putIfAbsent`, and both `computeIfAbsent` overloads to snapshot mutable `List` keys strictly on insertion, preventing key corruption when pooled `modelIdentityElements` lists are cleared at `endFrame()`.
  - **Zero GC retention:** `IjwfpsRenderFrameArena.endFrame()` (in `try/finally`) clears every acquired slot's `LayerRenderState`s and identity list before the next frame.
  - Off-thread, out-of-frame, or overflow (`>= 512` items/frame) calls fall back cleanly to `new TrackingItemStackRenderState()`.
- **Covering Tests:** [`src/test/java/com/ijwfps/M1FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M1FeaturesParityTest.java) (`rfc004SafeListKeyMapAndItemRenderStateArenaProtectAgainstMutation`), [`src/test/java/com/ijwfps/M3ArenasAndPoolsTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M3ArenasAndPoolsTest.java).

</details>

### Measured Impact
- **M1 Isolated LOO (`M1_GATE4_REPORT.md`, `W4_gui_tooltip`):** Render allocations **`321.7 → 293.3 MiB/s` (`-8.8%`)**, `1%` low `216.2 → 220.6` (`+2.0%`).
- **M1 Gate 4 (`W4_gui_tooltip`, `n = 5`, `STACK_350 → STACK_V4`):** Contributed to `1%` low `+16.7%` (`200.1 → 233.5`), CO-p99 `-20.7%`, and render allocations `-23.6%`.

---

## `render.text_pass_uninterleave`

> **Quick Summary (Plain English):** Emits all glowing sign outlines first and all foreground glyphs second when draw reordering is active, stopping glowing signs from repeatedly reopening vertex buffers and keeping zero-copy Vulkan staging active on 100% of frames.

| Property | Value |
|---|---|
| **Feature ID** | `render.text_pass_uninterleave` |
| **Domain / Risk Band** | `D7` (`d7`) · `R2` (**`V5-RFC-007`**, V5 Milestone M3) |
| **Environment** | Client only |
| **Companion Conditions** | Auto-bypasses when an Iris shader pack is active or `Group.canReorder` is false |
| **Dependencies (`dependsOn`)** | [`ui.text_outline_single_pass`](#uitext_outline_single_pass) |

### How Vanilla Behaves
Each glowing sign line alternates `Font.DisplayMode.NORMAL` (8× outline) and `Font.DisplayMode.POLYGON_OFFSET` (foreground) inside `TextFeatureRenderer.buildGroup`. When `Group.canReorder` is true, `Group.getOrAddDraw` merges all `NORMAL` submits into Draw 0 and all `POLYGON_OFFSET` submits into Draw 1, reopening Draw 0 and Draw 1 on every single sign line.

### Why That Is Slow
Reopening Draw 0 on sign line 2 produces `slices.size() > 1` inside `StagedVertexBuffer`, tripping `RFC-040` zero-copy staging's exponential backoff (`240 → 3,600` frames) and forcing `StagedVertexBuffer.uploadDrawsToBuffers` to compact and `memCopy` megabytes of text vertices every frame (`10–14%` of Render-thread self-CPU on `W4_text_f3`).

### How IJWFPS Improves It
When `Group.canReorder == true` and no Iris shader pack is active, `TextFeatureBatchUninterleaver` emits contiguous runs of glowing `Content.Text` submits in two passes (all `NORMAL` outlines, then all `POLYGON_OFFSET` foregrounds + effects), collapsing hundreds of reopened slices into 2 contiguous slices with 100% Class-B draw-stream and Class-C pixel parity.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d7_ui/text_pass_uninterleave/RenderTypeGroupReorderAccessMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/text_pass_uninterleave/RenderTypeGroupReorderAccessMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d7_ui/text_pass_uninterleave/RenderTypeFeatureRendererAccessMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/text_pass_uninterleave/RenderTypeFeatureRendererAccessMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d7_ui/text_pass_uninterleave/TextFeatureUninterleaveMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/text_pass_uninterleave/TextFeatureUninterleaveMixin.java)
- **Core & Bridges:** [`TextFeatureBatchUninterleaver.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/render/TextFeatureBatchUninterleaver.java), [`IjwfpsRenderGroupAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/v5/IjwfpsRenderGroupAccess.java), [`IjwfpsRenderTypeRendererAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/v5/IjwfpsRenderTypeRendererAccess.java), [`IrisShaderStateBridge.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/v5/IrisShaderStateBridge.java).

</details>

---

## `render.retained_sign_text_geometry`

> **Quick Summary (Plain English):** Caches pre-shaped local-space glyph quad arrays for immutable 3D world signs and text so static signs skip string decoding, font lookups, and 8× outline layout every frame, with automatic invalidation on font, atlas, option, and world changes.

| Property | Value |
|---|---|
| **Feature ID** | `render.retained_sign_text_geometry` |
| **Domain / Risk Band** | `D7` (`d7`) · `R4` (**`V5-RFC-008`**, V5 Milestone M3) |
| **Environment** | Client only |
| **Companion Conditions** | Always active; auto-rejects custom mutable `FormattedCharSequence`, `§k`, custom glyphs, and custom `VertexConsumer`s |
| **Dependencies (`dependsOn`)** | [`ui.text_outline_single_pass`](#uitext_outline_single_pass) |

### How Vanilla Behaves
Every frame, Minecraft re-decodes every visible sign line, looks up every glyph in `FontSet`, and recomputes all 8 outline offsets (`~64,800` quads/frame on a 100-sign wall) even though sign text has `Δ/N = 0.00%` frame-to-frame change rate.

### Why That Is Slow
Rebuilding unchanged local-space glyph quads burns `16–18%` of Render-thread self-CPU on dense sign scenes (`W4_text_f3`), chasing `BakedSheetGlyph` object pointers (ZGC load barriers) and recomputing identical local offsets thousands of times per frame.

### How IJWFPS Improves It
`RetainedTextQuadCache` caches immutable compact local-space glyph geometry per vanilla `FormattedCharSequence` line (bounded at `2,048` entries, zero off-heap native memory). For standard planar uniform-height lines (99%+ of vanilla signs), a single interleaved `float[glyphCount * 6]` array (`24 B/glyph`, ~150 KiB total for 100 signs — L2-cache resident on every CPU) drives BOTH the 8× outline pass and the 1× foreground pass at full speed whether the camera is stationary or moving, hoisting line-constant Y transforms out of the character loop and fusing `(light, abgr)` into 64-bit stores with compile-time-verified 100% IEEE-754 bit-exact output. Complex lines (bold, italic, shadows, effects, fractional custom fonts, or multi-sheet Unicode) emit through exact pre-shaped `QuadBatch` primitive arrays. Invalidates completely on every `FontTexture` init/close, `FontManager` reload/option change/close, and client level transition.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d7_ui/retained_sign_text/FontTextureEpochMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/retained_sign_text/FontTextureEpochMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d7_ui/retained_sign_text/FontManagerEpochMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/retained_sign_text/FontManagerEpochMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d7_ui/retained_sign_text/MinecraftTextCacheResetMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d7_ui/retained_sign_text/MinecraftTextCacheResetMixin.java)
- **Engine:** [`src/main/java/com/ijwfps/engine/text/RetainedTextQuadCache.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/engine/text/RetainedTextQuadCache.java) (guarded by `SwitchPointCircuitBreaker`).

</details>
