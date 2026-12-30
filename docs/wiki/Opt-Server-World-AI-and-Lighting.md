# Server, World, AI & Lighting (Domains D9 & D10)

Domains **D9** (Server Tick Loop & Chunk Access) and **D10** (World Mechanics, Paletted Storage, Entity AI & Lighting) target Minecraft's logical server tick (**MSPT**) and dedicated-server scalability—complementing Lithium without duplicating or colliding with Lithium's mixins.

In final V4 release benchmarks (`STACK_NO_IJW → STACK_V4`), these 9 features cut dense-entity server MSPT (`W8_entities_srv`) by **`-18.4%`** vs. the 16-mod stack (**`-50.3%` vs. Vanilla**, `27.78 → 13.80 ms`), light update time (`W10_lighting`) by **`-4.7%`** (`-7.6%` vs. Vanilla), and paletted block-read stress (`W9_redstone`) by **`-13.3%`** (`-23.0%` vs. Vanilla).

## Features on This Page (`9` Features · `19` Common Mixins)

| Feature ID | Domain | Risk | Era / RFC | Active on 17-Mod Stack | Summary |
|---|---|---|---|---|---|
| [`server.chunk_cache_spatial`](#serverchunk_cache_spatial) | `D9` | `R2` | **`RFC-030`** (M4) | Active | `8×8` (`128×128` block) direct-mapped spatial chunk cache on `ServerChunkCache` via zero-wrapper `ServerLevel.getChunk` override |
| [`world.paletted_container`](#worldpaletted_container) | `D10` | `R2` | V2/V3 Foundation | Active | Inlined 4-bit indexing, `ZeroBitStorage` fast path, uniform-section query, and bulk sub-box unpacking |
| [`world.simple_bit_storage`](#worldsimple_bit_storage) | `D10` | `R1` | V2/V3 Foundation | Auto-disabled (`conflictsWith: lithium`) | Replaces Apache Commons `Validate.inclusiveBetween` with an inlinable primitive bounds check |
| [`world.entity_fluid_interaction`](#worldentity_fluid_interaction) | `D10` | `R1` | V2/V3 Foundation | Active | Returns `Collections.emptyIterator()` across all 13 fluid query methods when an entity is dry |
| [`ai.nearest_item_min_scan`](#ainearest_item_min_scan) | `D10` | `R1` | **`RFC-022`** (M4) | Active | Replaces `O(N log N)` TimSort + Stream in `NearestItemSensor` with single-pass `O(N)` min-scan (`+13.95%` MSPT!) |
| [`world.entity_block_effects_fast`](#worldentity_block_effects_fast) | `D10` | `R1` | **`RFC-024`** (M4) | Active | Reorders `Entity.isOnFire()`, skips empty `StepBasedCollector` passes, and reuses `IjwfpsInsideBlockVisitor` |
| [`ai.pathfinder_zero_alloc`](#aipathfinder_zero_alloc) | `D10` | `R2` | **`RFC-025`** (M4) | Active | 32-bit `PathTypeBitmask` replacing `EnumSet`, 4 scratch `MutableBlockPos`, and linear `reconstructPath` (`-16.6%` allocs) |
| [`ai.nearest_living_and_brain`](#ainearest_living_and_brain) | `D10` | `R2` | **`RFC-026`** (M4) | Active | Schwartzian stable distance sort, lazy 1-slot LOS cache, and zero-`Optional` `Brain` `PureMemory` triggers |
| [`lighting.propagation_fast_path`](#lightingpropagation_fast_path) | `D10` | `R2` | **`RFC-028`** (M4) | Active | Scalar MRU `DataLayerStorageMap`, COW-cached writable layers, interior `1..14` propagation fast path, and cached sky chunk sources |

---

## Domain D9: Server Tick & Chunk Access

## `server.chunk_cache_spatial`

> **Quick Summary (Plain English):** Adds a 64-slot (`8×8` chunk = `128×128` block) direct-mapped chunk lookup table to `ServerChunkCache` accessed via a direct Java override on `ServerLevel.getChunk`—eliminating 4-slot cache thrashing in dense villages and redstone builds without allocating Mixin wrappers or conflicting with Lithium or ModernFix.

| Property | Value |
|---|---|
| **Feature ID** | `server.chunk_cache_spatial` |
| **Domain / Risk Band** | `D9` (`d9`) · `R2` (**`RFC-030`**, Milestone M4) |
| **Environment** | Common (Client + Server) |
| **Companion Conditions** | Always active (zero collision with `Lithium` or `ModernFix`) |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
`Level.getChunk` delegates to `ServerChunkCache.getChunk`, which only holds a 4-slot linear shift cache (`lastChunkPos[4]` / `lastChunk[4]`). Even with Lithium's `@Overwrite` and ModernFix's dead-server guard, entities and redstone spanning 9–36 chunks constantly thrash the 4-slot cache.

### Why That Is Slow
Baseline JEP 520 measured **`9,256,383` calls/3s** (`3.68%` self CPU) in `W8_entities_srv` and **`4,348,627` calls/3s** (`4.87%` self CPU) in `W9_redstone`. Earlier prototypes using `@Inject(cancellable=true)` (`1.69%` `CIR` allocs) or `@WrapMethod` (`+16.3 MiB/s` `Operation` wrapper allocs) added allocation overhead on `W8`.

### How IJWFPS Improves It
Uses a direct Java `@Override` of inherited `Level.getChunk` on `ServerLevel` (zero Mixin injector/wrapper allocation). For `status == ChunkStatus.FULL`, checks a 64-entry (`8×8`) direct-mapped spatial cache (`long[64]` + `ChunkAccess[64]`, `768 B`) on `ServerChunkCache` indexed by `((x & 7) << 3) | (z & 7)`—delivering zero conflict misses across any `128×128` block area and zero shift loops.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d9_server/chunk_cache_spatial/ServerChunkCacheSpatialMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d9_server/chunk_cache_spatial/ServerChunkCacheSpatialMixin.java) (`IjwfpsSpatialChunkCache`, `<init>`, `clearCache`)
  - [`src/main/java/com/ijwfps/mixin/d9_server/chunk_cache_spatial/ServerLevelSpatialChunkMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d9_server/chunk_cache_spatial/ServerLevelSpatialChunkMixin.java) (direct Java `@Override getChunk`)
- **Bridges:** [`src/main/java/com/ijwfps/bridge/server/IjwfpsSpatialChunkCache.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/server/IjwfpsSpatialChunkCache.java)
- **Vanilla Parity & Safety Guards:**
  - Checks `Thread.currentThread() == this.mainThread`; off-thread callers bypass straight to `this.getChunk(x, z, ChunkStatus.FULL, load)`.
  - Dirty-flagged and fully cleared at `HEAD` of `ServerChunkCache.clearCache()`, ensuring unloaded `LevelChunk`s are never retained or returned stale.
  - Never caches `null` or `EmptyLevelChunk`; preserves vanilla's `IllegalStateException("Should always be able to create a chunk!")` when `load == true`.
  - Never injects into `ServerChunkCache.getChunk`, keeping ModernFix's dead-server guard and Lithium's `ChunkHolderExtended` last-access tracking untouched on misses.
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java), Layer 2 3-dimension save/reload `SHA-256`.

</details>

### Measured Impact
- **M4 Isolated LOO (`M4_GATE4_REPORT.md`, `W8_entities_srv`, `n = 2`, final v3):** **`13.89 → 13.64 ms` (`+1.82%` MSPT)**, p95 **`-3.4%`**, server allocs **`-2.2 MiB/s`** (`2/2` trials faster).

---

## Domain D10: World Mechanics, Palettes, AI & Lighting

## `world.paletted_container`

> **Quick Summary (Plain English):** Inlines 16³ block coordinate indexing, bypasses bit-storage dispatch on uniform single-block sections, and exposes fast uniform-value checks and bulk sub-box unpacking for chunk meshing and NBT saving.

| Property | Value |
|---|---|
| **Feature ID** | `world.paletted_container` |
| **Domain / Risk Band** | `D10` (`d10`) · `R2` (V2/V3 Foundation; extended by `RFC-018`) |
| **Environment** | Common (Client + Server) |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None *(depended on by 4 D5 meshing features)* |

### How Vanilla Behaves
`PalettedContainer.get(x, y, z)` computes the flat index via virtual `strategy.getIndex(x, y, z)`, reads volatile `data`, and executes virtual `BitStorage.get(index)` even on uniform `ZeroBitStorage` sections before `palette.valueFor(...)`. It also provides no uniform-value probe or bulk sub-box unpacker.

### Why That Is Slow
V3 profiling measured `PalettedContainer.get` at **`7.8–7.9%` of Server CPU** (unpatched by Lithium) and a primary hot loop inside terrain meshing and biome slicing.

### How IJWFPS Improves It
Caches `strategy.bitsPerAxis` at construction, specializing 16³ block sections (`bpa == 4`) to inline `((y << 8) | (z << 4) | x)` with zero strategy dispatch; short-circuits `storage instanceof ZeroBitStorage` directly to `palette.valueFor(0)`; and implements `ijwfps$tryGetSingleValue()` (used by Sodium uniform cloning and [`io.chunk_serialize_direct_nbt`](Opt-Serialization-NBT-and-IO#iochunk_serialize_direct_nbt)) plus `ijwfps$unpackSubBox(...)` (delegating to [`PalettedSubBoxUnpacker`](Opt-Terrain-Meshing-and-Culling#worldpaletted_subbox_word_unpack)).

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d10_world/paletted_container/PalettedContainerFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/paletted_container/PalettedContainerFastMixin.java) (`<init>*`, `@Overwrite get(x,y,z)`, `@Overwrite get(index)`, `IjwfpsPalettedContainerAccess`)
- **Core Helpers & Bridges:** `PalettedSubBoxUnpacker`, `IjwfpsPalettedContainerAccess`, `IjwfpsBitStorageRawAccess`.
- **Vanilla Parity & Safety Guards:**
  - Snapshots volatile `this.data` once into a local per call for atomic `(storage, palette)` consistency without altering Lithium locking semantics.
  - `ijwfps$unpackSubBox` validates `values.length == s.entryCount()` and falls back to `s.getIndex(x, y, z)` for non-16³ strategies (such as 4³ biomes).
- **Covering Tests:** [`src/test/java/com/ijwfps/Tier1To3ParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/Tier1To3ParityTest.java), [`src/test/java/com/ijwfps/M3FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M3FeaturesParityTest.java).

</details>

### Measured Impact
- **Final V4 Release (`W9_redstone` Palette Reads, `n = 5`):** `193.1 ms` (Vanilla) → `171.5 ms` (`STACK_NO_IJW`) → **`148.7 ms` (`STACK_V4`, `-13.3%` vs. Stack, `-23.0%` vs. Vanilla)**.

---

## `world.simple_bit_storage`

> **Quick Summary (Plain English):** Replaces Apache Commons `Validate.inclusiveBetween` inside `SimpleBitStorage` with a tiny inlinable primitive bounds check when Lithium is not installed.

| Property | Value |
|---|---|
| **Feature ID** | `world.simple_bit_storage` |
| **Domain / Risk Band** | `D10` (`d10`) · `R1` (V2/V3 Vanilla-Mode Fallback) |
| **Environment** | Common (Client + Server) |
| **Companion Conditions** | Auto-disabled when `lithium` is installed (`conflictsWith: ["lithium"]`) |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
`SimpleBitStorage.get`, `set`, and `getAndSet` call Apache Commons `Validate.inclusiveBetween(long, long, long)` (1–2× per call), pulling in varargs/formatting machinery that bloats hot bit-storage bytecode.

### Why That Is Slow
Inflates inlining budgets on one of the most frequently called low-level chunk storage methods whenever Lithium's `chunk.no_validation` is absent.

### How IJWFPS Improves It
Redirects `Validate.inclusiveBetween` to a minimal primitive range check (`if (value < start || value > end) throw new IllegalArgumentException(...)`) that HotSpot C2 inlines trivially.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d10_world/simple_bit_storage/SimpleBitStorageNoValidationMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/simple_bit_storage/SimpleBitStorageNoValidationMixin.java) (`@Redirect` on `Validate.inclusiveBetween` in `get`, `set`, `getAndSet`)
- **Vanilla Parity & Safety Guards:** Keeps full bounds validation and exact Apache Commons `IllegalArgumentException` message text; automatically disabled when Lithium is loaded (`conflictsWith("lithium")`).
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java), True Vanilla-Only stability matrix (`5/5` tracks PASS).

</details>

### Measured Impact
- **Jointly Measured (Vanilla-Only Mode):** Auto-disabled on the 17-mod stack (`conflictsWith("lithium")`); verified in `v4_release_vanilla_only` (`5/5` tracks PASS, `0` errors).

---

## `world.entity_fluid_interaction`

> **Quick Summary (Plain English):** Skips allocating `ArrayList$Itr` iterators across all 13 fluid-query methods on every dry entity tick by returning `Collections.emptyIterator()` whenever `fluidTrackers` is empty.

| Property | Value |
|---|---|
| **Feature ID** | `world.entity_fluid_interaction` |
| **Domain / Risk Band** | `D10` (`d10`) · `R1` (V2/V3 Foundation) |
| **Environment** | Common (Client + Server) |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
`EntityFluidInteraction` uses enhanced-for loops (`List.iterator()`) over `fluidTrackers` across 13 fluid query methods (`getFluidHeight`, `isInFluid`, `getDrag`, `applyCurrentsTo`, etc.) on every entity tick even when the entity is completely dry.

### Why That Is Slow
Allocates short-lived `ArrayList$Itr` objects on dry entities whenever C2 cannot scalar-replace the iterator.

### How IJWFPS Improves It
Applies a single non-destructive `@Redirect` across all 13 methods returning `list.isEmpty() ? Collections.emptyIterator() : list.iterator()`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d10_world/entity_fluid_interaction/EntityFluidInteractionFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/entity_fluid_interaction/EntityFluidInteractionFastMixin.java) (`@Redirect` on `List;iterator()` across 13 methods)
- **Vanilla Parity & Safety Guards:** Zero `@Overwrite`s, zero `CallbackInfo`; identical `hasNext() == false` behavior on empty lists and untouched `list.iterator()` when any fluid tracker is present.
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java), Layer 2 3-dim `SHA-256`.

</details>

### Measured Impact
- **Jointly Measured (V3/V4 Server Baseline):** Contributes jointly to `W8_entities_srv` (`16.91 → 13.80 ms` MSPT, `-18.4%` vs. Stack, `-21.9%` server allocations).

---

## `ai.nearest_item_min_scan`

> **Quick Summary (Plain English):** Replaces `NearestItemSensor`'s full `O(N log N)` TimSort + Stream pipeline with a single `O(N)` minimum-distance pass that skips expensive pickup/line-of-sight checks for items farther than the best candidate found so far—cutting dense-villager server MSPT by nearly 14% on its own.

| Property | Value |
|---|---|
| **Feature ID** | `ai.nearest_item_min_scan` |
| **Domain / Risk Band** | `D10` (`d10`) · `R1` (**`RFC-022`**, Milestone M4) |
| **Environment** | Common (Client + Server) |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
`NearestItemSensor.doTick` collects all `ItemEntity` instances within a `64×32×64` box, sorts the entire list with `items.sort(Comparator.comparingDouble(body::distanceToSqr))` (`O(N log N)` TimSort), and then streams `.filter(wantsToPickUp).filter(closerThan 32).filter(hasLineOfSight).findFirst()`.

### Why That Is Slow
This was the **#1 server tick bottleneck** in `W8_entities_srv`: Phase 1 JEP 520 measured `2,389` calls/3s (`867.2 ms`), with `Comparator.comparingDouble` (`10.46%` self) + `TimSort` (`6.48%` self) + `Villager.wantsToPickUp` (`3.39%` incl) consuming **`16–17%` of total Server CPU** alongside TimSort temporary arrays and Stream allocations.

### How IJWFPS Improves It
Runs a single-pass `O(N)` indexed loop tracking `best` and `bestDistSq` (initialized to `32.0 × 32.0 = 1024.0`). Computes `distSq = body.distanceToSqr(item)` once per item and prunes via `if (!(distSq < bestDistSq)) continue;` *before* evaluating expensive `wantsToPickUp` and `hasLineOfSight` predicates.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d10_world/nearest_item_min_scan/NearestItemSensorFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/nearest_item_min_scan/NearestItemSensorFastMixin.java) (`@Inject(HEAD, cancellable=true)` on `doTick`)
- **Vanilla Parity & Safety Guards:**
  - Strict `<` (`distSq < bestDistSq`) in `getEntitiesOfClass` order guarantees earlier items beat later ties identically to stable `TimSort` + `.findFirst()`.
  - `!(distSq < bestDistSq)` safely rejects `Double.NaN` and the exact `1024.0` boundary (matching vanilla `closerThan(body, 32.0)` strict `< 1024.0`).
  - Evaluates `wantsToPickUp` before `hasLineOfSight` in identical vanilla order.
- **Covering Tests:** [`src/test/java/com/ijwfps/M4FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M4FeaturesParityTest.java) (`rfc022SinglePassMinScanMatchesVanillaTimSortFindFirst` — 1,000 `jqwik` tries covering ties, `0.0`, `1023.999999`, `1024.0`, `1024.000001`, `NaN`).

</details>

### Measured Impact
- **JMH Microbenchmarks (`M4MicroBenchmarks`, `N = 64`):** `2.338 → 0.029 µs/op` (**`80.6×` faster**), allocations **`640 → 0 B/op`**.
- **M4 S1 `MethodTiming`:** `NearestItemSensor.doTick` dropped `358.25 → 74.80 µs` (**`4.79×` faster**).
- **M4 Isolated LOO (`M4_GATE4_REPORT.md`, `W8_entities_srv`):** **`15.92 → 13.69 ms` (`+13.95%` MSPT improvement, `WIN_99`)**—the primary driver of M4!

---

## `world.entity_block_effects_fast`

> **Quick Summary (Plain English):** Speeds up every entity's per-tick inside-block check by checking fire ticks before virtual `fireImmune()`, skipping empty `StepBasedCollector` passes, and reusing a per-entity visitor instead of allocating an `AtomicInteger` and 10-capture lambda every tick.

| Property | Value |
|---|---|
| **Feature ID** | `world.entity_block_effects_fast` |
| **Domain / Risk Band** | `D10` (`d10`) · `R1` (**`RFC-024`**, Milestone M4) |
| **Environment** | Common (Client + Server) |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
1. `Entity.isOnFire()` calls virtual `!this.fireImmune()` *before* checking `remainingFireTicks > 0` (triggering `SynchedEntityData` + `DataComponents` reads on `ItemEntity` every tick).
2. `StepBasedCollector.flushStep()` and `applyAndClear()` iterate empty `EnumMap`/`ArrayList` containers on every normal tick when no block effect was added.
3. `Entity.checkInsideBlocks` unconditionally clears `visitedBlocks` when empty and allocates a fresh `AtomicInteger` plus a 10-capture `BlockStepVisitor` lambda on every tick.

### Why That Is Slow
Baseline JEP 520 measured `Entity.applyEffectsFromBlocks` at `753.3 ms` (`713K` calls/3s) in `W8_entities_srv` and `466.1 ms` (`408K` calls/3s, `7.45%` incl CPU) in `W9_redstone`.

### How IJWFPS Improves It
Reorders `Entity.isOnFire()` to short-circuit `return false` when `remainingFireTicks <= 0` (and client fire flag unset) before calling `fireImmune()`; tracks `boolean hasStepEffects` on `StepBasedCollector` to skip empty `flushStep()`/`applyAndClear()`; skips `visitedBlocks.clear()` when empty; and reuses a per-entity `IjwfpsInsideBlockVisitor` inside `Entity.checkInsideBlocks`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d10_world/entity_block_effects_fast/StepBasedCollectorFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/entity_block_effects_fast/StepBasedCollectorFastMixin.java) (`apply`, `runBefore`, `runAfter`, `flushStep`, `applyAndClear`)
  - [`src/main/java/com/ijwfps/mixin/d10_world/entity_block_effects_fast/EntityBlockEffectsFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/entity_block_effects_fast/EntityBlockEffectsFastMixin.java) (`@Overwrite isOnFire`, `@Redirect LongSet.clear`, `@Overwrite checkInsideBlocks`)
- **Core Helpers & Bridges:** [`src/main/java/com/ijwfps/core/server/IjwfpsInsideBlockVisitor.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/server/IjwfpsInsideBlockVisitor.java), [`src/main/java/com/ijwfps/bridge/server/IjwfpsEntityInsideAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/server/IjwfpsEntityInsideAccess.java).
- **Vanilla Parity & Safety Guards:**
  - **Reentrancy protection:** `IjwfpsInsideBlockVisitor.inUse` detects nested `checkInsideBlocks` calls (e.g., if `entityInside` teleports the entity) and allocates an unpooled temporary visitor; `finally` nulls all transient refs on the pooled instance.
  - Preserves exact `CrashReport` categories, `DebugSubscriptions.ENTITY_BLOCK_INTERSECTIONS`, `lastStep = -1` reset, and `this.level != null` null safety.
- **Covering Tests:** [`src/test/java/com/ijwfps/M4FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M4FeaturesParityTest.java) (`rfc024IsOnFireTruthTableMatchesVanilla` — exhaustive 32-state truth table).

</details>

### Measured Impact
- **M4 S1 `MethodTiming` (`Entity.applyEffectsFromBlocks`):** **`-5.1%`** (`W8`), **`-12.0%`** (`W9`), **`-19.7%`** (`W10`).
- **M4 Isolated LOO (`M4_GATE4_REPORT.md`, `W8_entities_srv`, `n = 2`):** **`13.68 → 13.55 ms` (`+0.94%` MSPT, `2/2` faster, `-3.4 MiB/s` allocs)**.

---

## `ai.pathfinder_zero_alloc`

> **Quick Summary (Plain English):** Replaces per-node `EnumSet<PathType>`, `BlockPos`, and lambda allocations in mob pathfinding with a 32-bit bitmask and four dedicated scratch `MutableBlockPos` fields, and fixes quadratic path reconstruction—cutting server allocations by 16.6% and GC pauses by 24.8%.

| Property | Value |
|---|---|
| **Feature ID** | `ai.pathfinder_zero_alloc` |
| **Domain / Risk Band** | `D10` (`d10`) · `R2` (**`RFC-025`**, Milestone M4) |
| **Environment** | Common (Client + Server) |
| **Companion Conditions** | Always active (zero overlap with `Lithium`'s `WalkNodeEvaluatorMixin`) |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
`WalkNodeEvaluator` allocates fresh `BlockPos`/`MutableBlockPos` in `getNeighbors`, `getFloorLevel`, `findAcceptedNode`, and `getPathType`; allocates a capturing `computeIfAbsent` lambda in `getCachedPathType`; and allocates an `EnumSet<PathType>` inside `getPathTypeOfMob` on every candidate node. `PathFinder.findPath` streams `targets.stream().collect(Collectors.toMap(...))` even for single targets, and `reconstructPath` prepends via `O(L²)` `list.add(0, node)`.

### Why That Is Slow
Baseline JEP 520 measured `3.22M` calls/3s (`322.0 ms`) to `WalkNodeEvaluator.findAcceptedNode` and `4.4%` CPU + **`~193 MiB/trial`** of allocations in `W8_entities_srv` (`79.0 MiB` `MutableBlockPos`, `76.2 MiB` `BlockPos.below`, `37.5 MiB` `EnumSet.noneOf`).

### How IJWFPS Improves It
1. **32-Bit `PathTypeBitmask`:** Replaces `EnumSet<PathType>` in `getPathTypeOfMob` with an `int mask`, resolving single-bit paths in `O(1)` (`(mask & (mask - 1)) == 0`) and multi-bit masks in ascending enum ordinal order via `Integer.numberOfTrailingZeros` + `m &= (m - 1)`.
2. **4 Non-Aliasing Scratch `MutableBlockPos` & Direct Map Lookup:** Eliminates `BlockPos` and `computeIfAbsent` lambda allocations across all 4 `WalkNodeEvaluator` hot methods.
3. **Streamless `findPath` & `O(L)` `reconstructPath`:** Uses `Collections.singletonMap` for 1-target paths (the common case) and `ArrayList.add` + `Collections.reverse` instead of `add(0, n)`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d10_world/pathfinder_zero_alloc/WalkNodeEvaluatorZeroAllocMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/pathfinder_zero_alloc/WalkNodeEvaluatorZeroAllocMixin.java) (`<init>`, 4 `@Redirect`s, `getCachedPathType`, `getPathTypeOfMob`)
  - [`src/main/java/com/ijwfps/mixin/d10_world/pathfinder_zero_alloc/PathFinderZeroAllocMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/pathfinder_zero_alloc/PathFinderZeroAllocMixin.java) (`findPath`, `reconstructPath`)
- **Core Helpers:** [`src/main/java/com/ijwfps/core/server/PathTypeBitmask.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/server/PathTypeBitmask.java)
- **Vanilla Parity & Safety Guards:**
  - Checks `PathTypeBitmask.FITS_32` (`PathType.values().length <= 32`) and `ClassValue<Boolean> usesVanillaMobBB(this.getClass())` (accepts `WalkNodeEvaluator`, `AmphibiousNodeEvaluator`, `FlyNodeEvaluator`; falls back to vanilla on any modded subclass overriding `getPathTypeWithinMobBB`).
  - Preserves exact `EnumSet` ordinal priority, negative-malus early return, `malus >= bestMalus` tie-breaking, and `BIG_MOBS_CLOSE_TO_DANGER` / `OPEN` rules.
  - Zero overlap with Lithium's `WalkNodeEvaluatorMixin` / `PathNodeCache`.
- **Covering Tests:** [`src/test/java/com/ijwfps/M4FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M4FeaturesParityTest.java) (`rfc025PathTypeBitmaskMetadataAndSubclassGuards`, `rfc025PathTypeBitmaskMatchesVanillaEnumSet` — 1,000 `jqwik` tries).

</details>

### Measured Impact
- **JMH Microbenchmarks (`M4MicroBenchmarks`, 32× MobBB):** `0.122 → 0.100 µs/op` (**`1.22×`**).
- **M4 S1 `MethodTiming`:** `WalkNodeEvaluator.getPathTypeOfMob` **`2.0×` faster** (`0.20 → 0.10 µs`); `PathFinder.findPath` **`-9.3%`** (`100.92 → 91.55 µs`).
- **M4 Isolated LOO (`M4_GATE4_REPORT.md`, `W8_entities_srv`):** **`13.79 → 13.49 ms` (`+2.15%` MSPT)**, p95 **`-6.5%`**, server allocs **`-16.6%` (`-23.2 MiB/s`)**, GC pause **`-24.8%`**.

---

## `ai.nearest_living_and_brain`

> **Quick Summary (Plain English):** Precomputes entity distances once before sorting in `NearestLivingEntitySensor`, defers allocating line-of-sight hash maps until 2+ targets are actually queried, and eliminates `Optional` boxing inside mob `Brain` memory checks.

| Property | Value |
|---|---|
| **Feature ID** | `ai.nearest_living_and_brain` |
| **Domain / Risk Band** | `D10` (`d10`) · `R2` (**`RFC-026`**, Milestone M4) |
| **Environment** | Common (Client + Server) |
| **Companion Conditions** | Always active (zero collision with `Lithium`'s `BrainMixin`) |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
1. `NearestLivingEntitySensor.doTick` sorts nearby entities with `List.sort(Comparator.comparingDouble(entity::distanceToSqr))`, calling `distanceToSqr` `2 N log N` times via a capturing lambda.
2. `NearestVisibleLivingEntities.<init>` eagerly allocates an `Object2BooleanOpenHashMap(nearbyEntities.size())` + capturing lambda even if 0 or 1 targets are checked before the next sensor cycle.
3. `BehaviorBuilder$PureMemory$1.tryTrigger` wraps every `Brain` memory slot in `Optional.ofNullable(...)` even when the trigger immediately fails.

### Why That Is Slow
Redundant distance recomputations, TimSort allocations, unused per-mob line-of-sight maps, and per-tick `Optional` boxing accumulate across large groups of villagers and mobs.

### How IJWFPS Improves It
1. **Schwartzian Distance Sort (`EntityDistanceSort`):** Precomputes `origin.distanceToSqr(e)` once per entity (`N` calls) into bounded `ThreadLocal` scratch arrays (`max 2,048`), fast-pathing `n <= 2` and already-sorted lists, and sorting stably with insertion sort (`n <= 32`) or bottom-up merge sort (`n > 32`).
2. **Lazy 1-Slot LOS Predicate (`IjwfpsLazyLineOfSightPredicate`):** Caches the first queried target inline (`0` map allocation), only creating a compact `Object2ByteOpenHashMap` if 2+ distinct targets are queried.
3. **Zero-`Optional` `PureMemory` Triggers:** Reads `MemorySlot` directly via `IjwfpsBrainMemoryAccess.ijwfps$getMemorySlot`, returning `null` / `IdF` / `Const` directly for `Present` and `Absent` conditions.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d10_world/nearest_living_and_brain/NearestLivingEntitySensorFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/nearest_living_and_brain/NearestLivingEntitySensorFastMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d10_world/nearest_living_and_brain/NearestVisibleLivingEntitiesLazyMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/nearest_living_and_brain/NearestVisibleLivingEntitiesLazyMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d10_world/nearest_living_and_brain/BrainMemorySlotAccessMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/nearest_living_and_brain/BrainMemorySlotAccessMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d10_world/nearest_living_and_brain/BehaviorBuilderPureMemoryFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/nearest_living_and_brain/BehaviorBuilderPureMemoryFastMixin.java)
- **Core Helpers & Bridges:** [`src/main/java/com/ijwfps/core/server/EntityDistanceSort.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/server/EntityDistanceSort.java), [`src/main/java/com/ijwfps/core/server/IjwfpsLazyLineOfSightPredicate.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/server/IjwfpsLazyLineOfSightPredicate.java), [`src/main/java/com/ijwfps/bridge/server/IjwfpsBrainMemoryAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/server/IjwfpsBrainMemoryAccess.java).
- **Vanilla Parity & Safety Guards:**
  - Exact `Double.compare` stability matching `TimSort` across ties, `±0.0`, and `NaN`; clears `objs[]`/`tmpObjs[]` immediately so no `Entity` leaks into `ThreadLocal` scratch; lists `> 2,048` fall back to vanilla `list.sort`.
  - Non-`Present`/`Absent` custom `MemoryCondition`s delegate verbatim to `cond.createAccessor(...)`; never touches Lithium's `Brain.startEachNonRunningBehavior`.
- **Covering Tests:** [`src/test/java/com/ijwfps/M4FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M4FeaturesParityTest.java) (`rfc026EntityDistanceSortMatchesStableTimSort` — 500 `jqwik` tries).

</details>

### Measured Impact
- **JMH Microbenchmarks (`M4MicroBenchmarks`, `N = 48`):** `2.782 → 1.245 µs/op` (**`2.23×` faster**), allocations **`256 → 0 B/op`**.
- **M4 S1 `MethodTiming`:** `NearestLivingEntitySensor.doTick` dropped **`68.70 → 54.20 µs` (`-21.1%`)**.
- **M4 Isolated LOO (`M4_GATE4_REPORT.md`, `W8_entities_srv`, `n = 2`):** **`13.64 → 13.53 ms` (`+0.80%` MSPT, `2/2` faster, `-4.7 MiB/s` allocs)**.

---

## `lighting.propagation_fast_path`

> **Quick Summary (Plain English):** Speeds up block and sky light propagation by replacing heap-allocated MRU arrays with inline scalar fields, caching the current writable light nibble layer, hoisting section and chunk lookups across all 6 neighbors for interior voxels (`1..14`), and routing `SkyLightEngine.getChunkSources` through the 2-slot chunk cache.

| Property | Value |
|---|---|
| **Feature ID** | `lighting.propagation_fast_path` |
| **Domain / Risk Band** | `D10` (`d10`) · `R2` (**`RFC-028`**, Milestone M4) |
| **Environment** | Common (Client + Server) |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
1. `DataLayerStorageMap.getLayer` scans heap-allocated `long[2]`/`DataLayer[2]` arrays with a shift loop.
2. `LayerLightSectionStorage.setStoredLevel` re-looks up the `DataLayer`, probes `changedSections`, and calls `SectionPos.aroundAndAtBlockPos` (allocating a capturing `LongConsumer` and probing `sectionsAffectedByLightUpdates` up to 8× even for interior blocks).
3. `BlockLightEngine` and `SkyLightEngine` re-query `DataLayer` and `LightChunk` up to `6–18×` per popped voxel even when the voxel lies strictly inside `(1..14)` on all 3 axes (~68% of all voxels, where every neighbor belongs to the exact same section and chunk).
4. `SkyLightEngine.getChunkSources` calls `chunkSource.getChunkForLighting` directly, bypassing `LightEngine.getChunk`'s 2-slot cache.

### Why That Is Slow
Baseline JEP 520 measured **`69,600,930` calls/3s** to `DataLayerStorageMap.getLayer` (**`15.35%` self / `18.32%` incl CPU**) and `985,887` calls (`492.9 ms`) to `BlockLightEngine.propagateIncrease` in `W10_lighting` (plus `40.3M` `getLayer` calls in `W11_worldgen`).

### How IJWFPS Improves It
1. **Inline Scalar MRU (`DataLayerStorageMapFastMixin`):** Replaces `long[2]`/`DataLayer[2]` arrays with 4 inline scalar fields (`key0/1`, `layer0/1`) while keeping vanilla's flat `Long2ObjectOpenHashMap` intact (avoiding V3's hash-collision regression).
2. **COW-Cached Writable Layer & Lambda-Free Border Marking (`LayerLightSectionStorageFastMixin`):** Caches the last copy-on-write verified writable `DataLayer` and last affected interior section, collapsing interior marking to a single `sectionPos != lastAffectedSection` check and computing minimal 2/4/8 border sections with zero lambda allocation.
3. **Interior `1..14` Fast Propagation (`BlockLightEngineFastMixin`, `SkyLightEngineFastMixin`):** Hoists `DataLayer` once per interior voxel, upgrades to COW-safe writable lazily only on the first actual write, fetches `LightChunk` at most once (skipping `LightChunk` completely in `SkyLightEngine.propagateDecrease`), and updates all 6 neighbors directly.
4. **Scoped Sky Chunk Caching (`LightEngineStateMixin`):** Routes `SkyLightEngine.getChunkSources` through `LightEngine.getChunk`'s 2-slot cache strictly while `runLightUpdates()` is active.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d10_world/lighting_propagation_fast_path/DataLayerStorageMapFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/lighting_propagation_fast_path/DataLayerStorageMapFastMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d10_world/lighting_propagation_fast_path/LayerLightSectionStorageFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/lighting_propagation_fast_path/LayerLightSectionStorageFastMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d10_world/lighting_propagation_fast_path/LightEngineStateMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/lighting_propagation_fast_path/LightEngineStateMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d10_world/lighting_propagation_fast_path/BlockLightEngineFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/lighting_propagation_fast_path/BlockLightEngineFastMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d10_world/lighting_propagation_fast_path/SkyLightEngineFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/lighting_propagation_fast_path/SkyLightEngineFastMixin.java)
- **Bridges:** [`src/main/java/com/ijwfps/bridge/server/IjwfpsLightEngineState.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/server/IjwfpsLightEngineState.java), [`src/main/java/com/ijwfps/bridge/server/IjwfpsLightStorageAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/server/IjwfpsLightStorageAccess.java).
- **Vanilla Parity & Safety Guards:**
  - **Strict COW safety:** First write runs `if (changedSections.add(sectionPos)) copyDataLayer(sectionPos)` so `visibleSectionData` is never mutated in place; writable cache invalidates on `swapSectionMap`, `markNewInconsistencies`, `initializeSection`, and stays synced on `getDataLayerToWrite`.
  - **Border & sky parity:** Any coordinate at `0` or `15` exits immediately to vanilla propagation; for `ly in 1..14`, `countEmptySectionsBelowIfAtBorder` is mathematically `0`.
  - **Stale chunk guard:** `LightEngineStateMixin` restricts sky chunk caching strictly to active `runLightUpdates()` calls; null `LightChunk`s return `Blocks.BEDROCK.defaultBlockState()` matching vanilla.
- **Covering Tests:** [`src/test/java/com/ijwfps/M4FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M4FeaturesParityTest.java) (`rfc028BorderAffectedSectionsMatchAroundAndAtBlockPos` — 1,000 `jqwik` tries), Layer 2 3-dimension light-array `SHA-256`.

</details>

### Measured Impact
- **M4 S1 `MethodTiming` / JFR:** `BlockLightEngine.propagateIncrease` **`-33.3%`** (`0.30 → 0.20 µs`), `SkyLightEngine.propagateIncrease` **`2.0×` faster** (`0.20 → 0.10 µs`), **`-57.5%`** `getStoredLevel` calls, **`-56%`** `DataLayerStorageMap.getLayer` CPU samples.
- **M4 Isolated LOO (`M4_GATE4_REPORT.md`, `W10_lighting`):** **`711.25 → 674.07 ms` (`+5.23%` light update speedup)**.
- **Final V4 Release (`W10_lighting`, `n = 5`, `STACK_NO_IJW → STACK_V4`):** **`705.4 → 672.0 ms` (`-4.7% [+2.8%, +6.7%]`, `WIN_99` vs. Stack; `-7.6%` vs. Vanilla `727.5 ms`)**.

---

## `light.incremental_paged_storage`

> **Quick Summary (Plain English):** Replaces full-map `Long2ObjectOpenHashMap.clone()` copies in `LayerLightSectionStorage.swapSectionMap()` with a persistent 2-level Copy-on-Write `4×4×4` paged map so light snapshots only copy the few modified regions instead of all ~13,000 loaded sections.

| Property | Value |
|---|---|
| **Feature ID** | `light.incremental_paged_storage` |
| **Domain / Risk Band** | `D10` (`d10`) · `R3` (**`V5-RFC-003`**, V5 Milestone M2) |
| **Environment** | Common (Client + Server) |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | [`lighting.propagation_fast_path`](#lightingpropagation_fast_path) |

### How Vanilla Behaves
Whenever any light section changes, `LayerLightSectionStorage.swapSectionMap()` calls `updatingSectionData.copy()`, cloning the entire `Long2ObjectOpenHashMap<DataLayer>` (`~512 KiB` at render distance 12) for both Block and Sky light engines.

### Why That Is Slow
In `W7_flight` and static worlds, only `0.06%–0.53%` of light sections change per swap, yet cloning the full hash table `63–108` times per second allocates `1.1–4.0 GiB` every 15 seconds.

### How IJWFPS Improves It
Stores light sections in `PagedCowLongMap<DataLayer>`, partitioning `SectionPos` keys bijectively into `4×4×4` (`64`-slot) leaf pages. `snapshot()` advances the writer epoch in `O(1)` (zero array copies), and subsequent mutations COW-clone only the small root table once per epoch and only the touched `512 B` leaf pages.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d10_world/incremental_paged_light/DataLayerStorageMapPagedMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/incremental_paged_light/DataLayerStorageMapPagedMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d10_world/incremental_paged_light/BlockLightMapCopyPagedMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/incremental_paged_light/BlockLightMapCopyPagedMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d10_world/incremental_paged_light/SkyLightMapCopyPagedMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d10_world/incremental_paged_light/SkyLightMapCopyPagedMixin.java)
- **Core Structure:** [`src/main/java/com/ijwfps/core/v5/PagedCowLongMap.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/v5/PagedCowLongMap.java).
- **Covering Tests:** [`src/test/java/com/ijwfps/v5/M2MemoryAndZgcTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/v5/M2MemoryAndZgcTest.java), [`src/jcstress/java/com/ijwfps/jcstress/PagedCowLongMapJcstressTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/jcstress/java/com/ijwfps/jcstress/PagedCowLongMapJcstressTest.java).

</details>
