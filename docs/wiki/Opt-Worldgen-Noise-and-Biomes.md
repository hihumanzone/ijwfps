# Worldgen, Noise & Biomes (Domain D11)

Domain **D11** accelerates chunk terrain shaping, biome sampling, aquifers, surface material rules, and ore placement while guaranteeing **100% bit-exact 3-dimension world generation parity** (verified via deterministic Overworld + Nether + End `SHA-256` checksums against vanilla).

```mermaid
flowchart LR
    Noise["Perlin & SmearedPerlin\n(worldgen.perlin_noise)"] --> Terrain["ChunkTerrainBuilder.fillColumn\n(worldgen.terrain_material_rules)"]
    Biomes["MultiNoise SoA RTree & Lazy Fiddle\n(biome_resolver · climate_rtree · biome_and_rtree_soa)"] --> Terrain
    Aquifer["12-Cell Aquifer Column Cache\n(worldgen.aquifer_column_cache)"] --> Terrain
    OreVein["Lazy OreVein + DensityBuffer Pool\n(worldgen.ore_vein_and_density_pool)"] --> Terrain
    Grad["Inline Xoroshiro VerticalGradient\n(worldgen.vertical_gradient)"] --> Terrain
    Terrain --> Features["OreFeature Scratch & Section Cache\n(worldgen.ore_feature)"]
```

## Features on This Page (`9` Features · `27` Common Mixins)

| Feature ID | Risk | RFC | Active on 17-Mod Stack | Summary |
|---|---|---|---|---|
| [`worldgen.perlin_noise`](#worldgenperlin_noise) | `R2` | — | Active | Y/Z table hoisting and flattened gradient LUTs in `PerlinNoise` & `SmearedPerlinNoise` |
| [`worldgen.vertical_gradient`](#worldgenvertical_gradient) | `R1` | — | Active | Allocation-free inline `Xoroshiro128++` in `VerticalGradientCondition` |
| [`worldgen.ore_feature`](#worldgenore_feature) | `R2` | — | Active | Thread-local scratch arrays & 16-slot inline section cache in `OreFeature` |
| [`worldgen.biome_resolver`](#worldgenbiome_resolver) | `R2` | — | Active | Zero-alloc uniform-section check & thread-local set in `CachedChunkBiomeResolver` |
| [`worldgen.climate_rtree`](#worldgenclimate_rtree) | `R1` | — | Active | Thread-local `long[7]` eliminating `TargetPoint.toParameterArray()` allocations |
| [`worldgen.aquifer_column_cache`](#worldgenaquifer_column_cache) | `R2` | `RFC-033` | Active | 12-cell horizontal aquifer column cache, reused `MutableDouble`, primitive `surfaceLevelCache` |
| [`worldgen.ore_vein_and_density_pool`](#worldgenore_vein_and_density_pool) | `R2` | `RFC-034` | Active | Lazy `OreVeinRule` richness prefill + bounded worker-thread `DensityBuffer` pool |
| [`worldgen.biome_and_rtree_soa`](#worldgenbiome_and_rtree_soa) | `R2` | `RFC-035` | Active | Contiguous SoA `Climate.RTree` search with early-exit, zero-`TargetPoint` lookup, bitmask `getFiddle` |
| [`worldgen.terrain_material_rules`](#worldgenterrain_material_rules) | `R3` | `RFC-036` | Active | Primitive `LazyY`/`LazyXZ` fields, compiled/fused `SurfaceRules`, section-hoisted `fillColumn` |

---

## `worldgen.perlin_noise`

> **Quick Summary (Plain English):** Speeds up 3D Perlin noise volume generation—the math backbone behind terrain hills, caves, and overhangs—by precomputing Y/Z floor and smoothstep tables once per chunk volume and reusing invariant corner dot products across vertical runs.

| Property | Value |
|---|---|
| **Feature ID** | `worldgen.perlin_noise` |
| **Domain / Risk Band** | `D11` (`d11`) · `R2` |
| **Environment** | Common (Client + Dedicated Server) |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
`PerlinNoise.addToVolume` and `SmearedPerlinNoise.addToVolume` execute nested scalar `(x, z, y)` loops that recompute coordinate wrapping, `Mth.floor`, fractional deltas, `Mth.smoothstep`, and 3D permutation lookups on every single Y step—even when `floor(y)` does not change across contiguous vertical voxels—while dispatching through `DensityBuffer.addTo` per voxel.

### Why That Is Slow
Noise volume evaluation runs across every octave for every generated chunk, making redundant permutation table lookups, coordinate wraps, and virtual buffer writes a substantial fraction of worldgen worker CPU.

### How IJWFPS Improves It
- Thread-local `Scratch` buffers precompute `yFloor`/`yFrac`/`ySmooth` (plus `fudgeDeltaYs` for `SmearedPerlinFastPath`) and `zFloor`/`zFrac`/`zSmooth` once per volume.
- Reads compact `byte[256]` permutation arrays directly and indexes flattened `float[16]` gradient LUTs (`GRAD_X`/`GRAD_Y`/`GRAD_Z`).
- Hoists the 8 corner XZ dot products and Y gradients across contiguous `yFloor[y] == lastFloorY` runs without reloading permutations, and writes straight to `float[] dst = buffer.asArrayUnsafe()` when available.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/perlin_noise/GradientNoiseAccessor.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/perlin_noise/GradientNoiseAccessor.java) (`@Accessor` on `GradientNoise` `perms`, `offsetX/Y/Z`)
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/perlin_noise/PerlinNoiseMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/perlin_noise/PerlinNoiseMixin.java) (`@Overwrite PerlinNoise#addToVolume`)
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/perlin_noise/SmearedPerlinNoiseMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/perlin_noise/SmearedPerlinNoiseMixin.java) (`@Overwrite SmearedPerlinNoise#addToVolume`)
- **Core Helpers:**
  - [`src/main/java/com/ijwfps/core/math/PerlinTables.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/math/PerlinTables.java)
  - [`src/main/java/com/ijwfps/core/math/SmearedPerlinFastPath.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/math/SmearedPerlinFastPath.java)
- **Vanilla Parity & Safety Guards:** Preserves exact IEEE-754 float evaluation order matching `Mth.lerp3`; handles `SharedConstants.DEBUG_ENABLE_FARLANDS` and farlands boundary `±16.77M` identically; falls back to `buffer.addTo(...)` whenever `asArrayUnsafe()` is null or undersized.
- **Covering Tests:** [`src/test/java/com/ijwfps/PerlinNoiseParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/PerlinNoiseParityTest.java), [`src/test/java/com/ijwfps/SmearedPerlinParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/SmearedPerlinParityTest.java), [`src/test/java/com/ijwfps/WorldgenStructuresParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/WorldgenStructuresParityTest.java) (`Float.floatToRawIntBits` bit-exact).

</details>

### Measured Impact
- Measured jointly as part of the `W11_worldgen` track (`V4_RELEASE_REPORT.md`: `15.83 → 13.85 ms/chunk`, **`-12.5%`** vs. 16-mod stack, **`-13.8%`** vs. Vanilla `16.07 ms/chunk`; 100% 3-way bit-exact Overworld/Nether/End `SHA-256`).

---

## `worldgen.vertical_gradient`

> **Quick Summary (Plain English):** Eliminates per-block random-number generator allocations inside the bedrock and deepslate transition bands during terrain generation.

| Property | Value |
|---|---|
| **Feature ID** | `worldgen.vertical_gradient` |
| **Domain / Risk Band** | `D11` (`d11`) · `R1` |
| **Environment** | Common (Client + Dedicated Server) |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
Inside `VerticalGradientCondition` (used for the bedrock floor and stone-to-deepslate transition), every block with `trueAtAndBelow < y < falseAtAndAbove` calls `randomFactory.at(x, y, z).nextFloat()`, allocating a brand-new `XoroshiroRandomSource`, `Xoroshiro128PlusPlus`, and `MarsagliaPolarGaussian` object just to draw a single float and immediately discard it.

### Why That Is Slow
Every single Overworld and Nether chunk contains thousands of blocks in the bedrock and deepslate transition bands, creating continuous short-lived RNG object churn on worldgen worker threads.

### How IJWFPS Improves It
Short-circuits `y <= trueAtAndBelow` (`true`) and `y >= falseAtAndAbove` (`false`), and when `randomFactory` is a `XoroshiroPositionalRandomFactory`, extracts `(seedLo, seedHi)` and evaluates the exact first `Xoroshiro128++` float inline in `XoroshiroFastMath.nextFloatAt(...)` with zero heap allocations.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/vertical_gradient/XoroshiroFactoryAccessor.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/vertical_gradient/XoroshiroFactoryAccessor.java) (`@Accessor` for `seedLo`, `seedHi`)
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/vertical_gradient/VerticalGradientConditionMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/vertical_gradient/VerticalGradientConditionMixin.java) (`@Overwrite VerticalGradientCondition$1#compute`)
- **Core Helpers:** [`src/main/java/com/ijwfps/core/math/XoroshiroFastMath.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/math/XoroshiroFastMath.java)
- **Vanilla Parity & Safety Guards:** Handles the `(lo | hi) == 0L` degenerate seed guard identically to vanilla (`GOLDEN_GAMMA_LO` / `SILVER_GAMMA_HI`); non-Xoroshiro factories (such as `LegacyRandomSource` or modded RNGs) fall back cleanly to `randomFactory.at(x, y, z).nextFloat()`.
- **Covering Tests:** [`src/test/java/com/ijwfps/XoroshiroFastMathParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/XoroshiroFastMathParityTest.java), [`src/test/java/com/ijwfps/DifferentialPropertiesTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/DifferentialPropertiesTest.java) (`xoroshiroFastMathIsBitExactAgainstVanilla` — 400 `jqwik` tries).

</details>

### Measured Impact
- Measured jointly as part of the `W11_worldgen` track (`15.83 → 13.85 ms/chunk`, **`-12.5%`** vs. 16-mod stack; bit-exact 3-dimension `SHA-256`).

---

## `worldgen.ore_feature`

> **Quick Summary (Plain English):** Removes gigabytes of temporary array, iterator, and chunk-section map allocations when generating underground ore veins.

| Property | Value |
|---|---|
| **Feature ID** | `worldgen.ore_feature` |
| **Domain / Risk Band** | `D11` (`d11`) · `R2` |
| **Environment** | Common (Client + Dedicated Server) |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
For every ore vein placed during chunk decoration, `OreFeature.doPlace` allocates a fresh `double[size * 4]` sphere array, two `int[sizeXZ * sizeXZ]` column-span arrays, a `BulkSectionAccess` (`Long2ObjectOpenHashMap`), and list iterators over `targetStates`, while calling `level.ensureCanWrite` per block.

### Why That Is Slow
V3 JFR profiling (`V3_PERFORMANCE_REPORT.md`) measured `OreFeature.doPlace` allocating **`2,590.2 MB`** in a single play-session tour (`1,542.1 MB` `ListItr` + `676.6 MB` `int[]` + `BulkSectionAccess`), creating severe worker-thread GC pressure during exploration.

### How IJWFPS Improves It
- Reuses worker-thread-local `OreFeatureScratch` primitive arrays (`double[]` capped at `2,048`, `int[]` column bounds capped at `4,096`) and a cached `Function<BlockPos, BlockState>` method reference.
- Replaces `BulkSectionAccess` with a 16-slot inline primitive section cache (`long[16]` + `LevelChunkSection[16]` + 1-slot MRU + lazy overflow map), tracks tight touched XZ bounds, hoists `canWriteWholeColumn` checks, and iterates `targetStates` with an indexed `for` loop.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:** [`src/main/java/com/ijwfps/mixin/d11_worldgen/ore_feature/OreFeatureFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/ore_feature/OreFeatureFastMixin.java) (`@Overwrite OreFeature#doPlace`)
- **Core Helpers:** [`src/main/java/com/ijwfps/core/worldgen/OreFeatureScratch.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/worldgen/OreFeatureScratch.java)
- **Vanilla Parity & Safety Guards:** Calls `section.acquire()` on cache insertion and releases all inline/overflow sections and nulls all `LevelChunkSection`/`WorldGenLevel` references in `finally { scratch.endSections(); }` (zero leaks); oversized veins (`> 2,048` / `> 4,096`) allocate unpooled; preserves exact RNG draw order and falls back to per-Y `ensureCanWrite` when `canWriteWholeColumn` is false.
- **Covering Tests:** [`src/test/java/com/ijwfps/OreFeatureScratchTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/OreFeatureScratchTest.java), Layer 2 3-dimension `SHA-256`.

</details>

### Measured Impact
- Eliminates the **`2,590.2 MB`** `OreFeature.doPlace` allocation hotspot measured in V3 profiling; measured jointly in `W11_worldgen` (`15.83 → 13.85 ms/chunk`, **`-12.5%`** vs. stack).

---

## `worldgen.biome_resolver`

> **Quick Summary (Plain English):** Skips temporary set allocations when counting distinct biomes in uniform chunk sections and provides an unrolled 8-corner Voronoi lookup path.

| Property | Value |
|---|---|
| **Feature ID** | `worldgen.biome_resolver` |
| **Domain / Risk Band** | `D11` (`d11`) · `R2` |
| **Environment** | Common (Client + Dedicated Server) |
| **Companion Conditions** | Always active *(upstream dependency for `worldgen.biome_and_rtree_soa`)* |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
`CachedChunkBiomeResolver.countPossibleBiomesInSection` allocates a new `ObjectArraySet` for every chunk section (`24` sections per chunk) even when all `216` (`6×6×6`) biome quarts are identical, while `getBiome` evaluates 8 Voronoi corners inside a loop with repeated stride arithmetic.

### Why That Is Slow
Most vertical chunk sections lie inside a single biome, causing tens of thousands of wasted `ObjectArraySet` allocations during world generation.

### How IJWFPS Improves It
Runs a zero-allocation reference-identity scan (`arr[base + y] != first`) that returns `1` immediately on uniform sections, reuses a `ThreadLocal<ObjectArraySet>` (cleared before and after use) on mixed sections, and unrolls the 8-corner Voronoi lookup (delegating directly to `worldgen.biome_and_rtree_soa`'s lazy-fiddle fast path when enabled).

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:** [`src/main/java/com/ijwfps/mixin/d11_worldgen/biome_resolver/CachedChunkBiomeResolverMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/biome_resolver/CachedChunkBiomeResolverMixin.java) (`@Overwrite countPossibleBiomesInSection`, `@Overwrite getBiome`)
- **Bridges:** [`src/main/java/com/ijwfps/bridge/worldgen/IjwfpsLazyFiddleAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/worldgen/IjwfpsLazyFiddleAccess.java)
- **Vanilla Parity & Safety Guards:** Always clears `ThreadLocal` biome sets before and after counting so no `Holder<Biome>` references stay pinned; preserves exact 8-corner `bestDist > d` tie-breaking order.
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java), Layer 2 3-dimension `SHA-256`.

</details>

### Measured Impact
- Measured jointly in `W11_worldgen` (`15.83 → 13.85 ms/chunk`, **`-12.5%`** vs. stack) and as prerequisite for `worldgen.biome_and_rtree_soa` (`+2.38%` `WIN_99`).

---

## `worldgen.climate_rtree`

> **Quick Summary (Plain English):** Eliminates per-query `long[7]` array allocations inside Minecraft's multi-noise biome search tree (`Climate.RTree.search`).

| Property | Value |
|---|---|
| **Feature ID** | `worldgen.climate_rtree` |
| **Domain / Risk Band** | `D11` (`d11`) · `R1` |
| **Environment** | Common (Client + Dedicated Server) |
| **Companion Conditions** | Always active *(upstream dependency for `worldgen.biome_and_rtree_soa`)* |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
Every call to `Climate.RTree.search(TargetPoint, DistanceMetric)` invokes `TargetPoint.toParameterArray()`, allocating a brand-new 7-element `long[]` array on the heap.

### Why That Is Slow
V2 `flyover_fresh` JFR profiling (`OPTIMIZATION_PLAN.md`) measured **`1,003.6 MB`** of `toParameterArray()` allocations during chunk exploration.

### How IJWFPS Improves It
Redirects `toParameterArray()` inside `Climate.RTree.search` to populate and return a thread-local `long[7]` buffer (`[temp, humidity, continentalness, erosion, depth, weirdness, 0L]`), remaining active as the zero-allocation safeguard for custom `DistanceMetric` callers that bypass `worldgen.biome_and_rtree_soa`'s direct SoA fast path.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:** [`src/main/java/com/ijwfps/mixin/d11_worldgen/climate_rtree/ClimateRTreeMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/climate_rtree/ClimateRTreeMixin.java) (`@Redirect` on `Climate$TargetPoint#toParameterArray`)
- **Vanilla Parity & Safety Guards:** Thread-local `long[7]` never escapes `search()`; non-destructive `@Redirect` with exact 7-slot layout (`params[6] = 0L`).
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java), Layer 2 3-dimension `SHA-256`.

</details>

### Measured Impact
- Eliminates **`1,003.6 MB`** of `toParameterArray()` heap allocations observed in V2 `flyover_fresh` JFR; paired with `worldgen.biome_and_rtree_soa` (`+2.38%` `WIN_99`).

---

## `worldgen.aquifer_column_cache`

> **Quick Summary (Plain English):** Caches the horizontal geometry of nearby underground water and lava aquifer cells across every 12 vertical blocks in a column—avoiding 91.7% of repeated cell distance math and eliminating per-check `MutableDouble` heap allocations.

| Property | Value |
|---|---|
| **Feature ID** | `worldgen.aquifer_column_cache` |
| **Domain / Risk Band** | `D11` (`d11`) · `R2` (`RFC-033`) |
| **Environment** | Common (Client + Dedicated Server) |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
For every Y voxel inside a chunk column, `NoiseBasedAquifer.computeSubstance` executes a 12-cell triple loop (`x1=0..1, y1=-1..1, z1=0..1`), recalculating cell indices, unpacking `BlockPos.getX/Y/Z`, and recomputing `dx² + dz²` from scratch—even though `xAnchor`, `zAnchor`, and `yAnchor = gridY(blockY + 1)` remain constant across 12 consecutive Y levels. Vanilla also allocates `new MutableDouble(Double.NaN)` on barrier checks and uses boxed `Long2IntMap.computeIfAbsent` in `surfaceLevel`.

### Why That Is Slow
Phase 1 JEP 520 measured **`37,301,654` calls/3s** to `computeSubstance` (`7.20%` self CPU in `W11_worldgen`, `1.25%` in `W7_flight`) plus **`82.58 MiB/trial`** of `MutableDouble` allocations.

### How IJWFPS Improves It
- Caches the 12 surrounding cells' `(index, locY, dx² + dz²)` in three compact `int[12]` arrays (`144 B` total) keyed by `(blockX, blockZ, yAnchor)`—giving an **`11/12` (`91.7%`)** vertical hit rate where the inner loop reduces to `dy = cellLocY[i] - blockY; newDistance = cellXzDistSq[i] + dy * dy`.
- Reuses a single `MutableDouble` scratch field reset via `.setValue(Double.NaN)`.
- Replaces `surfaceLevel`'s boxed `computeIfAbsent` lambda with primitive `surfaceLevelCache.get(key)` + `put(key, computed)`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:** [`src/main/java/com/ijwfps/mixin/d11_worldgen/aquifer_column_cache/NoiseBasedAquiferFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/aquifer_column_cache/NoiseBasedAquiferFastMixin.java) (`@Inject("<init>", RETURN)`, `@Overwrite surfaceLevel`, `@Overwrite computeSubstance`)
- **Vanilla Parity & Safety Guards:** `NoiseBasedAquifer` is strictly single-threaded per chunk. Populates the 12 cached slots in exact vanilla `(x1, y1, z1)` iteration order and preserves `distanceSqr1 >= newDistance` so ties resolve identically to vanilla. Disambiguates genuine `Integer.MIN_VALUE` values in `surfaceLevelCache` via `containsKey(key)`.
- **Covering Tests:** [`src/test/java/com/ijwfps/M5FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M5FeaturesParityTest.java) (`rfc033AquiferColumnCacheMatchesVanillaExactIncludingTies` — 1,000 `jqwik` tries across all 12 `yAnchor` offsets with frequent ties).

</details>

### Measured Impact
- **M5 Isolated LOO (`W11_worldgen`, `n = 2`):** **`+1.59%` faster (`WIN_99`)** (`14.002 → 13.780 ms/chunk`, 95% KJ CI `[+0.51%, +2.66%]`), Overworld `-77.2 ms`, allocations **`-31.9 MiB`**.

---

## `worldgen.ore_vein_and_density_pool`

> **Quick Summary (Plain English):** Skips computing 98,304-float mega-ore-vein richness grids on the ~90% of chunks that contain no mega ore veins, and pools large temporary `DensityBuffer` arrays per worker thread instead of allocating megabytes of float buffers per chunk.

| Property | Value |
|---|---|
| **Feature ID** | `worldgen.ore_vein_and_density_pool` |
| **Domain / Risk Band** | `D11` (`d11`) · `R2` (`RFC-034`) |
| **Environment** | Common (Client + Dedicated Server) |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
During `OreVeinRule.compile`, vanilla eagerly prefills a 98,304-float `richness` `DensityBuffer` on every chunk—even though roughly 90% of chunks have `density <= 0.0F` everywhere—and still evaluates the ore-vein rule on every solid block. Meanwhile, `MaterialRuleContext` allocates fresh unpooled `DensityBuffer` arrays (`1.57 MiB`/chunk) on every chunk generation pass.

### Why That Is Slow
Phase 1 JEP 520 measured `750` `OreVeinRule.compile` calls/3s (`142.5 ms`, `1.92%` self CPU) and **`263.0 MiB/trial`** of unpooled `DensityBuffer.<init>` allocations.

### How IJWFPS Improves It
- **Bounded Worker `DensityBuffer` Pool:** `IjwfpsDensityBufferPool` pools up to `10` float buffers per worker thread (capped at `131,072` floats = `512 KiB` per buffer, supporting exact reuse or slices up to `2×`), explicitly returned when `ChunkTerrainBuilder.fillChunk` finishes.
- **Lazy `OreVeinRule` & Empty-Chunk Short-Circuit:** Prefills `density` and scans for any value `> 0.0F`. If none exist (`~90%` of chunks), returns `CompiledMaterialRules.NULL_EVALUATOR` (which `worldgen.terrain_material_rules` strips entirely!), skipping the 98,304-float `richness` prefill and every per-block check. On genuine vein chunks, `richness` prefills lazily only when a block actually passes `d > 0.0F && random.nextFloat() <= d`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/ore_vein_and_density_pool/MaterialRuleContextPoolMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/ore_vein_and_density_pool/MaterialRuleContextPoolMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/ore_vein_and_density_pool/PrefillableDensityGetterPoolMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/ore_vein_and_density_pool/PrefillableDensityGetterPoolMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/ore_vein_and_density_pool/OreVeinRuleLazyMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/ore_vein_and_density_pool/OreVeinRuleLazyMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/ore_vein_and_density_pool/ChunkTerrainBuilderPoolReleaseMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/ore_vein_and_density_pool/ChunkTerrainBuilderPoolReleaseMixin.java)
- **Core Helpers & Bridges:**
  - [`src/main/java/com/ijwfps/core/worldgen/IjwfpsDensityBufferPool.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/worldgen/IjwfpsDensityBufferPool.java)
  - [`src/main/java/com/ijwfps/core/worldgen/CompiledMaterialRules.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/worldgen/CompiledMaterialRules.java)
  - [`src/main/java/com/ijwfps/bridge/worldgen/IjwfpsMaterialRuleContextAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/worldgen/IjwfpsMaterialRuleContextAccess.java)
  - [`src/main/java/com/ijwfps/bridge/worldgen/IjwfpsDensityGetterAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/worldgen/IjwfpsDensityGetterAccess.java)
- **Vanilla Parity & Safety Guards:** Buffers outside a tracked scope or larger than `131,072` floats bypass pooling (`DensityBuffer.createUnpooled`), preventing leaks or aliasing. Lazy `richness` prefills the exact same `DensityVolume` on demand and preserves the exact `random.nextFloat()` consumption sequence (verified via 3-dimension `SHA-256`).
- **Covering Tests:** [`src/test/java/com/ijwfps/M5FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M5FeaturesParityTest.java) (`rfc034DensityBufferPoolLifecycleAndBounds`).

</details>

### Measured Impact
- **M5 Isolated LOO (`W11_worldgen`, `n = 2`):** **`+1.11%` faster (`WIN_99`)** (`13.901 → 13.747 ms/chunk`, 95% KJ CI `[+0.84%, +1.37%]`), Overworld `-45.8 ms`, allocations **`-56.2 MiB`**.

---

## `worldgen.biome_and_rtree_soa`

> **Quick Summary (Plain English):** Packs Minecraft's 6D climate biome search tree into flat cache-friendly arrays with early-exit pruning, skips allocating `TargetPoint` objects and 85 KiB Voronoi fiddle arrays on uniform biome cells, and replaces `Math.floorMod` with a single bitmask.

| Property | Value |
|---|---|
| **Feature ID** | `worldgen.biome_and_rtree_soa` |
| **Domain / Risk Band** | `D11` (`d11`) · `R2` (`RFC-035`) |
| **Environment** | Common (Client + Dedicated Server) |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | [`worldgen.biome_resolver`](#worldgenbiome_resolver), [`worldgen.climate_rtree`](#worldgenclimate_rtree) |

### How Vanilla Behaves
During biome generation, `Climate.RTree.SubTree.search` chases 8 pointers per child node (`Node → Parameter[7] → 7 Parameter objects`) without early exit; `MultiNoiseBiomeSource` resolves `this.parameters()` (`Either.map`) and allocates a `TargetPoint` on every quart plus 6 unpooled `DensityBuffer`s; `CachedChunkBiomeResolver.<init>` eagerly allocates an 85 KiB `double[] fiddle` array and runs 10,584 LCG operations per chunk; and `BiomeManager.getFiddle` executes signed `Math.floorMod(rval >> 24, 1024)`.

### Why That Is Slow
Phase 1 profiled `CachedChunkBiomeResolver.fill` (`2.73%` self, `307.1 ms` / 519 calls JEP 520), `fiddleDist` (`1.92%`), `Climate$RTree$SubTree.search` (`2.61%`), `Climate.target` (`149.8 MiB/trial`), and `CachedChunkBiomeResolver.<init>` (`94.4 MiB/trial`).

### How IJWFPS Improves It
1. **Contiguous Structure-of-Arrays (`SoA`) `Climate.RTree`:** Flattens each `SubTree`'s children into a single contiguous `long[13 * childCount]` (`min0..max5`, `offsetDistSq`) with monotonic early exit (`if (dist >= minDistance) continue;`) after every dimension.
2. **Zero-`TargetPoint` Lookup & Pooled Biome Density Buffers:** `MultiNoiseBiomeSourceFastMixin` + `ChunkGeneratorBiomePoolMixin` hoist `this.parameters()`, borrow all 6 biome `DensityBuffer`s inside a `try/finally` pool scope, and query `ijwfps$searchDirect(6 quantized longs)` directly.
3. **Lazy Voronoi Fiddle & Bitmask Math:** Removes the eager 85 KiB `double[] fiddle` allocation (`intValue = 3 → 0`); `ijwfps$getBiomeLazy` checks 8-corner `==` reference identity first (`85–90%` hits with zero fiddle math), computing fiddle lazily only at biome borders, and `BiomeManager.getFiddle` replaces `Math.floorMod` with bit-exact `(rval >> 24) & 1023L`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins (8):**
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/biome_and_rtree_soa/BiomeManagerFiddleFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/biome_and_rtree_soa/BiomeManagerFiddleFastMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/biome_and_rtree_soa/CachedChunkBiomeResolverLazyMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/biome_and_rtree_soa/CachedChunkBiomeResolverLazyMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/biome_and_rtree_soa/ChunkGeneratorBiomePoolMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/biome_and_rtree_soa/ChunkGeneratorBiomePoolMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/biome_and_rtree_soa/ClimateParameterListFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/biome_and_rtree_soa/ClimateParameterListFastMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/biome_and_rtree_soa/ClimateRTreeDirectSearchMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/biome_and_rtree_soa/ClimateRTreeDirectSearchMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/biome_and_rtree_soa/ClimateRTreeNodeFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/biome_and_rtree_soa/ClimateRTreeNodeFastMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/biome_and_rtree_soa/ClimateRTreeSubTreeFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/biome_and_rtree_soa/ClimateRTreeSubTreeFastMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/biome_and_rtree_soa/MultiNoiseBiomeSourceFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/biome_and_rtree_soa/MultiNoiseBiomeSourceFastMixin.java)
- **Core Helpers & Bridges:**
  - [`src/main/java/com/ijwfps/core/worldgen/IjwfpsDensityBufferPool.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/worldgen/IjwfpsDensityBufferPool.java)
  - [`src/main/java/com/ijwfps/bridge/worldgen/IjwfpsClimateNodeAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/worldgen/IjwfpsClimateNodeAccess.java)
  - [`src/main/java/com/ijwfps/bridge/worldgen/IjwfpsClimateRTreeAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/worldgen/IjwfpsClimateRTreeAccess.java)
  - [`src/main/java/com/ijwfps/bridge/worldgen/IjwfpsLazyFiddleAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/worldgen/IjwfpsLazyFiddleAccess.java)
- **Vanilla Parity & Safety Guards:** Custom `Climate.DistanceMetric` callers keep vanilla `RTree.search` (still zero-alloc via `worldgen.climate_rtree`); `SubTree` SoA is immutable post-construction (thread-safe); 8-corner `==` identity mathematically guarantees the identical Voronoi winner regardless of fiddle offsets; `ScopeToken` `try/finally` guarantees buffer release even on exception.
- **Covering Tests:** [`src/test/java/com/ijwfps/M5FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M5FeaturesParityTest.java) (`rfc035GetFiddleBitmaskMatchesFloorModExact` — 5,000 `jqwik` tries; `rfc035GetFiddleBoundaryLongs`; `rfc035ClimateSoADistanceAndEarlyExitMatchesVanilla` — 10,000 queries vs. brute-force).

</details>

### Measured Impact
- **M5 Isolated LOO (`W11_worldgen`, `n = 2`):** **`+2.38%` faster (`WIN_99`)** (`14.184 → 13.846 ms/chunk`, 95% KJ CI `[+2.12%, +2.65%]`), Overworld `-100.2 ms`, allocations **`-61.9 MiB`**, GC `-5.0 ms`.
- **JMH (`M5MicroBenchmarks`, `getFiddle1024`):** `0.526 → 0.458 µs/op` (**`1.15×`**, `0 B/op`).

---

## `worldgen.terrain_material_rules`

> **Quick Summary (Plain English):** Compiles Minecraft's deeply nested surface-block rule tree (grass, dirt, sand, terracotta, deepslate, bedrock) into flat fused evaluators, removes millions of G1GC write barriers from cached rule conditions, and hoists chunk-section lookups inside column filling.

| Property | Value |
|---|---|
| **Feature ID** | `worldgen.terrain_material_rules` |
| **Domain / Risk Band** | `D11` (`d11`) · `R3` (`RFC-036`) |
| **Environment** | Common (Client + Dedicated Server) |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
For every solid block generated in a chunk, `ChunkTerrainBuilder.fillColumn` invokes a tree of nested `SequenceRule` and `ConditionRule` lambda evaluators. `LazyYCondition` and `LazyXZCondition` store their cached result in a boxed `@Nullable Boolean` field (firing a G1GC write barrier on every write), while `fillColumn` repeatedly re-fetches `chunk.getSection(...)` and mutates `mutablePos.setY(blockY)` on every single block.

### Why That Is Slow
Phase 1 identified this as the **#1 worldgen CPU block (`21.18%` self CPU in `W11_worldgen`)**: JEP 520 measured `132,864` calls/3s (**`4,663.5 ms`**) to `ChunkTerrainBuilder.fillColumn` (`11.43%` self / `21.07%` incl), `ConditionRule.lambda$compile$0` (`4.29%`), `LazyYCondition.test` (`3.02%`), and `SequenceRule.lambda$compile$0` (`2.44%`).

### How IJWFPS Improves It
1. **Primitive Condition Cache:** Replaces `@Nullable Boolean result` in `LazyYCondition` and `LazyXZCondition` with primitive `boolean`, eliminating roughly 1M G1GC card-mark/SATB write barriers per chunk.
2. **Compiled & Fused `SurfaceRules`:** `CompiledMaterialRules` flattens nested `SequenceRule` chains into `PairSequenceEvaluator` / `FlatSequenceEvaluator`, strips dead `NULL_EVALUATOR` branches (including empty mega-vein chunks from `RFC-034`), prunes unreachable trailing rules after an unconditional `BlockRule`, and fuses `ConditionRule(cond, BlockRule(state))` into a non-capturing `ConditionBlockEvaluator`.
3. **Section-Hoisted `fillColumn`:** Looks up `LevelChunkSection` only when `blockY >> 4` changes (once per 16 blocks instead of per block) and defers `mutablePos.setY(blockY)` strictly to the rare fluid post-processing branches.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins (6):**
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/terrain_material_rules/MaterialRuleContextUpdateAccessor.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/terrain_material_rules/MaterialRuleContextUpdateAccessor.java)
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/terrain_material_rules/LazyYConditionFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/terrain_material_rules/LazyYConditionFastMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/terrain_material_rules/LazyXZConditionFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/terrain_material_rules/LazyXZConditionFastMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/terrain_material_rules/SequenceRuleFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/terrain_material_rules/SequenceRuleFastMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/terrain_material_rules/ConditionRuleFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/terrain_material_rules/ConditionRuleFastMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d11_worldgen/terrain_material_rules/ChunkTerrainBuilderFastColumnMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d11_worldgen/terrain_material_rules/ChunkTerrainBuilderFastColumnMixin.java)
- **Core Helpers:** [`src/main/java/com/ijwfps/core/worldgen/CompiledMaterialRules.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/worldgen/CompiledMaterialRules.java)
- **Vanilla Parity & Safety Guards:** Keeps `cachedSection.setBlockState(..., false)` intact so `Lithium`'s `LithiumSectionData.trackBlockStateChange` counts stay 100% accurate; custom modded `MaterialRule`s compile unmodified in exact short-circuit order; `lastUpdate` keeps vanilla's initial sentinel so the first `test()` always evaluates `compute()`.
- **Covering Tests:** [`src/test/java/com/ijwfps/M5FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M5FeaturesParityTest.java) (`rfc036CompiledMaterialRulesFlattenAndFuseExact`), Layer 2 3-dimension `SHA-256`.

</details>

### Measured Impact
- **M5 Isolated LOO (`W11_worldgen`, `n = 2`):** **`+2.88%` faster (`WIN_99`)** (`14.139 → 13.732 ms/chunk`, 95% KJ CI `[+1.69%, +4.05%]`, Overworld `-124.5 ms`, allocs `-9.4 MiB` — largest single M5 worldgen driver).
- **Combined Final V4 Release (`W11_worldgen`, `n = 5`):** **`15.83 → 13.85 ms/chunk` (`-12.5%` vs. 16-mod stack, `-13.8%` vs. Vanilla `16.07 ms/chunk`)**, with bit-exact 3-dimension `SHA-256` parity (`31e5ae67...862c5ff`).
