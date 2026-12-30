# Terrain Meshing & Culling (Domain D5)

Domain **D5** accelerates how chunk geometry is built and how hidden block faces and occluded sections are culled—both in vanilla structures and at the high-frequency companion seams of **Sodium**, **MoreCulling**, and **Lithium**.

In final V4 release benchmarks on `W6_mesh_r5`, Domain D5 cuts per-section meshing latency (`ChunkBuilderMeshingTask.execute`) by **`-29.3%`** (`1,577.7 → 1,115.3 µs/section`, **`+41.5%`** meshing throughput) on top of the full 16-mod stack, lifting live chunk-rebuild FPS from `1,714.1 → 1,913.2 FPS` (`+11.6%`) and `1%` low FPS by `+26.7%`.

## Features on This Page (`11` Features · `21` Mixins: `8` Common + `13` Client)

| Feature ID | Risk | Era / RFC | Active on 17-Mod Stack | Summary |
|---|---|---|---|---|
| [`compat.sodium.block_renderer_lambdas`](#compatsodiumblock_renderer_lambdas) | `R2` | V3 Foundation | Active (`sodium 0.9.x`) | Caches bound method references in `BlockRenderer.<init>` via ASM `postApply` (zero per-block lambda allocs) |
| [`compat.sodium.cloned_chunk_section`](#compatsodiumcloned_chunk_section) | `R2` | V3 Foundation | Active (`sodium 0.9.x`) | Wraps uniform `ZeroBitStorage` sections in a 2-field immutable `IjwfpsUniformContainer` |
| [`compat.sodium.level_slice`](#compatsodiumlevel_slice) | `R2` | V3 Foundation | Active (`sodium 0.9.x`) | Skips 4,096-entry unpack for uniform/null neighbor sections and unpacks only border sub-boxes |
| [`compat.sodium.biome_color_slice`](#compatsodiumbiome_color_slice) | `R2` | V3 Foundation | Active (`sodium 0.9.x`) | Uniform biome-plane `arraycopy` reuse and global single-biome hoisting in `LevelColorCache` |
| [`compat.moreculling.fast_shape_cache`](#compatmorecullingfast_shape_cache) | `R2` | V3 Foundation | Active (`moreculling` + `sodium`) | Fuses Sodium/MoreCulling face-culling seam (zero `CIR` allocs) + zero-alloc 2-way `VoxelShape` identity cache |
| [`meshing.blockstate_dispatch_cache`](#meshingblockstate_dispatch_cache) | `R2` | **`RFC-017`** (M3) | Active | Post-mixin `ClassValue` bitflags on `BlockBehaviour` (0 B on `BlockState`) + lock-free `#moreculling:dont_cull` epoch cache |
| [`compat.moreculling.dispatch_cache`](#compatmorecullingdispatch_cache) | `R2` | **`RFC-017`** (M3) | Active (`moreculling 1.10.x`) | Guards 5 megamorphic `MoreBlockCulling` dispatches in `CullingUtils.shouldDrawSideCulling` via `BlockBehaviour` flags |
| [`world.paletted_subbox_word_unpack`](#worldpaletted_subbox_word_unpack) | `R2` | **`RFC-018`** (M3) | Active | Word-unrolled shift unpackers (`1/2/4/5/6/8`-bit) + direct palette backing-array reads for neighbor sub-boxes |
| [`compat.lithium.palette_array_access`](#compatlithiumpalette_array_access) | `R2` | **`RFC-018`** (M3) | Active (`lithium 0.27.x`) | Read-only backing-array bridge exposing `LithiumHashPalette.entries` to `PalettedSubBoxUnpacker` |
| [`compat.sodium.quad_metadata_fast`](#compatsodiumquad_metadata_fast) | `R3` | **`RFC-019`** (M3) | Active (`sodium 0.9.x`) | Identity fast paths for `RenderType`/`SodiumQuadAtlas` and direct `NormI8` copy in `fromVanillaInternal` |
| [`compat.sodium.directional_visgraph`](#compatsodiumdirectional_visgraph) | `R3` | **`RFC-020`** (M3) | Active (`sodium 0.9.x`) | Zero-alloc thread-local DFS + fixed early-exit bug + single-pass 36-bit `VisibilitySet` write (`3.97×` JMH) |

---

## `compat.sodium.block_renderer_lambdas`

> **Quick Summary (Plain English):** Stops Sodium's block renderer from allocating two new lambda wrapper objects for every single rendered block during chunk meshing by caching them once per worker thread.

| Property | Value |
|---|---|
| **Feature ID** | `compat.sodium.block_renderer_lambdas` |
| **Domain / Risk Band** | `D5` (`d5`) · `R2` (V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Requires `sodium` (`>=0.9.0 <0.10.0`) |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla / Sodium Behaves
Inside a chunk meshing task, Sodium's `BlockRenderer.renderModel` passes two instance-capturing method references (`this::isFaceCulled` and `this::bufferDefaultModel`) into `PlatformModelEmitter.emitModel` on every single block.

### Why That Is Slow
Each capturing `INVOKEDYNAMIC` call allocates a fresh lambda wrapper object on the heap. In V3 Phase 3 profiling, these two lambdas alone allocated **`7,311.6 MB` (`7.14 GiB`)** across a single Tour run.

### How IJWFPS Improves It
Allocates both bound method references once in `BlockRenderer.<init>` into two `@Unique` fields (`ijwfps$cachedPredicate`, `ijwfps$cachedBufferer`), then uses a targeted Layer-2 ASM `postApply` hook (`AsmPostApplyHooks.rewriteBlockRendererLambdas`) to rewrite the two `INVOKEDYNAMIC` instructions in `renderModel` into `GETFIELD` instructions—cutting per-block lambda allocations to zero while leaving `PlatformModelEmitter.emitModel` untouched so companion mods such as `BetterBlockEntities` continue to redirect it cleanly.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/sodium_block_renderer_lambdas/SodiumBlockRendererLambdaMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/sodium_block_renderer_lambdas/SodiumBlockRendererLambdaMixin.java) (`priority = 1100`, `@Inject(RETURN)` on `<init>`)
- **ASM Post-Apply Hook:** [`src/main/java/com/ijwfps/bridge/asm/AsmPostApplyHooks.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/asm/AsmPostApplyHooks.java) (`rewriteBlockRendererLambdas`)
- **Vanilla Parity & Safety Guards:**
  - Each Sodium meshing worker owns its own `BlockRenderer` instance (thread-confined, zero sharing).
  - `AsmPostApplyHooks` checks exact method/field descriptors and logs a `WARN` without modifying bytecode if upstream Sodium changes; auto-disabled outside `sodium >=0.9.0 <0.10.0`.
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java), [`src/test/java/com/ijwfps/DifferentialPropertiesTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/DifferentialPropertiesTest.java).

</details>

### Measured Impact
- **Jointly Measured (V3/V4 Meshing Baseline):** Eliminated **`7,311.6 MB` (`7.14 GiB`)** of Tour `BlockRenderer.renderModel` lambda allocations diagnosed in V3 profiling, contributing to V4 release `W6_mesh_r5` (`ChunkBuilderMeshingTask.execute` `-29.3%`, GC `98.6 → 65.0 ms`).

---

## `compat.sodium.cloned_chunk_section`

> **Quick Summary (Plain English):** Replaces full `PalettedContainer` copies for uniform (single-block or single-biome) sections with a tiny immutable 2-field wrapper when Sodium snapshots chunks for background meshing.

| Property | Value |
|---|---|
| **Feature ID** | `compat.sodium.cloned_chunk_section` |
| **Domain / Risk Band** | `D5` (`d5`) · `R2` (V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Requires `sodium` (`>=0.9.0 <0.10.0`) |
| **Dependencies (`dependsOn`)** | [`world.paletted_container`](Opt-Server-World-AI-and-Lighting#worldpaletted_container) |

### How Vanilla / Sodium Behaves
When Sodium clones a `3×3×3` section neighborhood on the Render thread (`ClonedChunkSection.<init>`), it calls `PalettedContainer.copy()` even on completely uniform sections (all air, all stone, all water, or single-biome), allocating a full `PalettedContainer`, `ThreadingDetector`, `Semaphore`, `ReentrantLock`, `Data`, `SingleValuePalette`, and `ZeroBitStorage`.

### Why That Is Slow
Uniform sections make up the majority of sky, ocean, underground, and biome grids; deep-cloning them allocates heavy synchronization wrapper graphs on the main Render thread during chunk updates and flight.

### How IJWFPS Improves It
Wraps `PalettedContainerROExtension.clone(...)` inside `ClonedChunkSection.<init>` and checks `IjwfpsPalettedContainerAccess.ijwfps$tryGetSingleValue()`. When the section uses `ZeroBitStorage`, returns a 2-field immutable `IjwfpsUniformContainer<T>(value, strategy)` implementing both `PalettedContainerRO` and `PalettedContainerROExtension`, skipping `PalettedContainer.copy()` completely.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/sodium_cloned_chunk_section/SodiumClonedChunkSectionMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/sodium_cloned_chunk_section/SodiumClonedChunkSectionMixin.java) (`@WrapOperation` on `PalettedContainerROExtension.clone`)
- **Bridges:**
  - [`src/main/java/com/ijwfps/bridge/chunk/IjwfpsUniformContainer.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/chunk/IjwfpsUniformContainer.java)
  - [`src/main/java/com/ijwfps/bridge/chunk/IjwfpsPalettedContainerAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/chunk/IjwfpsPalettedContainerAccess.java)
- **Vanilla Parity & Safety Guards:**
  - `IjwfpsUniformContainer` is strictly immutable (safe across meshing workers), validates non-null `value` and `strategy`, returns `this` on `sodium$copy()`, and materializes a standard `PalettedContainer` if any caller invokes `copy()`/`write()`/`pack()`.
  - Catches `IllegalStateException` from uninitialized palettes and falls back to vanilla `clone()`.
- **Covering Tests:** [`src/test/java/com/ijwfps/Tier1To3ParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/Tier1To3ParityTest.java), [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java).

</details>

### Measured Impact
- **Jointly Measured (V3/V4 Meshing Baseline):** Measured jointly across `W6_mesh_r5` (`+11.6%` FPS / `-29.3%` meshing latency) and `W7_flight` (`+4.8%` FPS) in `V4_RELEASE_REPORT.md`.

---

## `compat.sodium.level_slice`

> **Quick Summary (Plain English):** Stops Sodium's meshing workers from filling 4,096-element `BlockState` arrays for empty or uniform neighbor sections, and unpacks only the thin border strip actually read from mixed neighbors.

| Property | Value |
|---|---|
| **Feature ID** | `compat.sodium.level_slice` |
| **Domain / Risk Band** | `D5` (`d5`) · `R2` (V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Requires `sodium` (`>=0.9.0 <0.10.0`) |
| **Dependencies (`dependsOn`)** | [`world.paletted_container`](Opt-Server-World-AI-and-Lighting#worldpaletted_container) |

### How Vanilla / Sodium Behaves
Before meshing a section, Sodium's `LevelSlice.copySectionData` unpacks all `27` surrounding sections into `BlockState[4096]` arrays—performing 4,096-element fills even for null or single-block uniform neighbors, and unpacking neighbor borders through Sodium's generic unpacker.

### Why That Is Slow
Writing 4,096 references per uniform or empty neighbor section pollutes worker L1/L2 caches and wastes memory bandwidth, and `getBlockState` performs an extra 2D array lookup on every neighbor read.

### How IJWFPS Improves It
Tracks `BlockState[27] ijwfps$uniformStates` on `LevelSlice`. Null or `IjwfpsUniformContainer` neighbor sections record their single `BlockState` in `ijwfps$uniformStates[secIdx]` and skip `unpackBlockData` completely (`getBlockState` returns it in 1 check). Non-uniform neighbor sections clamp `context.getVolume()` to section bounds and invoke `ijwfps$unpackSubBox(...)` (further accelerated by [`world.paletted_subbox_word_unpack`](#worldpaletted_subbox_word_unpack)).

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/sodium_level_slice/SodiumLevelSliceMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/sodium_level_slice/SodiumLevelSliceMixin.java) (`@Redirect` on `copySectionData`, `@Inject(RETURN)` on `reset`, `@Overwrite getBlockState`)
- **Bridges:** `IjwfpsUniformContainer`, `IjwfpsPalettedContainerAccess`.
- **Vanilla Parity & Safety Guards:**
  - Always unpacks the center section (`secPos.equals(origin)`) normally; validates `0 <= secIdx < 27 && this.blockArrays[secIdx] == blockArray` before skipping.
  - `reset()` nulls all 27 `ijwfps$uniformStates` entries so no `BlockState` references linger across rebuilds.
  - Worker-local `LevelSlice` (thread-confined) and preserves exact `volume.isInside(...)` bounds checks.
- **Covering Tests:** [`src/test/java/com/ijwfps/Tier1To3ParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/Tier1To3ParityTest.java) (`sequentialRowSubBoxIndexingMatchesStrategyGetIndex`).

</details>

### Measured Impact
- **Jointly Measured (V3/V4 Meshing Baseline):** Contributes jointly to `W6_mesh_r5` (`-29.3%` meshing latency) and `W7_flight` (`+4.8%` FPS); its neighbor sub-box path is further accelerated by `RFC-018` (`-2.30%` isolated meshing latency).

---

## `compat.sodium.biome_color_slice`

> **Quick Summary (Plain English):** Skips redundant biome unpacking and 2D grass/foliage/water color blur passes when all biomes in a horizontal section plane (or the whole `3×3×3` neighborhood) are uniform.

| Property | Value |
|---|---|
| **Feature ID** | `compat.sodium.biome_color_slice` |
| **Domain / Risk Band** | `D5` (`d5`) · `R2` (V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Requires `sodium` (`>=0.9.0 <0.10.0`) |
| **Dependencies (`dependsOn`)** | [`world.paletted_container`](Opt-Server-World-AI-and-Lighting#worldpaletted_container) |

### How Vanilla / Sodium Behaves
Sodium's `LevelBiomeSlice` unpacks `27 × 4,096 = 110,592` `Holder<Biome>` entries per section rebuild, and `LevelColorCache.updateColorBuffers` recomputes per-Y-slice XZ color grids and runs 2D `BoxBlur` up to 16 times per section—even when every vertical slice in the section sits in the exact same biome.

### Why That Is Slow
Most chunk sections reside within a single biome or vertically uniform `3×3` biome planes, wasting worker CPU and cache lines unpacking `110,592` entries and repeating identical color sampling and blur passes.

### How IJWFPS Improves It
1. **Uniform Tracking & Border-Only Unpack (`SodiumLevelBiomeSliceMixin`):** Tracks `uniformBiomes[27]`, `uniformPlaneY[3]`, and `singleGlobalBiome`. Uniform/null sections skip unpacking; mixed neighbors unpack only the border sub-box needed for `2 + blendRadius` via `ijwfps$unpackSubBox`. `getBiome` returns `singleGlobalBiome` or `uniformBiomes[sectionIdx]` immediately.
2. **Vertical Plane Reuse & Single-Biome Hoist (`SodiumLevelColorCacheMixin`):** When a horizontal Y-plane is vertically uniform and another Y slice in the same plane is already populated for the current stamp, copies its `ColorBuffer.data` via `System.arraycopy` and skips sampling + blur completely. On single-global-biome sections, hoists `Biome` outside the XZ sampling loop.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/sodium_biome_color_slice/SodiumLevelBiomeSliceMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/sodium_biome_color_slice/SodiumLevelBiomeSliceMixin.java) (`@Overwrite copySectionBiomeData`, `@Inject(RETURN)` on `copyBiomeData`, `@Overwrite getBiome`)
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/sodium_biome_color_slice/SodiumLevelColorCacheMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/sodium_biome_color_slice/SodiumLevelColorCacheMixin.java) (`@Inject(RETURN)` on `<init>`, `@Inject(HEAD, cancellable=true)` on `updateColorBuffers`)
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/sodium_biome_color_slice/SodiumLevelColorCacheSliceMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/sodium_biome_color_slice/SodiumLevelColorCacheSliceMixin.java) (`IjwfpsColorSlice` duck bridge)
- **Bridges:**
  - [`src/main/java/com/ijwfps/bridge/chunk/IjwfpsBiomeSliceAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/chunk/IjwfpsBiomeSliceAccess.java)
  - [`src/main/java/com/ijwfps/bridge/chunk/IjwfpsColorSlice.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/chunk/IjwfpsColorSlice.java)
- **Vanilla Parity & Safety Guards:**
  - Syncs `blendRadius` directly from `LevelColorCache.<init>` (clamped `0..14`) rather than reading `Minecraft.options` off-thread.
  - `singleGlobalBiome` checks both reference and `.equals(b)` equality.
  - Uses duck interface `IjwfpsColorSlice` (zero access wideners on optional Sodium classes); worker-local instances.
- **Covering Tests:** [`src/test/java/com/ijwfps/Tier1To3ParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/Tier1To3ParityTest.java), [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java).

</details>

### Measured Impact
- **Jointly Measured (V3/V4 Meshing Baseline):** Contributes jointly to `W6_mesh_r5` (`-29.3%` meshing latency) and `W7_flight` (`+4.8%` FPS); its mixed-border biome unpack benefits directly from `RFC-018`'s 1-/2-bit single-word row unpackers.

---

## `compat.moreculling.fast_shape_cache`

> **Quick Summary (Plain English):** Eliminates billions of `CallbackInfoReturnable` and `ShapePairKey` allocations where Sodium and MoreCulling interact during block face culling, replacing MoreCulling's linked hash map with a zero-allocation 2-way identity cache.

| Property | Value |
|---|---|
| **Feature ID** | `compat.moreculling.fast_shape_cache` |
| **Domain / Risk Band** | `D5` (`d5`) · `R2` (V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Requires `moreculling` (`>=1.10.0-alpha.1 <2.0.0`) AND `sodium` (`>=0.9.0 <0.10.0`) |
| **Dependencies (`dependsOn`)** | None *(optionally uses [`meshing.blockstate_dispatch_cache`](#meshingblockstate_dispatch_cache) when active)* |

### How Vanilla / Companion Mods Behave
MoreCulling's `BlockOcclusionCache_sodiumMixin` attaches a cancellable `@Inject` onto Sodium's `AbstractBlockRenderContext.shouldDrawSide`, allocating a `CallbackInfoReturnable` on every face occlusion test and repeating neighbor `getBlockState` lookups. Inside `CullingUtils.shouldDrawFace`, MoreCulling allocates a `Block.ShapePairKey` record for every non-trivial shape comparison and probes a thread-local `Object2ByteLinkedOpenHashMap`.

### Why That Is Slow
Face culling executes hundreds of millions of times during terrain rebuilds. In V3 Phase 3 profiling (`V3_PERFORMANCE_REPORT.md`), `CallbackInfoReturnable` allocations at this seam reached **`3,353 MB`** during boot/worldgen alone (up to `4.69 GB / 15s` in heavy meshing), compounded by `ShapePairKey` record churn.

### How IJWFPS Improves It
1. **Fused Seam (`MoreCullingBlockContextMixin`):** Overwrites `AbstractBlockRenderContext.isFaceCulled` to unify Sodium's `cullCompletionFlags`/`cullResultFlags` bitmask and MoreCulling's `useBlockStateCulling` branch directly—zero `CallbackInfoReturnable` allocation and zero duplicate `level.getBlockState(neighborPos)` calls.
2. **Zero-Alloc `IjwfpsShapePairCache` (`MoreCullingFastMixin`):** Short-circuits `sideShape == Shapes.block()` (`false`), empty shapes (`true`), and identical shapes (`thisShape == sideShape -> false`), then probes a `ThreadLocal` 128-bucket 2-way identity cache (`k1A/k2A/valA`, `k1B/k2B/valB`) with zero heap allocation, invoking `Shapes.joinIsNotEmpty(..., BooleanOp.ONLY_FIRST)` only on misses.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/moreculling_fast_shape_cache/MoreCullingBlockContextMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/moreculling_fast_shape_cache/MoreCullingBlockContextMixin.java) (`priority = 1100`, `@Overwrite isFaceCulled`)
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/moreculling_fast_shape_cache/MoreCullingFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/moreculling_fast_shape_cache/MoreCullingFastMixin.java) (`@Overwrite CullingUtils.shouldDrawFace`)
- **Bridges:** [`src/main/java/com/ijwfps/bridge/chunk/IjwfpsShapePairCache.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/chunk/IjwfpsShapePairCache.java)
- **Vanilla Parity & Safety Guards:**
  - Dynamically checks `MoreCulling.CONFIG.useBlockStateCulling` every test so live config toggles take effect immediately.
  - Preserves `((MoreStateCulling) this.state).moreculling$canCull()` and `PlatformBlockAccess.shouldSkipRender`.
  - `IjwfpsShapePairCache` is `ThreadLocal` and matches vanilla `Block.ShapePairKey` pointer-identity (`==`) semantics.
- **Covering Tests:** [`src/test/java/com/ijwfps/Tier1To3ParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/Tier1To3ParityTest.java) (`shapePairCacheMatchesShapesJoinIsNotEmptyAcrossVanillaBlockShapes`).

</details>

### Measured Impact
- **V3 Phase 3 Profiling (`V3_PERFORMANCE_REPORT.md`):** Slashed boot/meshing `CallbackInfoReturnable` allocations by **`-98.3%`** (`3,353 → 56.9 MB`). Contributed jointly to V4 `W6_mesh_r5` (`-29.3%` meshing latency).

---

## `meshing.blockstate_dispatch_cache`

> **Quick Summary (Plain English):** Pre-checks once per `Block` class whether it actually overrides `skipRendering`, `getRenderShape`, or `getShadeBrightness` (and caches `#moreculling:dont_cull` tag membership), letting ~98% of terrain blocks skip slow megamorphic virtual calls during meshing—without adding a single byte to `BlockState`.

| Property | Value |
|---|---|
| **Feature ID** | `meshing.blockstate_dispatch_cache` |
| **Domain / Risk Band** | `D5` (`d5`) · `R2` (**`RFC-017`**, Milestone M3) |
| **Environment** | Common (Client + Server) |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None *(depended on by [`compat.moreculling.dispatch_cache`](#compatmorecullingdispatch_cache))* |

### How Vanilla Behaves
Every `BlockStateBase.skipRendering`, `getRenderShape`, and `getShadeBrightness` call makes a megamorphic virtual call onto `this.getBlock()`, even though ~98% of blocks inherit `BlockBehaviour`'s trivial defaults (`false`, `RenderShape.MODEL`, and `isCollisionShapeFullBlock ? 0.2F : 1.0F`). MoreCulling's `#moreculling:dont_cull` check also hashes into `ReferenceOpenHashSet.contains` on every face.

### Why That Is Slow
Phase 1 JEP 520 profiling on `W6_mesh_r5` measured **`268,048,638` calls/3s** to `BlockStateBase.skipRendering` (**`10.15%` self CPU**), `2.55%` in `getRenderShape`, `0.87%` in `getShadeBrightness`, and **`7.17%` self CPU** in `ReferenceOpenHashSet.contains` for `#moreculling:dont_cull`.

### How IJWFPS Improves It
1. **Zero Bytes Added to `BlockState`:** Stores a single `byte ijwfps$dispatchFlags` and `int ijwfps$dontCullPacked` on `BlockBehaviour` (~1,100 `Block` instances total, preserving FerriteCore's `BlockState` compaction!).
2. **Post-Mixin `ClassValue<Byte>` Inspection (`BlockDispatchCache`):** Inspects each block's final runtime class hierarchy *after* all Mixins apply, setting 8 bitflags covering custom `skipRendering`, custom `getRenderShape`, constant-invisible vanilla classes (`AirBlock`, `LiquidBlock`, `BarrierBlock`, `LightBlock`, `StructureVoidBlock`, `BubbleColumnBlock`), custom `getShadeBrightness`, and MoreCulling's 4 custom-culling interface overrides.
3. **Sub-35B Inline Fast Paths & Lock-Free Tag Cache:** `BlockStateBase` checks one bit and immediately returns the default value (`getRenderShape` outlines its slow path to stay under HotSpot's `35B MaxInlineSize`). `ijwfps$isDontCullFast` packs `(tagEpoch << 1) | bit` into a single 32-bit `int` recomputed only when `Holder.Reference.bindTags` bumps `globalTagEpoch`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/blockstate_dispatch_cache/BlockDispatchFlagsMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/blockstate_dispatch_cache/BlockDispatchFlagsMixin.java) (`@Inject(RETURN)` on `BlockBehaviour.<init>`)
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/blockstate_dispatch_cache/BlockStateBaseDispatchFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/blockstate_dispatch_cache/BlockStateBaseDispatchFastMixin.java) (`@Overwrite skipRendering`, `getRenderShape`, `getShadeBrightness`)
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/blockstate_dispatch_cache/HolderReferenceTagEpochMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/blockstate_dispatch_cache/HolderReferenceTagEpochMixin.java) (`@Inject(RETURN)` on `Holder$Reference#bindTags`)
- **Core Helpers & Bridges:** [`src/main/java/com/ijwfps/core/chunk/BlockDispatchCache.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/chunk/BlockDispatchCache.java), [`src/main/java/com/ijwfps/bridge/chunk/IjwfpsBlockDispatchAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/chunk/IjwfpsBlockDispatchAccess.java).
- **Vanilla Parity & Safety Guards:**
  - `ClassValue` runs after all Mixin transforms, automatically detecting CullLeaves, MoreCulling, and arbitrary modded block overrides; reflection failure conservatively returns `ALL_CUSTOM_FLAGS`.
  - `globalTagEpoch` (`volatile int` with overflow wrap guard) invalidates cached tag bits immediately across datapack/server reloads; single 32-bit `int` access is race-free across meshing workers.
- **Covering Tests:** [`src/test/java/com/ijwfps/M3FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M3FeaturesParityTest.java) (`rfc017BlockDispatchCacheClassifiesVanillaHierarchyAndTracksTagEpochs` + OpenJDK JOL layout check verifying 0 extra bytes on `BlockState`).

</details>

### Measured Impact
- **M3 Isolated LOO (`M3_GATE4_REPORT.md`, `W6_mesh_r5`, `n = 2`, measured jointly with [`compat.moreculling.dispatch_cache`](#compatmorecullingdispatch_cache)):** `ChunkBuilderMeshingTask.execute` dropped **`1,380.95 → 1,143.45 µs/sec` (`-17.20%`, `-237.5 µs/sec`)**.
- **S1 JFR (`W6_mesh_r2`):** `#moreculling:dont_cull` `ReferenceOpenHashSet.contains` dropped **`91 → 0` samples (`-100%`)**, `ijwfps$callGetRenderShape` **`80 → 0` samples**, and total face culling (`shouldDrawSideFast`) **`249 → 162` samples (`-35%`)**.

---

## `compat.moreculling.dispatch_cache`

> **Quick Summary (Plain English):** Uses the `BlockBehaviour` dispatch bitflags from `meshing.blockstate_dispatch_cache` inside MoreCulling's face-culling loop to bypass five megamorphic `MoreBlockCulling` interface calls per face.

| Property | Value |
|---|---|
| **Feature ID** | `compat.moreculling.dispatch_cache` |
| **Domain / Risk Band** | `D5` (`d5`) · `R2` (**`RFC-017`**, Milestone M3) |
| **Environment** | Client only |
| **Companion Conditions** | Requires `moreculling` (`>=1.10.0-alpha.1 <2.0.0`) |
| **Dependencies (`dependsOn`)** | [`meshing.blockstate_dispatch_cache`](#meshingblockstate_dispatch_cache) |

### How Vanilla / Companion Mods Behave
MoreCulling's `CullingUtils.shouldDrawSideCulling` calls `skipRendering`, `moreculling$usesCustomShouldDrawFace()`, `sideState.getRenderShape()`, `moreculling$shouldAttemptToCull`, and `moreculling$shouldAttemptToCullAgainst`—re-fetching `getBlock()` and executing megamorphic interface dispatch on every candidate face.

### Why That Is Slow
Phase 1 JFR measured `moreculling$usesCustomShouldDrawFace` at `2.60%` self CPU in `W6_mesh_r5`, and S1 JFR recorded `138` samples in `moreculling$shouldAttemptToCull` plus `41` samples in repeated `getBlock()` calls on `W6_mesh_r2`.

### How IJWFPS Improves It
Loads `thisFlags` once from `thisState.getBlock()` and (when `!sideState.canOcclude()`) `sideFlags` once from `sideState.getBlock()`, guarding all five megamorphic dispatches and inline-routing standard blocks straight to `moreculling$hasQuadsOnSide` and `!moreculling$hasTextureTranslucency(null)`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/blockstate_dispatch_cache/MoreCullingDispatchFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/blockstate_dispatch_cache/MoreCullingDispatchFastMixin.java) (`@Overwrite CullingUtils.shouldDrawSideCulling`)
- **Core Helpers & Bridges:** `BlockDispatchCache`, `IjwfpsBlockDispatchAccess`.
- **Vanilla Parity & Safety Guards:**
  - Any block not implementing `IjwfpsBlockDispatchAccess` defaults to `ALL_CUSTOM_FLAGS` (full virtual dispatch).
  - Post-mixin `ClassValue` detects all MoreCulling block mixins and modded `MoreBlockCulling` overrides; reads immutable post-init byte field (thread-safe).
- **Covering Tests:** [`src/test/java/com/ijwfps/M3FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M3FeaturesParityTest.java), [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java).

</details>

### Measured Impact
- **M3 Isolated LOO (`M3_GATE4_REPORT.md`, `W6_mesh_r5`, `n = 2`, joint with [`meshing.blockstate_dispatch_cache`](#meshingblockstate_dispatch_cache)):** `ChunkBuilderMeshingTask.execute` **`1,380.95 → 1,143.45 µs/sec` (`-17.20%`)**.
- **S1 JFR (`W6_mesh_r2`):** `moreculling$usesCustomShouldDrawFace` **`24 → 0` samples (`-100%`)**, `moreculling$shouldAttemptToCull` **`138 → 0` samples (`-100%`)**.

---

## `world.paletted_subbox_word_unpack`

> **Quick Summary (Plain English):** Unpacks compressed chunk bit-storage words directly with unrolled shift loops and direct palette array lookups instead of calling virtual `BitStorage.get` and `Palette.valueFor` on every single block in a neighbor border.

| Property | Value |
|---|---|
| **Feature ID** | `world.paletted_subbox_word_unpack` |
| **Domain / Risk Band** | `D5` (`d5`) · `R2` (**`RFC-018`**, Milestone M3) |
| **Environment** | Common (Client + Server) |
| **Companion Conditions** | Always active (pairs with [`compat.lithium.palette_array_access`](#compatlithiumpalette_array_access) when Lithium is installed) |
| **Dependencies (`dependsOn`)** | [`world.paletted_container`](Opt-Server-World-AI-and-Lighting#worldpaletted_container) |

### How Vanilla Behaves
Unpacking neighbor sub-boxes during meshing looped voxel-by-voxel calling virtual `BitStorage.get(idx)` (magic-multiply division + bounds checks) and megamorphic `Palette.valueFor(id)`.

### Why That Is Slow
Phase 1 JFR measured `PalettedContainer.ijwfps$unpackSubBox` at **`3.75%` self CPU** in `W6_mesh_r5`, with S1 JFR showing `60%` of remaining unpack time spent in `1`/`2`-bit biome partial rows and `40%` in `4`-bit neighbor borders.

### How IJWFPS Improves It
Exposes read-only raw `long[] data` and backing `Object[]` palette arrays via four zero-behavior-change duck bridges, letting `PalettedSubBoxUnpacker.unpackRows16` run specialized shift-only loops:
- **`1`-bit & `2`-bit rows:** Single-word shift loops with zero division and zero word-boundary branches (16-voxel X-rows fit within a single 64-bit word).
- **`4`-bit rows:** 16-way unrolled full rows and single-word partial rows.
- **`5`/`6`/`8`-bit full slabs:** 12-way, 10-way, and 8-way unrolled contiguous word unpackers.
- **General fallback:** Computes `cellIndex(startIdx)` once per X-row instead of per voxel.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/paletted_subbox_word_unpack/SimpleBitStorageRawAccessMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/paletted_subbox_word_unpack/SimpleBitStorageRawAccessMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/paletted_subbox_word_unpack/LinearPaletteArrayAccessMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/paletted_subbox_word_unpack/LinearPaletteArrayAccessMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/paletted_subbox_word_unpack/CrudeBiMapArrayAccessMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/paletted_subbox_word_unpack/CrudeBiMapArrayAccessMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/paletted_subbox_word_unpack/HashMapPaletteArrayAccessMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/paletted_subbox_word_unpack/HashMapPaletteArrayAccessMixin.java)
- **Core Helpers & Bridges:** [`src/main/java/com/ijwfps/core/chunk/PalettedSubBoxUnpacker.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/chunk/PalettedSubBoxUnpacker.java), [`src/main/java/com/ijwfps/bridge/chunk/IjwfpsBitStorageRawAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/chunk/IjwfpsBitStorageRawAccess.java), [`src/main/java/com/ijwfps/bridge/chunk/IjwfpsPaletteArrayAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/chunk/IjwfpsPaletteArrayAccess.java).
- **Vanilla Parity & Safety Guards:**
  - All 4 mixins are pure read-only `@Shadow` bridges (zero behavioral modification to vanilla classes).
  - Bounds guard `entries.length > (int) mask` prevents any out-of-bounds read, and null slots fall back to `palette.valueFor(id)` preserving vanilla missing-ID behavior.
  - Non-`SimpleBitStorage` or custom `Palette` implementations fall back cleanly.
- **Covering Tests:** [`src/test/java/com/ijwfps/M3FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M3FeaturesParityTest.java) (`rfc018PalettedSubBoxWordUnpackMatchesSimpleBitStorageExact` — 1,000 `jqwik` tries across bits `1..15`; `rfc018UnrolledContiguousWidthsMatchSimpleBitStorageExact`).

</details>

### Measured Impact
- **JMH Microbenchmarks (`M3MicroBenchmarks`, 4,096 voxels, `0 B/op`):** `4`-bit dense **`1.73×`** (`6.716 → 3.883 µs/op`), `4`-bit sparse **`1.71×`**, `6`-bit full section **`1.90×`** (`6.788 → 3.576 µs/op`).
- **M3 Isolated LOO (`M3_GATE4_REPORT.md`, `W6_mesh_r5`, `n = 2`, joint with [`compat.lithium.palette_array_access`](#compatlithiumpalette_array_access)):** `ChunkBuilderMeshingTask.execute` **`1,096.30 → 1,071.10 µs/sec` (`-2.30%`, `-25.2 µs/sec`, `2/2` faster)**.

---

## `compat.lithium.palette_array_access`

> **Quick Summary (Plain English):** Exposes Lithium's `LithiumHashPalette` backing array (read-only) so `world.paletted_subbox_word_unpack` can also run its unrolled shift loops on rich 5–8 bit chunk sections when Lithium is installed.

| Property | Value |
|---|---|
| **Feature ID** | `compat.lithium.palette_array_access` |
| **Domain / Risk Band** | `D5` (`d5`) · `R2` (**`RFC-018`**, Milestone M3) |
| **Environment** | Common (Client + Server) |
| **Companion Conditions** | Requires `lithium` (`>=0.27.0 <0.28.0`) |
| **Dependencies (`dependsOn`)** | [`world.paletted_subbox_word_unpack`](#worldpaletted_subbox_word_unpack) |

### How Vanilla / Companion Mods Behave
When Lithium is installed, chunk sections with more than 16 distinct block states use `LithiumHashPalette` instead of vanilla's `HashMapPalette`.

### Why That Is Slow
Without read-only access to `LithiumHashPalette.entries`, `PalettedSubBoxUnpacker` would see `entries == null` on every 5–8 bit section and fall back to per-voxel virtual `Palette.valueFor(int)` calls.

### How IJWFPS Improves It
Attaches a read-only `IjwfpsPaletteArrayAccess` bridge exposing `LithiumHashPalette.entries` so 5-, 6-, 7-, and 8-bit Lithium sections take the exact same array-backed unrolled unpackers.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/paletted_subbox_word_unpack/LithiumHashPaletteArrayAccessMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/paletted_subbox_word_unpack/LithiumHashPaletteArrayAccessMixin.java) (read-only `@Shadow` accessor)
- **Vanilla Parity & Safety Guards:** Read-only field exposure; null-safe `lookup()` and `entries.length > (int) mask` guards handle sparse/smaller backing arrays safely; version-gated to `lithium >=0.27.0 <0.28.0`.
- **Covering Tests:** [`src/test/java/com/ijwfps/M3FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M3FeaturesParityTest.java), [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java).

</details>

### Measured Impact
- **M3 Isolated LOO (`M3_GATE4_REPORT.md`, joint with [`world.paletted_subbox_word_unpack`](#worldpaletted_subbox_word_unpack)):** `ChunkBuilderMeshingTask.execute` **`1,096.30 → 1,071.10 µs/sec` (`-2.30%`)**; JMH 6-bit full section **`1.90×`**.

---

## `compat.sodium.quad_metadata_fast`

> **Quick Summary (Plain English):** Speeds up Sodium's vanilla-quad conversion during chunk meshing by checking the four standard `Sheets` render types and atlas IDs with pointer identity instead of hash-map probing and string comparisons, and by copying packed vertex normals directly instead of unpacking and re-packing floats.

| Property | Value |
|---|---|
| **Feature ID** | `compat.sodium.quad_metadata_fast` |
| **Domain / Risk Band** | `D5` (`d5`) · `R3` (**`RFC-019`**, Milestone M3) |
| **Environment** | Client only |
| **Companion Conditions** | Requires `sodium` (`>=0.9.0 <0.10.0`) |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla / Companion Mods Behave
During chunk meshing, Sodium converts every vanilla `BakedQuad` via `MutableQuadViewImpl.fromVanillaInternal` and sets its render type and atlas:
- `setItemRenderType` probes an `ImmutableCollections$MapN` (`Math.floorMod` + virtual `equals`) containing the 4 vanilla `Sheets` singletons.
- `SodiumQuadAtlas.of(Identifier)` runs full string comparisons (`Identifier.equals`) even for canonical `LOCATION_BLOCKS` / `LOCATION_ITEMS` singletons.
- `fromVanillaInternal` unpacks each vertex's packed `NormI8` into 3 floats only to immediately re-pack it with `NormI8.pack`.

### Why That Is Slow
Phase 1 JEP 520 measured **`13,472,889` calls/3s** to `MutableQuadViewImpl.setItemRenderType` in `W6_mesh_r5` (`3.08%` self CPU in `ImmutableCollections$MapN.probe`, plus `0.83%` in `W7_flight`), multiplied across every block quad converted into Sodium's mesh builder.

### How IJWFPS Improves It
1. Adds 4 pointer-identity (`==`) checks for the standard `Sheets` singletons ahead of `map.get(key)`.
2. Adds pointer-identity (`==`) checks for `TextureAtlas.LOCATION_BLOCKS` and `LOCATION_ITEMS` ahead of `.equals(id)` in `SodiumQuadAtlas.of`.
3. Copies all 4 vertices directly into `this.data` inside `fromVanillaInternal`, preserving raw packed `NormI8` normals directly without float unpack/repack overhead.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/sodium_quad_metadata_fast/SodiumQuadMetadataFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/sodium_quad_metadata_fast/SodiumQuadMetadataFastMixin.java) (`@Redirect` on `setItemRenderType`, `@Overwrite fromVanillaInternal`)
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/sodium_quad_metadata_fast/SodiumQuadAtlasFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/sodium_quad_metadata_fast/SodiumQuadAtlasFastMixin.java) (`@Overwrite SodiumQuadAtlas.of`)
- **Vanilla Parity & Safety Guards:**
  - Stateless and worker-thread safe. Non-singleton/custom `RenderType`s fall through to `map.get(key)`; distinct `Identifier` instances with equal strings fall through to `.equals(id)`.
  - Strictly version-guarded to `sodium >=0.9.0 <0.10.0` (matching Sodium 0.9.x `EncodingFormat` offsets `VERTEX_X = 4`, stride `8`).
- **Covering Tests:** [`src/test/java/com/ijwfps/M3FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M3FeaturesParityTest.java) (`rfc019SodiumQuadMetadataIdentityFastPathsMatchVanilla`).

</details>

### Measured Impact
- **M3 Isolated LOO (`M3_GATE4_REPORT.md`, `W6_mesh_r5`, `n = 3`, ~16.2k sections/trial):** `ChunkBuilderMeshingTask.execute` dropped **`1,177.47 → 957.00 µs/sec` (`-18.72%`, `-220.5 µs/sec`, `3/3` faster)**—the largest single M3 LOO gain!
- **S1 JFR (`W6_mesh_r2`):** `ImmutableCollections$MapN.probe` dropped **`41 → 0` samples (`-100%`)**.

---

## `compat.sodium.directional_visgraph`

> **Quick Summary (Plain English):** Rewrites Sodium's chunk-section visibility flood-fill to reuse worker-local primitive scratch arrays (zero allocations), fixes a dead early-exit bug so the search stops as soon as all target faces are reached, and writes the final `VisibilitySet` in one pass.

| Property | Value |
|---|---|
| **Feature ID** | `compat.sodium.directional_visgraph` |
| **Domain / Risk Band** | `D5` (`d5`) · `R3` (**`RFC-020`**, Milestone M3) |
| **Environment** | Client only |
| **Companion Conditions** | Requires `sodium` (`>=0.9.0 <0.10.0`) |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla / Companion Mods Behave
For every non-trivial chunk section (`256 <= filled < 4096`), Sodium calls `DirectionalVisGraph.resolveWithDirections` 4 times (`DIRECTION_SETS = {21, 22, 25, 37}`). Each call allocates `short[48]` + `byte[48]` stacks and copies `BitArray` (`long[64]`) 3 times (`~6.3 KiB`/section total), mutates `VisibilitySet` repeatedly inside the DFS, and checks `GraphDirectionSet.of(~allowedDirs)`—an early-exit condition that can never trigger on reached exit faces.

### Why That Is Slow
Phase 1 JFR measured `DirectionalVisGraph.search` at **`3.80%` self CPU (`5.58%` inclusive)** in `W6_mesh_r5` and `1.89%` self in `W13_anim_audio`, while repeated `VisibilitySet.set` calls (`10.66M`/3s) thrashed `BitSet.expandTo`.

### How IJWFPS Improves It
`DirectionalVisGraphSolver` reads `BitArray.words` via a read-only bridge into a worker-local `ThreadLocal<Scratch>` (`long[64] visited`, `short[48] queue`, `byte[48] dirs`, `~624 B`/worker, zero per-section heap allocation), fixes the early-exit condition to `if (reached == allowedDirs) return reached;` (breaking both the inner DFS and outer face loop immediately once all 3 exit faces are reached), accumulates visibility pairs in a single 36-bit `long visBits`, and populates `VisibilitySet` once at the end (`setAll(true)` if all 36 pairs are visible, else only upper-triangular pairs `b >= a`).

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/sodium_directional_visgraph/SodiumBitArrayWordsMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/sodium_directional_visgraph/SodiumBitArrayWordsMixin.java) (`IjwfpsBitArrayWordsAccess` read-only bridge)
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/sodium_directional_visgraph/SodiumDirectionalVisGraphFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/sodium_directional_visgraph/SodiumDirectionalVisGraphFastMixin.java) (`@Overwrite resolveWithDirections`)
- **Core Helpers & Bridges:** [`src/main/java/com/ijwfps/core/chunk/DirectionalVisGraphSolver.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/chunk/DirectionalVisGraphSolver.java), [`src/main/java/com/ijwfps/bridge/chunk/IjwfpsBitArrayWordsAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/chunk/IjwfpsBitArrayWordsAccess.java).
- **Vanilla Parity & Safety Guards:**
  - Mathematically identical visibility graph (once `faceReached == allowedDirs`, no remaining voxel on `startDir` can reach a new allowed exit face).
  - `ThreadLocal<Scratch>` holds only primitive arrays (zero object references, zero leaks).
  - Strictly version-guarded to `sodium >=0.9.0 <0.10.0`.
- **Covering Tests:** [`src/test/java/com/ijwfps/M3FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M3FeaturesParityTest.java) (`rfc020DirectionalVisGraphMatchesSodiumBitExact` — 500 `jqwik` tries × 4 direction sets × 36 face pairs = **72,000 assertions** against real Sodium `0.9.4`).

</details>

### Measured Impact
- **JMH Microbenchmarks (`M3MicroBenchmarks`, 32 sections):** `6,647.1 → 1,673.4 µs/op` (**`3.97×` faster**), allocations **`243,758 → 0 B/op`**.
- **M3 Isolated LOO (`M3_GATE4_REPORT.md`, `W6_mesh_r5`, `n = 3`, ~16.2k sections/trial):** `ChunkBuilderMeshingTask.execute` **`1,214.47 → 1,131.60 µs/sec` (`-6.82%`, `-82.9 µs/sec`)**.
- **S1 JFR (`W6_mesh_r2`):** `DirectionalVisGraph.resolve` dropped **`58 → 27` samples (`-53%`)**.


---

## `threading.sodium_worker_arbiter`

> **Quick Summary (Plain English):** Drops Sodium's chunk-meshing worker priority to minimum with Windows EcoQoS while keeping Sodium's Async Cull thread strictly above background workers so the Render thread never stalls on priority inversion.

| Property | Value |
|---|---|
| **Feature ID** | `threading.sodium_worker_arbiter` |
| **Domain / Risk Band** | `D5` (`d5`) · `R1` (**`V5-RFC-001`**, V5 Milestone M1) |
| **Environment** | Client only |
| **Companion Conditions** | `requiresMods: ["sodium"]` (`>=0.9.0 <0.10.0`) |
| **Dependencies (`dependsOn`)** | [`threading.core_priority_arbiter`](Opt-Client-Loop-and-Scheduling#threadingcore_priority_arbiter) |

### How Vanilla / Companion Mods Behave
Sodium's `ChunkBuilder` workers run at priority `3` (without EcoQoS) and `Sodium Async Cull Thread` runs at `NORM_PRIORITY` (5), contending with `Worker-Main` and the Render thread on 4-core CPUs.

### Why That Is Slow
During chunk meshing waves (`W6_mesh_r5`) and flight (`W7_flight`), Sodium's chunk mesher consumed `22.7%–64.0%` of 4-core CPU samples, starving the Render thread down to `8.2%–10.6%` and triggering `>33.3 ms` hitches.

### How IJWFPS Improves It
Lowers `ChunkBuilder` workers to `MIN_PRIORITY` (1) + Windows `EcoQoS` on `<= 8` cores while holding `Sodium Async Cull Thread` at priority `3` on `<= 6` cores (strictly above background workers `1` and below Render `10`, preventing priority inversion when Render blocks on `consumeCullTaskResults(true)`).

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/sodium_worker_arbiter/SodiumChunkBuilderPriorityMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/sodium_worker_arbiter/SodiumChunkBuilderPriorityMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/sodium_worker_arbiter/SodiumChunkWorkerQosMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/sodium_worker_arbiter/SodiumChunkWorkerQosMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d5_meshing/sodium_worker_arbiter/SodiumAsyncCullPriorityMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d5_meshing/sodium_worker_arbiter/SodiumAsyncCullPriorityMixin.java)
- **Core Policy:** [`src/main/java/com/ijwfps/core/v5/ThreadBudgetPolicy.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/v5/ThreadBudgetPolicy.java).

</details>
