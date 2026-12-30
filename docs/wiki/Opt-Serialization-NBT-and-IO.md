# Serialization, NBT & Disk I/O (Domain D12)

Domain **D12** cuts memory footprint and GC pressure during NBT manipulation and chunk saving on both singleplayer integrated servers and dedicated servers.

## Features on This Page (`2` Features · `3` Common Mixins)

| Feature ID | Risk | RFC | Active on 17-Mod Stack | Summary |
|---|---|---|---|---|
| [`compat.lithium.compound_tag_small_map`](#compatlithiumcompound_tag_small_map) | `R2` | — | Active *(requires `lithium`)* | Replaces Lithium's eager 32-slot `CompoundTag` map with lazy `32 B` `IjwfpsSmallTagMap` |
| [`io.chunk_serialize_direct_nbt`](#iochunk_serialize_direct_nbt) | `R2` | `RFC-031` | Active | Direct chunk section NBT serializer with immutable `BlockState`/`Biome` tag caches bypassing DFU |

---

## `compat.lithium.compound_tag_small_map`

> **Quick Summary (Plain English):** Shrinks the memory wasted by tiny and empty NBT `CompoundTag` objects when `Lithium` is installed—allocating zero backing arrays for empty tags and compact 4-slot inline arrays for small tags before promoting to a full hash map only when needed.

| Property | Value |
|---|---|
| **Feature ID** | `compat.lithium.compound_tag_small_map` |
| **Domain / Risk Band** | `D12` (`d12`) · `R2` |
| **Environment** | Common (Client + Dedicated Server) |
| **Companion Conditions** | Requires `lithium` (`>=0.27.0 <0.28.0`) |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla (& Lithium) Behaves
Vanilla `CompoundTag` wraps a lazy `HashMap`, whereas `Lithium 0.27.x` replaces it with FastUtil's `Object2ObjectOpenHashMap` for faster lookups. However, `Object2ObjectOpenHashMap` eagerly allocates two 17-slot (`Object[]` keys + `Object[]` values) backing tables on construction—even for empty compounds or 1–4 key NBT tags (which make up the vast majority of item, entity, and block-entity tags).

### Why That Is Slow
V3 JFR profiling (`V3_PERFORMANCE_REPORT.md`) measured Lithium's `createEmptyObject2ObjectOpenHashMap` allocating **`3,110.6 MB` (`3.04 GiB`)** during a single play-session tour and **`2,640.9 MB`** on a multiplayer test server, driving Young GC churn and higher server heap footprint.

### How IJWFPS Improves It
- Isolated ASM `postApply` hooks (`AsmPostApplyHooks.rewriteLithiumCompoundTagAllocators`) redirect Lithium's injected `$createEmptyObject2ObjectOpenHashMap` and `$shallowCopyToObject2ObjectOpenHashMap` methods on `CompoundTag` and `CompoundTag$1` to return `IjwfpsSmallTagMap` / `IjwfpsSmallTagMap.shallowCopy(...)`.
- `LithiumCompoundTagSmallMapMixin` overrides `CompoundTag.copy()` to call `IjwfpsSmallTagMap.deepCopyTags(this.tags)`.
- `IjwfpsSmallTagMap` fits in **`<= 32 bytes`** (verified with OpenJDK JOL), allocates **0 bytes of arrays when empty**, uses lazy 4-entry parallel arrays (`String[4]` + `Tag[4]`) with fast `k == key || k.equals(key)` scanning for `1..4` entries, and promotes seamlessly to `Object2ObjectOpenHashMap(8, 0.75F)` on the 5th distinct key. `shallowCopy` and `deepCopyTags` re-compact shrunk maps (`<= 4` entries) automatically.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d12_io/lithium_compound_tag_small_map/LithiumCompoundTagSmallMapMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d12_io/lithium_compound_tag_small_map/LithiumCompoundTagSmallMapMixin.java) (`priority = 1100`, `@Overwrite CompoundTag#copy()`)
  - [`src/main/java/com/ijwfps/mixin/d12_io/lithium_compound_tag_small_map/LithiumCompoundTagTypeSmallMapMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d12_io/lithium_compound_tag_small_map/LithiumCompoundTagTypeSmallMapMixin.java) (`priority = 1100`, `CompoundTag$1` ASM anchor)
- **Core Helpers & ASM Bridge:**
  - [`src/main/java/com/ijwfps/core/collections/IjwfpsSmallTagMap.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/collections/IjwfpsSmallTagMap.java)
  - [`src/main/java/com/ijwfps/bridge/asm/AsmPostApplyHooks.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/asm/AsmPostApplyHooks.java) (`rewriteLithiumCompoundTagAllocators`)
- **Vanilla Parity & Safety Guards:**
  - Implements the full `Map<String, Tag>` contract: pre-promotion `keySet`/`values`/`entrySet` views remain live and coherent even after promotion; enforces `Objects.requireNonNull` on keys/values; handles swap-with-last removal iterator cursor fixups and nested `deepCopy` isolation.
  - `AsmPostApplyHooks` validates exact `(Ljava/util/Map;)Ljava/util/Map;` method descriptors and `GETFIELD Ljava/util/Map;`, logging `WARN` and falling back cleanly if Lithium changes internal signatures; additionally gated by `supportedModRange("lithium", ">=0.27.0 <0.28.0")`.
- **Covering Tests:**
  - [`src/test/java/com/ijwfps/CompoundTagSmallMapParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/CompoundTagSmallMapParityTest.java)
  - [`src/test/java/com/ijwfps/DifferentialPropertiesTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/DifferentialPropertiesTest.java) (`smallTagMapMatchesHashMapAcrossArbitraryMutationTraces` — 250 `jqwik` tries)
  - [`src/test/java/com/ijwfps/CoreObjectLayoutTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/CoreObjectLayoutTest.java) (OpenJDK JOL `<= 32 B` assertion)

</details>

### Measured Impact
- Eliminates the **`3,110.6 MB`** (Tour) / **`2,640.9 MB`** (multiplayer server) eager `Object2ObjectOpenHashMap` allocation hotspot measured in V3 profiling.
- In V3 Release `mp_server` (`3`-trial mean), contributed to cutting dedicated server peak heap by **`-25.3%`** (`1,297 → 969 MB`), server GC count **`-15.5%`** (`92.3 → 78.0`), and GC pause **`-9.4%`** (`806 → 730 ms`).

---

## `io.chunk_serialize_direct_nbt`

> **Quick Summary (Plain English):** Accelerates saving chunks to disk by writing block-state and biome section palettes directly into NBT using cached immutable tags—skipping Minecraft's heavy DataFixerUpper (`DFU`) codec allocations on every chunk save.

| Property | Value |
|---|---|
| **Feature ID** | `io.chunk_serialize_direct_nbt` |
| **Domain / Risk Band** | `D12` (`d12`) · `R2` (`RFC-031`) |
| **Environment** | Common (Client + Dedicated Server) |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None *(optionally uses `IjwfpsPalettedContainerAccess` for uniform-section short-circuit)* |

### How Vanilla Behaves
When `SerializableChunkData.write()` converts a chunk snapshot into NBT for disk I/O, it serializes every section's `block_states`, `biomes`, and `noise_biomes` through DataFixerUpper's `RecordCodecBuilder`, `NbtOps`, `DataResult.Success`, and `Stream`/`ReferencePipeline` machinery—re-encoding the exact same immutable `BlockState`s (like `minecraft:stone` or `minecraft:air`) and `Holder<Biome>` identifiers over and over on every save.

### Why That Is Slow
Phase 1 JFR profiling measured `SerializableChunkData.write()` allocating **`401.7 MiB`** during `W8_entities_srv`, **`~360 MiB`** during `W10_lighting`, and **`~700 MiB`** during `W6_mesh_r5`, triggering background-save GC pauses during normal gameplay and exploration.

### How IJWFPS Improves It
- Redirects `sectionTag.store(key, codec, value)` inside `SerializableChunkData.write()` for `"block_states"`, `"biomes"`, and `"noise_biomes"` into `DirectChunkSectionNbt`.
- Maintains an external `Block.BLOCK_STATE_REGISTRY` ID-indexed `volatile Tag[]` cache (**0 bytes added to `BlockState`**, preserving FerriteCore compaction) populated lazily using vanilla `BlockState.CODEC.encodeStart(NbtOps.INSTANCE, state)`, plus a `ConcurrentHashMap<ResourceKey<Biome>, StringTag>` cache for biome tags.
- On uniform sections (`IjwfpsPalettedContainerAccess.ijwfps$tryGetSingleValue()`), skips `container.pack(strategy)` completely and emits `{"palette": [cachedTag]}` directly. On mixed sections, packs once and fills `ListTag` directly from cached tags, writing the `data` `LongArrayTag` only when `packed.storage().isPresent()`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d12_io/chunk_serialize_direct_nbt/SerializableChunkDataDirectNbtMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d12_io/chunk_serialize_direct_nbt/SerializableChunkDataDirectNbtMixin.java) (`@Redirect` on `CompoundTag#store(String, Codec, Object)` inside `SerializableChunkData#write`)
- **Core Helpers & Bridges:**
  - [`src/main/java/com/ijwfps/core/io/DirectChunkSectionNbt.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/io/DirectChunkSectionNbt.java)
  - [`src/main/java/com/ijwfps/bridge/chunk/IjwfpsPalettedContainerAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/chunk/IjwfpsPalettedContainerAccess.java)
- **Vanilla Parity & Safety Guards:**
  - Derives cached tags lazily from vanilla `BlockState.CODEC` itself—preserving exact Minecraft default-state `StringTag` vs. non-default `CompoundTag` and heterogeneous `ListTag` wrapping byte-for-byte.
  - Falls back cleanly to `sectionTag.store(key, codec, value)` for unregistered `BlockState`s (`id < 0`), encode errors, or direct/unregistered `Holder<Biome>`s (`unwrapKey().isEmpty()`).
  - Leaves all other chunk tags and Fabric Data Attachments completely untouched. Cached tags are strictly read-only (`NbtIo.write` never mutates them).
- **Covering Tests:** [`src/test/java/com/ijwfps/M4FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M4FeaturesParityTest.java) (`rfc031DirectBlockStateNbtMatchesVanillaCodecByteForByte` — exhaustively checks all `27,000+` vanilla `BlockState`s plus uniform, 4-bit linear, and 5-bit HashMap sections via exact `NbtIo.write` byte arrays; `rfc031DirectBiomeTagCachingMatchesResourceKeyIdentifier`).

</details>

### Measured Impact
- **JMH Microbenchmark (`M4MicroBenchmarks`, 20-state mixed section incl. `pack()`):** `35,016 → 23,472 B/op` (**`-33.0%`**, `-11,544 B/op` codec allocations eliminated; **`-100%`** `pack()` bypassed on uniform sections).
- **S1 `MethodTiming` (`ChunkMap.save`):** **`-16.5%`** on `W8_entities_srv` (`40.80 → 34.05 µs`) and **`-11.9%`** on `W9_redstone` (`39.40 → 34.70 µs`).
- **M4 Isolated LOO (`W10_lighting`):** Eliminated **`8.88%`** DFU `DataResult`/`ReferencePipeline` allocations (`8.88% → 0%`) and background-save GC pauses (`1 GC / 4 ms → 0 GC / 0 ms` in `2/2` trials). Verified 100% 3-way save/reload `SHA-256` parity.


---

## `net.singleplayer_chunk_loopback`

> **Quick Summary (Plain English):** Skips redundant wire serialization and deserialization when streaming chunks and light between the integrated server and client in singleplayer, passing immutable section and light snapshots straight through Netty's in-memory `LocalChannel` in strict FIFO order.

| Property | Value |
|---|---|
| **Feature ID** | `net.singleplayer_chunk_loopback` |
| **Domain / Risk Band** | `D12` (`d12`) · `R3` (**`V5-RFC-012`**, V5 Milestone M4) |
| **Environment** | Common + Client (strictly gated on singleplayer `Connection.isMemoryConnection()`) |
| **Companion Conditions** | Never affects remote LAN/multiplayer TCP sockets; preserves Lithium `SectionData`, Sodium `ChunkTracker`, and Fabric chunk events |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
Even in singleplayer, `PlayerChunkSender.sendChunk` serializes every `LevelChunkSection` into a `byte[]` buffer, expands uniform sky=15 light layers into 2,048-byte arrays, encodes the packet via Netty `PacketEncoder`, decodes it via `PacketDecoder` on the client side of `LocalChannel`, deserializes every block palette and biome section back into `LevelChunkSection`, and clones every light `byte[2048]` array again in `ClientPacketListener.readSectionList`.

### Why That Is Slow
Fast flight streams ~900+ chunks every 15 seconds, burning `164+ ms` CPU and `58+ MiB` of transient byte buffers, VarInt registry lookups, and ZGC barrier storms purely copying data inside the same JVM.

### How IJWFPS Improves It
When `connection.isMemoryConnection()` holds on a clean `LocalChannel` (no compression/encryption, `LocalFrameEncoder` present), `SingleplayerChunkLoopback` snapshots immutable `PalettedContainer.Data` + biomes + cloned heightmaps + server-thread `BlockEntity` update tags + COW-copied `DataLayer`s (preserving homogeneous sky=15 without 2,048-byte expansion), bypasses `PacketEncoder`/`PacketDecoder` while traversing `LocalChannel` FIFO intact, mutates existing client `LevelChunkSection`s in-place (resetting Lithium `SectionData` and EntityCulling dirty flags cleanly), and lazily materializes exact vanilla wire bytes if any mod calls `getReadBuffer()` or `STREAM_CODEC`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d8_network/chunk_loopback/PlayerChunkSenderLoopbackMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d8_network/chunk_loopback/PlayerChunkSenderLoopbackMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d8_network/chunk_loopback/ClientboundChunkDataLoopbackMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d8_network/chunk_loopback/ClientboundChunkDataLoopbackMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d8_network/chunk_loopback/PacketEncoderLoopbackMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d8_network/chunk_loopback/PacketEncoderLoopbackMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d8_network/chunk_loopback/LevelChunkSectionLoopbackMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d8_network/chunk_loopback/LevelChunkSectionLoopbackMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d8_network/chunk_loopback/LevelChunkLoopbackMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d8_network/chunk_loopback/LevelChunkLoopbackMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d8_network/chunk_loopback/ClientPacketListenerLoopbackMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d8_network/chunk_loopback/ClientPacketListenerLoopbackMixin.java)
- **Engine & Bridges:** [`SingleplayerChunkLoopback.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/engine/net/SingleplayerChunkLoopback.java), [`IjwfpsLoopbackChunkPacketAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/v5/IjwfpsLoopbackChunkPacketAccess.java), [`IjwfpsSectionLoopbackAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/v5/IjwfpsSectionLoopbackAccess.java).

</details>
