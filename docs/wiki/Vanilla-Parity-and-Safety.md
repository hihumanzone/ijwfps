# Vanilla Parity & Safety

**1:1 vanilla parity is a hard requirement of IJWFPS.** No optimization ships if it alters gameplay mechanics, RNG outcomes, chunk terrain/lighting, audio playback, or rendered pixels—regardless of how much FPS it promises.

Every release of IJWFPS is verified through a **7-layer differential parity suite** and hardened with runtime safety invariants so that unexpected mod interactions, GPU driver limits, OpenGL fallback environments, or Minecraft updates fail safe back to vanilla instead of crashing or silently corrupting state.

---

## 1. The 7-Layer Differential Parity Suite (`5.0.1+mc26.4.1`)

All results below come from the final release verification of `5.0.1+mc26.4.1` (see [Benchmarks & Methodology](Benchmarks-and-Methodology) for hardware and test-environment details).

| Parity Layer | Scope & Tooling | Final `5.0.1+mc26.4.1` Result |
|---|---|---|
| **Layer 1: Offline Unit, Property, Layout, Bytecode & Wiki Suite** | JUnit 5 + `jqwik` property tests (`10,000` tries), OpenJDK **JOL** object layouts, HotSpot C2 `< 325 B` hot-method bytecode gate, finality audit, SpotBugs, Spotless, `:validateAccessWidener`, `WikiSyncHygieneTest`, and release JAR bytecode hygiene audit | **`106 / 106` tests PASSED** (both `G1` & official `ZGC`), `0` SpotBugs findings, `0` bench hooks or commands in release JAR, `0` mutable access wideners added in V5 |
| **Layer 2: Class-B Draw-Stream Differential Oracle & 3-Dim `SHA-256`** | Canonical ordered RenderPearl command stream comparison (`pipeline`, textures, uniforms, vertex counts) on both `ZGC_OFFICIAL` and `G1_LEGACY`, plus 3-dimension Overworld/Nether/End worldgen `SHA-256` | **PASS** — `56 / 56` draw-stream commands exact match (`firstDivergence = null`) on both `ZGC` and `G1`; exact 3-way bit-for-bit worldgen `SHA-256` |
| **Layer 3: Class-C Visual Parity, 4-Scene Fog & Layered-Entity Suite** | Deterministic fixed-camera pixel capture (`1280×720`) comparing both `Vanilla vs. Vanilla+IJWFPS` and `Stack vs. Stack+IJWFPS` across `W1_draw`, `W2_entities`, `W4_text`, `Water`/`Lava`/`Powder Snow`/`Blindness` fog modes, and the 10-shot close-up multi-angle layered-entity suite (`parity_layered_entities`: Savanna Fletcher, all 7×14 villagers, zombie villagers, wandering trader, armor trims, enchantment glint, sheep, horses, llamas, drowned, strays, player overlays) | **PASS** — **`0` diff pixels across all `16 / 16` Savanna Fletcher captures** (`ZGC` + `G1` × `Vanilla` + `Stack` × `4` views), `0` diff px on `golden_w4_text.png` (Vanilla) and `golden_fog_lava.png` (`ZGC`/`G1`), strict bit-exact CPU entity transforms (`V5-RFC-015` permanently retired) |
| **Layer 4: Class-A Audio Differential Oracle** | Captures every requested sound vs. every OpenAL `AL_PLAYING` source across combat, eating, block breaking, water entry/exit, and background music on both `ZGC_OFFICIAL` and `G1_LEGACY` | **PASS** — `722 / 722` `AL_PLAYING` (`ZGC`), `635 / 635` `AL_PLAYING` (`G1`), `0` drops, `0` `AL_ERROR`, `0` zero-buffer plays |
| **Layer 5: LunarG Vulkan SyncVal** | Full Vulkan Synchronization Validation (`validate_sync=true`, `syncval_full_validation=true`) across rendering, `RFC-040` direct staging, scoped barriers, surface blit, and live reloads | **PASS — `0` sync hazards** (`syncHazardCount = 0`) |
| **Layer 6: Dual-GC, Genuine OpenGL Fallback, Contracts & Torture** | `ZGC_OFFICIAL`, `G1_LEGACY`, genuine `GlBackend` OpenGL (`preferredGraphicsBackend:"opengl"`), `DXGI Present ON`, `OIT=ON`, standalone Vanilla-only, `10×` cold load/unload + `20×` live `F3+T` reloads, and `2`-hour `Tier-L ZGC` endurance soak | **PASS** — `GlBackendBooted=True`, `20 / 20` torture reloads passed, `0` leftover crash sentinels, flat 2-hour memory/handle/thread slope |
| **Layer 7: ARM64 Concurrency CI (`JCStress`)** | Automated GitHub Actions workflow (`.github/workflows/v5-ci.yml`) executing `src/jcstress/` weak-memory-model tests for Copy-on-Write paged light storage (`V5-RFC-003`) on ARM64 | **Configured & Verified** — prevents x86-TSO-masked visibility bugs on Apple Silicon & Snapdragon X |

---

## 2. Core Engineering Safety Guarantees

### 1. Deterministic Native & Vulkan Lifecycle Teardown
- All encoder-owned native allocations (`DescriptorScratch`, `SurfaceBlitScratch`) and cached Vulkan objects (`FramebufferCache`, `FrameDescriptorCache`) are destroyed **strictly after `VulkanQueue.waitIdle()`** inside `VulkanCommandEncoder.destroy()` or cleanly invalidated across `F3 + T` resource reloads.
- `FramebufferInvalidationBus` publishes every closed `VkImageView` from `VulkanGpuTextureView.close()` so window resizes and `F3 + T` reloads immediately evict stale `VkFramebuffer`s via `queueForDestroy` before reuse.

### 2. Runtime Circuit Breakers & Graceful Vanilla Fallbacks
- **`render.staged_direct_write` (`RFC-040`):** Probes VMA memory flags at runtime (`(flags & 14) == 14`, confirming `HOST_VISIBLE | HOST_COHERENT | HOST_CACHED`). On any GPU, driver, or OpenGL backend lacking coherent cached host memory, the circuit breaker permanently latches `directCircuitBroken = true`, logs once, and falls back seamlessly to [`render.staged_vertex_upload`](Opt-Core-Rendering-and-Staging#renderstaged_vertex_upload).
- **Direct Vertex Writers (`DirectVertexFormats`):** Validate native little-endian byte order, vertex strides, and every `VertexFormatElement` offset once at `<clinit>`. Any layout change or custom `VertexConsumer` subclass (`getClass() != BufferBuilder.class`) falls back verbatim to standard vanilla `VertexConsumer` methods.
- **Layer-2 ASM Hooks (`AsmPostApplyHooks`):** Only 3 ASM `postApply` hooks exist in the entire mod (`compat.lithium.compound_tag_small_map`, `compat.sodium.entity_batch`, `compat.sodium.block_renderer_lambdas`). Every hook validates exact descriptors and logs a `WARN` without modifying bytecode if a companion mod changes shape—plus all 3 are pre-gated by strict `supportedModRanges` SemVer bounds.

### 3. Reload-Safe & Datapack-Safe Epoch Invalidation
Caches that depend on world state, textures, fonts, or tags are tied to explicit monotonic invalidation hooks rather than fixed TTLs:
- **`ClientLevelLightEpoch`** bumps on every block change, light update, chunk load/replace/unload, and biome update (invalidating [`particle.light_cache`](Opt-Entities-and-Particles#particlelight_cache) and [`render.weather_column_cache`](Opt-Core-Rendering-and-Staging#renderweather_column_cache)).
- **`FontSet.resetTextures()` & level/resource reloads** clear [`ui.font_ascii_cache`](Opt-UI-HUD-Text-and-Fonts#uifont_ascii_cache), [`assets.font_reload_lazy_fix`](Opt-Boot-and-Asset-Reloads#assetsfont_reload_lazy_fix), and [`render.retained_sign_text_geometry`](Opt-UI-HUD-Text-and-Fonts#renderretained_sign_text_geometry).
- **`EntityRenderDispatcher.onResourceManagerReload()`** invalidates [`entity.renderer_lazy_cache`](Opt-Entities-and-Particles#entityrenderer_lazy_cache).
- **`Holder$Reference.bindTags()`** bumps `BlockDispatchCache.globalTagEpoch` across datapack reloads and server switches for [`meshing.blockstate_dispatch_cache`](Opt-Terrain-Meshing-and-Culling#meshingblockstate_dispatch_cache).
- **`ServerChunkCache.clearCache()`** clears the `8×8` spatial cache in [`server.chunk_cache_spatial`](Opt-Server-World-AI-and-Lighting#serverchunk_cache_spatial).

### 4. Post-Mixin Runtime Class Inspection (`ClassValue`) & Zero Object Bloat (JOL)
- Whenever IJWFPS fast-paths a method that subclasses or companion mixins might override, it inspects the final post-mixin runtime class hierarchy via `java.lang.ClassValue`.
- [`CoreObjectLayoutTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/CoreObjectLayoutTest.java) enforces zero object bloat on compacted types (`BlockState`, `Entity`, `IjwfpsSmallTagMap`) automatically in CI via OpenJDK **JOL**.

---

## 3. Why Domain D8 (Audio) Intentionally Has `0` Active Mixins

After the V3.0.1 OpenAL channel-pooling bug (documented in full on [Rejected & Retired Optimizations](Rejected-and-Retired-Optimizations)), all audio mixins were permanently removed in `3.5.0`. Profiling confirmed Minecraft's OpenAL engine consumes `< 0.3%` CPU during normal gameplay, so leaving the audio subsystem 100% vanilla guarantees zero dropped sounds, zero silent music, and zero race conditions (`722/722` `AL_PLAYING` on ZGC and `635/635` on G1 in Layer 4). *(Domain `D2` was opened in `5.0.0` solely for low-risk thread-priority and OS power-QoS arbitration that does not alter tick cadence or input handling.)*

---

## Related Pages
- [Rejected & Retired Optimizations](Rejected-and-Retired-Optimizations) — Every optimization cut in V3.0.1, V3.5.0, V4, and V5 (with measured evidence)
- [Architecture Overview](Architecture-Overview) — Resolver DAG, risk bands, and package layout
- [Benchmarks & Methodology](Benchmarks-and-Methodology) — Full multi-tier release measurements and endurance soak
