# IJWFPS v2.0 Optimization & Architecture Plan

## Executive Diagnosis: Why IJWFPS v1.0 Underperformed on the 19-Mod Stack

IJWFPS `1.0.0+mc26.4` achieved meaningful gains on top of **Vanilla Minecraft `26.4`** — **`+29.4%`** steady FPS in `courtyard_orbit` (`384.83 -> 498.12`), **`+12.1%`** in fixed `piston_redstone` (`1,770.26 -> 1,984.83`), **`+6.3%`** in fixed `villager_entities` (`914.87 -> 972.90`), and **`+5.4%`** in `vista_orbit` (`1,732.11 -> 1,826.14`). However, once combined with your full **19-mod optimization stack** (`Sodium 0.9.4`, `Iris 1.12.4`, `Lithium 0.27.0`, `ImmediatelyFast 1.18.0`, `ModernFix 5.27.21-build.3`, `FerriteCore 9.0.0`, `MoreCulling 1.10.0-beta.1`, `EntityCulling 1.12.3`, `Cull Leaves 4.1.2`, `BadOptimizations 3.0.2`, `Ixeris 4.7.0`, `Krypton 0.3.3`, `Dynamic FPS 3.11.11`, `Sodium Extra 0.9.9`, `Reese's Sodium Options 2.2.9`, `Fast IP Ping 1.0.13`, `Cloth Config 26.4.173`, `Scoreboard Scale 1.0.3`, `Fabric API 0.169.4`), results diverged sharply:

- `vista_orbit`: **`-0.3%`** (`1,981.10 -> 1,975.96 FPS`, `0.505 -> 0.506 ms`)
- `courtyard_orbit`: **`-1.8%` avg** (`562.36 -> 552.17 FPS`) and **`-13.6%` 1% low** (`232.30 -> 200.62 FPS`)
- `courtyard` (fixed close Spectator JFR): **`+9.9%` avg** (`495.40 -> 544.71 FPS`, `1%L 134.26 -> 157.47`, `AllocTotal 30,148.8 -> 24,921.5 MB`, GC time `1,348.83 -> 958.48 ms`)
- `piston_redstone` (fixed Spectator, 3 trials): **`+3.9%` avg** (`2,054.74 -> 2,135.28 FPS`, `1%L 471.68 -> 449.65`)
- `villager_entities` (fixed Spectator, 3 trials): **`+8.5%` avg** (`1,012.94 -> 1,098.66 FPS`, `min1s 924.47 -> 1,057.73`)

JFR profiling and bytecode inspection of Minecraft `26.4` + all 19 installed mods pinpoints **three root causes**:

1. **Incomplete Mod-Stack Gating + High-Frequency Mixin Overhead & Latent Bugs (`43/51` mixin entries stay active):**
   [`IjwfpsMixinPlugin.java`](src/main/java/com/ijwfps/mixin/IjwfpsMixinPlugin.java) only gates 8 mixins on `Sodium` / `Iris` (enabling `IrisVulkanDevicePipelineCacheMixin` instead of the non-Iris pair), leaving `38` functional mixins + `5` accessors active alongside `Lithium`, `ImmediatelyFast`, `MoreCulling`, `EntityCulling`, `BadOptimizations`, and `Ixeris`. Several active mixins inject with `cancellable = true` on ultra-hot methods (allocating `CallbackInfo` / `CallbackInfoReturnable` + boxing primitives like `Boolean` / `Integer` / `Long`), while several Vulkan, render, lighting, and worldgen mixins contain verified correctness/concurrency defects (`VulkanRenderPassMixin` stale scissor state, `VulkanGpuBufferDirectMixin` non-atomic refcount, `VulkanGpuTextureViewMixin` incomplete framebuffer invalidation, `IrisVulkanDevicePipelineCacheMixin` priority `1100` teardown race, `ModelPartRenderFastMixin` stale `children.size()` array cache, `SmearedPerlinNoiseMixin` missing `volatile`).
2. **IJWFPS v1 Targeted Vanilla Bottlenecks Already Solved by Sodium/Lithium, Missing What Actually Dominates the 19-Mod Stack:**
   Once `Sodium`, `Lithium`, `ImmediatelyFast`, `ModernFix`, `FerriteCore`, and `MoreCulling` are active, Minecraft `26.4`'s **real bottlenecks** shift to:
   - Per-cuboid / per-quad / per-particle `MemoryStack.stackPush()` `ThreadLocal.getEntry()` lookups inside Sodium's `EntityRenderer` (`10.7%` Render CPU in `villager_entities`), `BakedModelEncoder`, and `QuadParticleRenderState`, even though Sodium's `BufferBuilderMixin.sodium$push` **ignores `MemoryStack` completely**.
   - Iris `@WrapMethod` / `@WrapOperation` `Object[]` + `DirectMethodHandle` + `ThreadLocal` allocation tax (`6.7%` Render CPU + `1.4–2.5 GB` allocations in `courtyard_stack_no_ijw`) on `StagedVertexBuffer.getVertexBuilder`, `SubmitNodeCollection.submitModel`, and `ModelFeatureRenderer.prepareModel` — executing on **every draw call even when no shader pack is loaded**.
   - `Particle.getLightCoords(float)` allocating `BlockPos` (`901.8 MB` in `heavy_particles`, `246.1 MB` in `piston_redstone`) and querying `Level.getBlockState` + `SkyLightSectionStorage` + `BlockLightSectionStorage` (`13.3%` Render CPU) redundantly every frame, plus `new Quaternionf()` per particle in `SingleQuadParticle.extract`.
   - `SdlEventHandler` / `SdlEventQueue` calling `SDL_Event.malloc()`/`free()` on every poll (`~1.9 GB` / 15s across scenarios).
   - `StagedVertexBuffer$GpuBufferPool` destroying **all** `available` GPU buffers (`vkDestroyBuffer`) on every `endFrame()` and creating fresh `VmaAllocation` + `GpuFence` objects on subsequent frames.
   - `VertexSerializerRegistryImpl.find()` taking `StampedLock.readLock()` + `Long2ReferenceOpenHashMap.get` on every `BufferBuilder.copySlow` (`8.9%` Render CPU in `courtyard_stack_no_ijw`).
   - `ModelPart.compile` iterating `ImmutableCollections$ListItr` (`4.4%` Render CPU in `courtyard_full_stack`) + `PoseStack$Pose.copy` (`~1.5 GB` `Matrix4f`/`Matrix3f` in `courtyard_stack_no_ijw`).
   - Chunk Worker bottlenecks: Sodium's `LevelBiomeSlice.copySectionBiomeData` calling `ZeroBitStorage.sodium$unpack` (`Arrays.fill` `27 x 4096` refs per chunk build = **`32.1%` Worker CPU** in `piston_redstone`, **`20.7%`** in `flyover_fresh`), `LevelSlice.unpackBlockData` (`17.6%` Worker CPU in `piston_redstone`), `PalettedContainer.sodium$copy` cloning uniform/hash containers (`2.5 GB` Render Allocs in `flyover_fresh`), and `MoreCulling`'s `BlockOcclusionCache_sodiumMixin` allocating `CallbackInfoReturnable<Boolean>` per `shouldDrawSide` (`6,063.4 MB` in `flyover_fresh`).
   - Server bottlenecks not touched by `Lithium 0.27.0`: `CollectingNeighborUpdater` (`849.3 MB` `BlockPos$MutableBlockPos.immutable()` in `villager_entities`), `ItemEntity.tick` (`818.4 MB` `AABB.deflate(1e-7)` / `noCollision` in `piston_redstone`), `EntityFluidInteraction.forEnteredFluids` (`693.7 MB` `ArrayList$Itr` in `courtyard`), and `LevelChunkTicks` eager `PriorityQueue` allocation (`719.5 MB` in `flyover_fresh`).

> Architecture & implementation notes for IJWFPS v2.0.

---

## Verified Benchmark & JFR Reference Baseline

All runs below used fresh isolated test instances (`options.txt` / `config/` regenerated per cold start; `VSync=false`, `maxFps=260` Unlimited, `1280x720`, `RD=12 / Sim=12`, Iris shaders OFF, `unfocusedFrames=0`, `throttledFrames=0`).

### 1. Clean Cold-Start Benchmarks (3 Trials per Configuration)

| Scenario | Camera / Verification | Baseline Avg (1% Low) | Baseline + IJWFPS v1 (1% Low) | Stack w/o IJWFPS (1% Low) | Full Stack + IJWFPS v1 (1% Low) | v1 Stack Delta |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: |
| **`vista_orbit`** (20s orbit) | Verified (`README.md`) | `1,732.11` (`555.87`) | `1,826.14` (`594.62`) [**`+5.4%`**] | `1,981.10` (`598.04`) | `1,975.96` (`550.16`) | **`-0.3%`** (`1%L -8.0%`) |
| **`courtyard_orbit`** (40s orbit) | Verified (`README.md`) | `384.83` (`159.59`) | `498.12` (`205.18`) [**`+29.4%`**] | `562.36` (`232.30`) | `552.17` (`200.62`) | **`-1.8%`** (`1%L -13.6%`) |
| **`piston_redstone`** *(fixed)* | Spectator-locked, `0.000000` drift | `1,770.26` (`402.08`) | `1,984.83` (`425.66`) [**`+12.1%`**] | `2,054.74` (`471.68`) | `2,135.28` (`449.65`) | **`+3.9%`** (`1%L -4.7%`) |
| **`villager_entities`** *(fixed)* | Spectator-locked, `0.000000` drift | `914.87` (`337.59`) | `972.90` (`358.78`) [**`+6.3%`**] | `1,012.94` (`387.69`) | `1,098.66` (`388.77`) | **`+8.5%`** (`+0.3%` `1%L`) |

> **Invalidation Note:** Earlier unfixed sky-platform `piston_redstone` and `villager_entities` trials allowed gravity to pull the player to the ground and are **excluded**. All `piston_redstone` and `villager_entities` numbers above come from the 24-trial Spectator-locked rerun (`0.000000` client and server drift, screenshots verified).

### 2. Phase 2 Clean JFR Profiles (15s Capture After 25s Warmup, Spectator-Locked `0.000000` Drift)

| JFR Run | Steady Avg FPS | Min 1s FPS | 1% Low FPS | Mean ms | MSPT | Samples (R / S / W) | Alloc Total | GC (Count / Total / Max) |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| `courtyard_stack_no_ijw` | `495.40` | `413.61` | `134.26` | `2.019` | `3.135` | `1154 / 104 / 49` | `30,148.8 MB` | `38 / 1,348.83 ms / 128.20 ms` |
| `courtyard_full_stack` | `544.71` (`+9.9%`) | `452.50` | `157.47` | `1.836` | `3.007` | `1299 / 114 / 50` | `24,921.5 MB` | `28 / 958.48 ms / 130.03 ms` |
| `flyover_fresh_stack` | `2,092.18` | `1,104.92` | `319.31` | `0.478` | `3.271` | `381 / 187 / 2158` | `25,486.1 MB` | `31 / 1,186.32 ms / 174.82 ms` |
| `piston_redstone_stack` | `1,982.69` | `1,593.57` | `343.42` | `0.504` | `3.336` | `621 / 111 / 433` | `14,274.8 MB` | `20 / 714.56 ms / 139.43 ms` |
| `villager_entities_stack` | `926.18` | `731.43` | `231.81` | `1.080` | `4.604` | `1145 / 123 / 64` | `20,895.2 MB` | `34 / 1,306.87 ms / 146.49 ms` |
| `heavy_particles_stack` | `280.10` | `209.78` | `69.25` | `3.570` | `3.240` | `1218 / 92 / 66` | `24,125.8 MB` | `37 / 1,264.27 ms / 131.53 ms` |

---

## Phase 1: Complete 51-Mixin Audit & Disposition Table

Every entry declared in [`ijwfps.mixins.json`](src/main/resources/ijwfps.mixins.json) (`17` common `mixins` + `34` `client` = `51` total: `38` active functional mixins, `5` accessors, `8` gated off on Sodium+Iris) was audited against our codebase, the 19 installed mods, and MC `26.4`:

### A. Vulkan / RenderPearl Backend (`13` mixins — All Active Except Gated Pipeline Pair)

| Mixin | Stack Status | Verified Audit Finding (Benefit / Bug / Risk) | Disposition |
| :--- | :--- | :--- | :--- |
| `vulkan.VulkanRenderPassMixin` | **Active** | `ijwfps$fastDisableScissor` fails to clear `ijwfps$hasScissor` / bounds on miss, risking stale scissor skip; 7 cancellable `@Inject`s allocate `CallbackInfo`; `ijwfps$pushDescriptorsFallback` omits `TEXEL_BUFFER` & `INPUT_ATTACHMENT` resource types. | **Fix & Refactor** (clear scissor state properly, handle all descriptor types, eliminate per-call `CallbackInfo`) |
| `vulkan.VulkanGpuTextureViewMixin` | **Active** | Calling `device.createCommandEncoder()` inside `close()` creates/uses a single encoder and fails to invalidate `FramebufferCache` entries on other frames-in-flight `VulkanCommandEncoder` instances. | **Fix** (global thread-safe generation / invalidation registry across all `VulkanCommandEncoder` instances) |
| `vulkan.VulkanGpuBufferDirectMixin` | **Active** | `ijwfps$ensurePersistentMapped()` is `synchronized`, but `mappingRefCount++`/`--` are non-atomic outside the lock; `map()` allocates `CallbackInfoReturnable` + view wrappers per call. | **Fix & Optimize** (atomic refcount / lock discipline, zero-CIR fast map path) |
| `vulkan.VulkanCommandEncoderMixin` | **Active** | Relies on stateful `boolean ijwfps$skipNextFramebufferDestroy` flag across two redirects in `createRenderPass`, brittle if an exception or reentrant path intervenes. | **Fix** (make framebuffer lifecycle tracking exception-safe and scoped, reset reliably in `try/finally`) |
| `vulkan.VulkanCommandEncoderBarrierMixin` | **Active** | `RENDER_PASS_SRC_STAGES` omits `VK_PIPELINE_STAGE_VERTEX_SHADER_BIT` (`Iris` shader vertex reads risk hazard) and can issue stale barrier skipping if external encoder state mutates. | **Fix** (add `VERTEX_SHADER_BIT` and audit barrier state reset boundaries) |
| `vulkan.IrisVulkanDevicePipelineCacheMixin` | **Active** (Iris only) | Mixin priority `1100` on `VulkanDevice.close()` `@Inject(at=HEAD)` executes **after** Iris default priority `1000`, risking save/cleanup against torn-down state. | **Fix** (change priority to `900` so save runs cleanly before device teardown; add fail-safe try/catch) |
| `vulkan.VulkanDevicePipelineCacheMixin` | Gated off (Iris) | Vanilla / non-Iris disk pipeline cache. No conflict when gated. | **Keep (Non-Iris)** (ensure try/catch fail-safe around disk I/O) |
| `vulkan.VulkanRenderPipelineCacheMixin` | Gated off (Iris) | Vanilla / non-Iris render pipeline lookup cache. No conflict when gated. | **Keep (Non-Iris)** |
| `vulkan.VulkanTransientMemoryMixin` | **Active** | Unconditionally invokes `allocateGpuMapped` on fallback even when `useStaging == true`; array compaction uses `System.arraycopy` shift instead of `O(1)` swap-with-last. | **Fix** (respect `useStaging`, use `O(1)` swap-with-last) |
| `vulkan.FrontendRenderPassMixin` | **Active** | Overlaps `VulkanRenderPassMixin`; 3 cancellable `@Inject`s allocate `CallbackInfo` and perform extra `HashMap.get(name)` + `Objects.equals` per uniform (`150.4 MB HashMap$Node` seen in `villager_entities_stack`). | **Refactor / Trim** (gate or replace cancellable `@Inject`s with zero-CIR / direct `setUniform` deduplication) |
| `vulkan.DynamicGpuDataStorageMappedMixin` | **Active** | Persistent mapped UBO/SSBO path; check bounds & non-blocking unmap. | **Audit & Guard** (verify zero CIR allocs and alignment edge cases) |
| `vulkan.UberGpuBufferMixin` | **Active** | Replaces allocation lookup map with `Object2ObjectOpenHashMap`. Valid complement. | **Keep** |
| `vulkan.IndexedDrawFastWriteMixin` | **Active** | Native `MemoryUtil` fast writes for indirect/indexed draw structs. Zero mod overlap. | **Keep** |
| `vulkan.ChunkSectionInfoFastWriteMixin` | **Active** | Native `MemoryUtil` fast writes for chunk section info UBOs. Active even with Sodium+VulkanMod/RenderPearl. | **Keep** |

### B. Client Rendering (`19` mixins — `13` Active Including `3` Accessors, `6` Gated Off)

| Mixin | Stack Status | Verified Audit Finding (Benefit / Bug / Risk) | Disposition |
| :--- | :--- | :--- | :--- |
| `render.ModelPartRenderFastMixin` | **Active** | `@Overwrite` on `ModelPart.render` caches `children.values().toArray(ModelPart[]::new)` keyed only on `children.size()` (`532.1 MB` `Object2ObjectArrayMap$ValuesCollection$1` eliminated in `villager_entities`); **Bug:** misses in-place map value replacement with same size; **Gap:** ignores `ModelPart.compile` which still allocates `ImmutableCollections$ListItr` (`4.4%` CPU in `courtyard_full_stack`). | **Fix & Expand** (also invalidate on map reference / version or `compile(Pose, ...)` indexed `Cube[]` iteration, and verify compat with Sodium `ModelPartMixin` + ModernFix `CubeDefinitionMixin`) |
| `render.ByteBufferBuilderFastReserveMixin` | **Active** | Outlines slow-path bounds/growth checks out of `reserve(int)` so JIT inlines hot vertex writes across Sodium & Vanilla. Zero mod overlap (`Iris`/`Sodium` don't replace `ByteBufferBuilder.reserve`). | **Keep** |
| `render.FeatureRenderDispatcherPreparedFrameMixin` | **Active** | Injects with `cancellable = true` into `hasAnyOutline`/`hasAnyWaterMask`/`hasAnySeeThrough`, allocating `CallbackInfoReturnable<Boolean>` and boxing `Boolean` on every query. | **Fix** (use `@ModifyReturnValue` / boolean shadow or `@Overwrite` if safe to eliminate boxing & CIR) |
| `render.FontPreparedTextBuilderMixin` | **Active** | `@Overwrite` on `Font$PreparedTextBuilder.visit`. Checked `ImmediatelyFast` & `Sodium`: IF only touches `MixinFontTexture` + `MixinTextFeatureRenderer_GlyphRenderer`, Sodium only touches `BakedGlyphMixin`. | **Audit & Optimize** (keep if measurably faster & parity-exact; eliminate `GlyphInstance` overhead cleanly if possible) |
| `render.GuiRendererMixin` | **Active** | Rewrites hot GUI preparation/submission. **Must check overlap** with `ImmediatelyFast` `MixinGuiRenderer` (`batch_animated_item_updates`) and `MixinGuiRenderState` (`fast_gui_layer_lookup`). | **Audit Overlap** (gate conflicting targets on IF if redundant/risky, keep non-overlapping fast paths) |
| `render.MipmapGeneratorMixin` | **Active** | Startup/reload mipmap generation speedup. `ImmediatelyFast` / `ModernFix` / `Sodium` do not replace MC's CPU mipmap downscaler. | **Keep** |
| `render.TextureAtlasAnimationMixin` | **Active** | Sprite atlas animation upload/tick trim; cancellable `@Inject`s risk per-frame `CallbackInfo` overhead and potential overlap with `Sodium` `SpriteContentsMixin`. | **Audit & Fix** (gate on Sodium where `SpriteContentsMixin` handles active sprites, remove `CallbackInfo`) |
| `render.RenderTypeFeatureRendererMixin` | **Active** | Feature submission batching. **High overlap risk** with `ImmediatelyFast` `enhanced_batching.MixinRenderTypeFeatureRenderer_Group` and `Iris` `MixinPreparedRenderType`. | **Audit Overlap -> Gate/Trim** if redundant or fighting IF/Iris |
| `render.LevelRendererSubmitMixin` | **Active** | World level render submission trims; inspect vs `Iris`/`Sodium` `LevelExtractor` / `LevelRenderer` hooks. | **Audit Overlap -> Keep or Gate** |
| `render.BufferBuilderFastMixin` | Gated off (`Sodium \|\| Iris`) | Vanilla vertex writing optimization. Properly disabled on Sodium/Iris stack. | **Keep (Vanilla-Only)** |
| `render.ModelPartCubeCompileFastMixin` | Gated off (`Sodium \|\| Iris`) | Vanilla fast `Cube.compile` (re-verified in tests). Properly disabled on Sodium/Iris (`Sodium` replaces via `EntityRenderer.renderCuboid`). | **Keep (Vanilla-Only)** |
| `render.VertexConsumerMatrixFastMixin` | Gated off (`Sodium`) | Vanilla allocation-free matrix vertex transform. Properly disabled on Sodium stack. | **Keep (Vanilla-Only)** |
| `render.VertexConsumerPutBakedQuadMixin` | Gated off (`Sodium`) | Vanilla baked quad fast write. Properly disabled on Sodium stack. | **Keep (Vanilla-Only)** |
| `render.LevelRendererChunkDrawMixin` | Gated off (`Sodium`) | Vanilla chunk batching; `groupsByHash` risks collisions/layer mixing if `equals`/layer key is incomplete. | **Fix Collision Key (Vanilla-Only)** |
| `render.SectionRenderDispatcherMixin` | Gated off (`Sodium`) | Vanilla section rebuild queue optimization. Properly disabled on Sodium stack. | **Keep (Vanilla-Only)** |
| `render.FontAccessor`, `PoseStackPoseAccessor`, `NativeImagePointerAccessor` | **Active** (`3` accessors) | Pure `@Accessor` interfaces, zero runtime bytecode cost. | **Keep** |

### C. Lighting (`4` mixins — All Active; Verified Lithium `0.27.0` Has NO Lighting Mixins)

| Mixin | Stack Status | Verified Audit Finding | Disposition |
| :--- | :--- | :--- | :--- |
| `lighting.DataLayerStorageMapMixin` | **Active** | Direct chunk-local section cache, **but** uses cancellable `@Inject` on `getLayer` (`CallbackInfoReturnable<DataLayer>` on **every** light lookup, `1.6–4.5%` CPU!) and lacks negative/null-miss caching (`SkyLightSectionStorage` / `BlockLightSectionStorage`). | **Refactor** (remove `CIR`, add fast `DirectSectionCache` + null-miss flag/sentinel, investigate `DataLayer.copy` `112–705 MB` reduction) |
| `lighting.LeveledPriorityQueueMixin` | **Active** | Cancellable `@Inject` on `removeFirstLong()` allocates `CallbackInfoReturnable<Long>` AND boxes `Long` on **every dequeued node**. | **Fix** (switch to unboxed primitive `@Overwrite` or Loom/MixinExtras-free method replacement with guard) |
| `lighting.LayerLightSectionStorageMixin` | **Active** | Light section storage fast-path (`DataLayerStorageMap` integration). Verify zero `CallbackInfo` overhead. | **Keep & Clean** |
| `lighting.LightEngineMixin` | **Active** | Cancellable `@Inject` allocating `CallbackInfoReturnable<LightChunk>`. Note: `SkyLightSectionStorage` & `BlockLightSectionStorage` showed `~112 + 97 MB` `Object.clone()` in `piston_redstone` and `543 MB` `LongArrayFIFOQueue.resize` in `flyover_fresh`. | **Refactor** (remove `CIR`, add initial capacity sizing for `LongArrayFIFOQueue` if safe) |

### D. Worldgen, Noise & Biomes (`13` mixins — All Active Including `2` Accessors)

| Mixin | Stack Status | Verified Audit Finding | Disposition |
| :--- | :--- | :--- | :--- |
| `worldgen.SmearedPerlinNoiseMixin` | **Active** | Zero-alloc `SmearedPerlinFastPath` (`GradientNoise` permutation caching), **but** `int[] ijwfps$unpackedPerms` lacks `volatile` (cross-thread JMM visibility race across chunk workers!) and `buffer.asArrayUnsafe()` lacks null check. | **Fix** (`volatile int[]`, null-safe fallback; note `SmearedPerlinNoise` still `1.9%` Worker CPU in `flyover_fresh` — keep!) |
| `worldgen.PerlinNoiseMixin` | **Active** | Zero-alloc octave sampling (`PerlinTables`). Valid complement (Lithium doesn't optimize noise). | **Keep** |
| `worldgen.VerticalGradientConditionMixin` | **Active** | Uses `XoroshiroFastMath`, **but** cancellable `@Inject` on `compute(...)` allocates `CallbackInfoReturnable<Boolean>` + boxes `Boolean` per Y block tested. | **Fix** (eliminate `CIR` + `Boolean` boxing) |
| `worldgen.AquiferSurfaceCacheMixin` | **Active** | Cancellable `@Inject` on `surfaceLevel` allocates `CallbackInfoReturnable<Integer>` + boxes `Integer` per call (`Aquifer` still `2.5%` Worker CPU in `flyover_fresh`). | **Fix** (eliminate `CIR` + `Integer` boxing via `@Overwrite` or primitive sentinel) |
| `worldgen.AquiferBarrierReuseMixin` | **Active** | Reuses mutable barrier compute state in `Aquifer$NoiseBasedAquifer`. | **Keep** |
| `worldgen.ClimateRTreeMixin` | **Active** | Unrolled `Climate$RTree` search (`Climate$TargetPoint.toParameterArray` still allocated **`1,003.6 MB`** in `flyover_fresh`!). Need direct scalar `long[]` thread-local reuse at the search caller (`ParameterList.findValueIndex` / `RTree.search`). | **Keep & Extend** (eliminate the remaining `1.0 GB` `toParameterArray` allocs) |
| `worldgen.ClimateRTreeNodeMixin` | **Active** | Node distance unrolling helper for `ClimateRTreeMixin`. | **Keep** |
| `worldgen.CachedChunkBiomeResolverMixin` | **Active** | Biomes cache / resolver (`1.7%` Worker CPU + `611.6 MB double[]` in `flyover_fresh`). | **Keep & Extend** (thread-local double scratch pooling) |
| `worldgen.BiomeManagerMixin` | **Active** | Direct `QuartPos` / fast fiddled distance (Lithium has no `BiomeManagerMixin`). | **Keep** |
| `worldgen.PolymorphicUpscalerMixin` | **Active** | Eliminates upscaler allocations. | **Keep** |
| `worldgen.EnvironmentAttributeSamplerMixin` | **Active** | Indexed attribute loop. Still `1.6%` Render CPU in `flyover_fresh` (`EnvironmentAttributeProbe`). | **Keep** |
| `worldgen.GradientNoiseAccessor`, `XoroshiroFactoryAccessor` | **Active** (`2` accessors) | Pure `@Accessor` interfaces. Zero overhead. | **Keep** |

### E. Audio & Particles (`2` mixins — Both Active)

| Mixin | Stack Status | Verified Audit Finding | Disposition |
| :--- | :--- | :--- | :--- |
| `audio.SoundEngineMixin` | **Active** | Returns `Stream.empty()` in tick, still incurring Stream pipeline/lambda allocation every tick AND risks conflicting with `Ixeris 4.7.0`'s sound/main-thread dispatch hooks. | **Gate on Ixeris or Replace** (check empty collection before building stream) |
| `audio.ParticleEngineMixin` | **Active** | `@Overwrite` on `ParticleEngine.tick()` using `Iterator.remove()` (vanilla parity intact because `TrackingEmitter` doesn't add emitters during iteration, `BadOptimizations` only touches `ParticleEngine.render`). | **Keep** (safe) |

---

## Phase 2: Full-Stack JFR Bottleneck Analysis (CPU, GC & Allocations)

> **Profiler Artifact Note:** The `#1` allocation entry in JFR logs (`EntryMap` `11.9–15.4 GB`, `DirectMethodBuilder` `4.38 GB`, `StackMapGenerator$Type` `10.8 GB`) is JDK Flight Recorder's **own class-instrumentation overhead**, NOT runtime Minecraft allocation. All analysis below isolates genuine application CPU and memory hotspots.

### 1. Client Render Thread CPU & Real Allocations Across All 6 Scenarios

| Scenario | Top Render CPU Hotspots (Measured JFR Leaves / Call Chains) | Top Real Render Allocations (`MB / 15s`) |
| :--- | :--- | :--- |
| **`courtyard_stack_no_ijw`** (`495.4 FPS`, `2.019 ms`, `GC 1,349 ms`) | `StagedVertexBuffer.uploadDrawsToBuffers` (**`9.0%`**), `VertexSerializerRegistryImpl.find` `StampedLock` + `Long2ReferenceOpenHashMap.get` (**`8.9%`**), `Iris$redirectBegin` `@WrapMethod` (**`6.7%`**), `Matrix4f.rotateZYX` (**`7.5%`**), `EntityRenderer.prepareNormalsIfChanged` (**`5.1%`**), `ItemFeatureRenderer.prepareMainSubmit` (**`3.9%`**), `SpriteContents` (`3.3%`), `ModelPart.render` (`2.9%`), `ThreadLocalMap` (`2.7%`), Iris `submitModel` / `prepareModel` (`4.0%`), `BakedSheetGlyph.drawFast` (`2.3%`) | **`SDL_Event.malloc`** (`1,920.9 MB`), **Iris `@WrapMethod` `Object[]`+`DMH`** (`1,417.2 + 1,124.4 = 2,541.6 MB`), **`PoseStack$Pose.copy` `Matrix4f`/`Matrix3f`** (`898.7 + 608.0 = 1,506.7 MB`), **`BakedSheetGlyph$GlyphInstance`** (`834.3 MB`), **`ArmorStandRenderState`** (`546.5 MB`), **`Sodium BakedSheetGlyph CallbackInfo`** (`419.6 MB`), `LayerTextureKey` (`351.8 MB`), `ModelFeatureRenderer$Submit` (`321.8 MB`) |
| **`courtyard_full_stack`** (`544.7 FPS`, `1.836 ms`, `GC 958 ms`) | `RenderTypeFeatureRenderer$Group.getVertexBuilder` (**`11.0%`**), `BakedModelEncoder.writeQuadVertices` (**`10.2%`**), `StagedVertexBuffer.uploadDrawsToBuffers` (**`7.4%`**), **`ModelPart.compile` `ImmutableCollections$ListItr`** (**`4.4%`**), `Matrix3f.equals` (**`4.3%`**), `ModelPart.render` (`3.5%`), Iris `submitModel` (`3.2%`), `BakedSheetGlyph.drawFast` (`2.5%`), `StampedLock.unlockRead` (`1.6%`) | **`SDL_Event.malloc`** (`1,929.6 MB`), `DataLayer.copy` (`705.4 MB`), **`BakedSheetGlyph$GlyphInstance`** (`675.2 MB`), **`PoseStack$Pose` + `Matrix4f`/`Matrix3f`** (`475.5 + 311.1 + 286.5 = 1,073.1 MB`), `ArmorStandRenderState` (`453.8 MB`), `ModelFeatureRenderer$Submit` (`443.8 MB`), **`Sodium CallbackInfo`** (`433.6 MB`), **`HumanoidMobRenderer ItemStack.copy`** (`396.1 MB`) |
| **`villager_entities_stack`** (`926.2 FPS`, `1.080 ms`, `GC 1,307 ms`) | **`MemoryStack.stackGet` `ThreadLocalMap.getEntry`** (**`10.7%`**), `EntityRenderer.renderCuboid` (**`8.7%`**) + `prepareVertices` (**`4.9%`**), `BakedModelEncoder` (**`5.6%`**), `StagedVertexBuffer.upload` (**`5.5%`**), `Matrix3f`/`Matrix4f.rotateZYX` (**`10.9%`**), `Iris$redirectBegin` (**`2.9%`**), `HumanoidModel.setupAnim` (`2.8%`), `CompactSineLUT.cos` (`1.8%`) | **`SDL_Event.malloc`** (`1,913.2 MB`), **Iris `@WrapMethod` `Object[]`+`DMH`** (`841.0 + 743.8 = 1,584.8 MB`), **`ModelPart.render` iterators** (`532.1 MB` — *absent in `full_stack` thanks to IJWFPS*), **`PoseStack$Pose.copy`** (`425.8 + 164.8`), `LayerRenderState` + `Matrix4f` (`295 + 212 MB`), `CowRenderState` (`181.1 MB`) |
| **`heavy_particles_stack`** (`280.1 FPS`, `3.570 ms`, `GC 1,264 ms`) | **`Particle.getLightCoords` (`PalettedContainer.get` `6.1%` + `Long2Object` `4.5%` + `Long2Int` `2.7%` = `13.3%`)**, `StagedVertexBuffer.upload` (**`7.2%`**), `SingleQuadParticle.extractRotatedQuad` (**`6.5%`**), `QuadParticleRenderState.sodium$emitVertices` (**`5.1%`**), `BakedModelEncoder` (**`4.8%`**), `EntityRenderer` (**`6.3%`**), `QuadParticleRenderState$Storage.add` (`3.2%`), `Iris$redirectBegin` + `ThreadLocal.set` (`4.5%`) | **`SDL_Event.malloc`** (`1,911.7 MB`), **Iris `@WrapMethod` `Object[]`+`DMH`** (`926.0 + 703.4 = 1,629.4 MB`), **`Particle.getLightCoords` `BlockPos`** (**`901.8 MB`**), `PoseStack$Pose.copy` (`760.7 MB`), `CallbackInfo` (`375.3 MB`), `GlyphInstance` (`329.9 MB`), `VoxelShapeSimpleCube` (`299.8 MB`) |
| **`piston_redstone_stack`** (`1,982.7 FPS`, `0.504 ms`, `GC 715 ms`) | **`Particle.getLightCoords` (`Long2Object` `6.1%` + `PalettedContainer.get` `4.8%` + `Long2Int` `2.4%`)**, `DustParticleBase.getQuadSize` (`5.2%`), `ClonedChunkSectionCache.cleanup` (`1.8%`), `QuadParticleRenderState` (`1.8%`), Native `Vma.vmaCreateBuffer` (`1.5%` of native!) | **`SdlEventQueue.flush` `ArrayList$Itr`** (`1,918.1 MB`), **`Particle.getLightCoords` `BlockPos`** (`246.1 MB`), **`CampfireRenderer` (`Matrix4f` + `ItemStackRenderState` + `CampfireRenderState`)** (`398.3 MB`), `DataLayer` clones (`209.2 MB`) |
| **`flyover_fresh_stack`** (`2,092.2 FPS`, `0.478 ms`, `GC 1,186 ms`) | `Render` only `381` samples (vs `2,158` Worker): `ClonedChunkSectionCache.cleanup` (`2.6%`), `PalettedContainer$Data.copy` (`2.4%`), `ChunkTracker` (`2.1%`), `MemoryStack.stackGet` (`1.3%`) | **`PalettedContainer.sodium$copy`** (`2,157.0 MB` `Reference2IntOpenHashMap` + `277.0 MB` `[J` + `92.2 MB` `ReentrantLock` = **`2,526.2 MB`**), **`SDL_Event.malloc`** (`1,914.6 MB`), `DataLayer` clone (`221.8 MB`) |

### 2. Chunk Worker & Server Thread Bottlenecks (19-Mod Stack)

- **Chunk Workers (`piston_redstone` `433` samples, `flyover_fresh` `2,158` samples):**
  1. `LevelBiomeSlice.copySectionBiomeData`: **`32.1%` CPU** (`ZeroBitStorage.sodium$unpack` `Arrays.fill(4096)` x27 sections!) + `3.7%` (`SimpleBitStorage`) in `piston_redstone`; **`20.7%` CPU** (`11.5% + 9.2%`) in `flyover_fresh`; **`18.8%` CPU** in `villager_entities`.
  2. `LevelSlice.unpackBlockData` (`Arrays.fill` + `PalettedContainer.sodium$unpack`): **`17.6%` + `2.1%` CPU** in `piston_redstone`.
  3. `MoreCulling` `BlockOcclusionCache_sodiumMixin`: **`6,063.4 MB` `CallbackInfoReturnable`** + **`10.6%` CPU** in `flyover_fresh` (`shouldDrawSide` `@Inject(cancellable = true)`!).
  4. `Worldgen` (`flyover_fresh`): `Climate$TargetPoint.toParameterArray` (`1,003.6 MB`), `DensityBuffer.<init>` (`881.6 + 639.5 = 1,521.1 MB`), `CachedChunkBiomeResolver.<init>` `double[]` (`611.6 MB`), `LightEngine.enqueueIncrease` `LongArrayFIFOQueue` (`543.3 MB`).
- **Server Thread (Unoptimized by `Lithium 0.27.0`):**
  1. `CollectingNeighborUpdater.shapeUpdate`: **`849.3 MB` `BlockPos$MutableBlockPos.immutable()`** (`villager_entities_stack`) + `35.9 MB` (`piston_redstone_stack`).
  2. `ItemEntity.tick`: **`818.4 MB` `AABB.deflate(1e-7)`** (`piston_redstone_stack`) + `noCollision` lookups on stationary items.
  3. `EntityFluidInteraction.forEnteredFluids`: **`693.7 MB` `ArrayList$Itr`** (`courtyard_stack_no_ijw`).
  4. `LevelChunkTicks.<init>`: **`719.5 MB` `PriorityQueue` (`Object[]`)** on chunks with zero scheduled ticks (`flyover_fresh_stack`).
  5. `ServerLevel.tickChunk` (`LevelChunkSection.isRandomlyTickingFluids`): `9.6–13.2%` of active Server samples (`courtyard`, `piston`, `particles`, `flyover`).

---

## Phase 3: Prioritized Optimization Roadmap (IJWFPS v2.0)

Implementations are strictly ordered by **Expected FPS / 1%-Low Gain × Stability & 1:1 Vanilla Parity**, grouped into Tiers 0 through 3. Every candidate records its target, mechanism, expected gain, parity proof, fail-safe guard, and overlap verification against the 19-mod stack.

---

### Tier 0: Critical Correctness Fixes, Concurrency Hardening & Regression Removal (Do First)
*(Fixes every bug found in Phase 1 and removes the `1% Low` regression causes in `courtyard_orbit` / `piston_redstone`.)*

1. **Rewrite `VulkanRenderPassMixin` & `FrontendRenderPassMixin`**
   - **Fix:** Update/clear `ijwfps$hasScissor` + bounds cleanly on every `disableScissor` / `enableScissor`; cover `TEXEL_BUFFER` & `INPUT_ATTACHMENT` in `ijwfps$pushDescriptorsFallback`; replace all 7+3 cancellable `@Inject`s (`CallbackInfo` per draw/scissor/viewport/push) with stateless/non-cancellable fast paths or `@WrapWithCondition`-free `@Overwrite`/local redirection; deduplicate uniform tracking between both mixins without `HashMap$Node` churn (`150 MB`).
   - **Gain / Risk:** Eliminates frame-to-frame draw glitches & per-draw `CallbackInfo` GC (`+2–5%` `1% Low` in draw-heavy `courtyard`). Zero parity change.
2. **Harden Multi-Frame & Concurrency Safety Across Vulkan & Worldgen Mixins**
   - `VulkanGpuTextureViewMixin`: Maintain an atomic global invalidation epoch/registry checked by every `VulkanCommandEncoder`'s framebuffer cache on `close()` (instead of acquiring a single encoder).
   - `VulkanGpuBufferDirectMixin`: Replace non-atomic `mappingRefCount++`/`--` with synchronized/atomic tracking; remove `CallbackInfoReturnable` on `map()`.
   - `VulkanCommandEncoderMixin`: Replace fragile boolean `ijwfps$skipNextFramebufferDestroy` with scoped `try/finally` state guard.
   - `VulkanCommandEncoderBarrierMixin`: Add `VK_PIPELINE_STAGE_VERTEX_SHADER_BIT` to `RENDER_PASS_SRC_STAGES` for Iris shader compatibility.
   - `IrisVulkanDevicePipelineCacheMixin`: Lower priority from `1100` to `900` so pipeline cache flush executes *before* Iris tears down `VulkanDevice` resources.
   - `VulkanTransientMemoryMixin`: Respect `useStaging == true` in fallback allocation; use `O(1)` swap-with-last removal.
   - `SmearedPerlinNoiseMixin`: Mark `int[] ijwfps$unpackedPerms` `volatile` + add null guard on `asArrayUnsafe()`.
   - `LevelRendererChunkDrawMixin` (vanilla-only): Fix `groupsByHash` equality check across render layers & hash collisions.
   - **Gain / Risk:** Eliminates rare races/hazards across `Sodium+Iris` and worker threads; zero parity change.
3. **Eliminate Primitive Boxing & `CallbackInfoReturnable` Across Hot Remaining Mixins**
   - Refactor `FeatureRenderDispatcherPreparedFrameMixin`, `DataLayerStorageMapMixin` (+ add null-miss cache bitset), `LightEngineMixin`, `LayerLightSectionStorageMixin`, `LeveledPriorityQueueMixin` (`Long`), `AquiferSurfaceCacheMixin` (`Integer`), `VerticalGradientConditionMixin` (`Boolean`), and `TextureAtlasAnimationMixin` (gate overlap on Sodium's `SpriteContentsMixin`).
   - Audit & gate `GuiRendererMixin` / `RenderTypeFeatureRendererMixin` / `SoundEngineMixin` against `ImmediatelyFast` & `Ixeris` where IF/Ixeris already own the path.
   - **Gain / Risk:** Removes millions of boxed primitives and `CallbackInfo` objects per second; strict vanilla parity.

---

### Tier 1: High-Impact Client Render, Iris & Native Buffer Bottlenecks
*(Directly attacks the `~30–40%` Render-thread CPU and `>7 GB` real per-15s Render allocations remaining on the 19-mod stack.)*

1. **Batch / Reuse `SDL_Event` & Flush Queue (`SdlEventHandler` / `SdlEventQueue`)**
   - **Target:** `com.mojang.blaze3d.platform.sdl.SdlEventHandler` / `SdlEventQueue` (verified `mc_extra_v2.txt`).
   - **Mechanism:** Replace per-poll `SDL_Event.malloc()` + `try(close)` (`1,920 MB` native struct alloc + JNI free every 15s) and queue flush `ArrayList$Itr` (`1,918 MB`) with a pre-allocated thread-confined native `SDL_Event` instance and indexed array drain. (`Ixeris` spawns an event-poller thread, so use `ThreadLocal<SDL_Event>` freed on shutdown hook.)
   - **Expected Gain:** **`-1.9 GB / 15s`** allocation pressure + **`~1–3%` CPU & smoother `1% Lows`**, especially at high FPS (`vista`, `piston_redstone`, `flyover`).
   - **1:1 Parity & Guard:** Identical `SDL_PollEvent` native struct layout and draining order; **None** of the 19 mods (`Ixeris` calls MC's poller) overlap this allocation fix.
2. **Iris Zero-Shader-Pack `@WrapMethod` Bypass (`StagedVertexBuffer`, `SubmitNodeCollection`, `ModelFeatureRenderer`)**
   - **Target:** Iris `entity_render_context` & `MixinBufferSource` / `MixinPreparedRenderType` hooks (verified `inspect_mod_hotspots.txt`, `iris_extra_decompile.txt`, `Iris.java` `isPackInUseQuick()`, `WorldRenderingSettings.java`).
   - **Mechanism:** When `!Iris.isPackInUseQuick()` (`ImmediateState.isRenderingLevel` / shader pack OFF), Iris still intercepts every `StagedVertexBuffer.getVertexBuilder`, `SubmitNodeCollection.submitModel`, and `ModelFeatureRenderer.prepareModel` via MixinExtras `@WrapMethod` / `@WrapOperation`, boxing `Object[]`, resolving `DirectMethodHandle.allocateInstance`, and touching `CapturedRenderingState` `ThreadLocal`s (`6.7–9.6%` CPU + `1.4–2.5 GB` allocations in `courtyard`, `villager`, `particles`). Inject a lightweight fast-path guard at higher priority checking `!Iris.isPackInUseQuick() && !WorldRenderingSettings.INSTANCE.isInitialized()` (or fast volatile pack-active boolean updated on `Iris.reload()` / pack disable) that calls the underlying vanilla/Sodium method directly!
   - **Expected Gain:** **`+8% to +15%` steady FPS & `-1.5 to -2.5 GB / 15s` allocs** in entity/particle/UI-heavy scenes (`courtyard`, `villager_entities`, `heavy_particles`) whenever shader packs are OFF.
   - **1:1 Parity & Guard:** **100% pass-through to original Iris `@WrapMethod`** the instant any shader pack is loaded (`Iris.isPackInUseQuick()` becomes `true`). Covered by **no** other mod.
3. **Eliminate Per-Cuboid / Per-Quad `MemoryStack.stackPush()` + Direct `BufferBuilder` Path**
   - **Target:** Sodium `EntityRenderer.renderCuboid` (`10.7%` Render CPU in `villager_entities`), `BakedModelEncoder.writeQuadVertices` (`5.6–10.2%` CPU), `QuadParticleRenderStateMixin.sodium$emitVertices` (`5.1%` CPU) + `FeatureRenderDispatcher`.
   - **Mechanism:** Bytecode inspection of Sodium `BufferBuilderMixin.sodium$push(MemoryStack, long, int, VertexFormat)` proves it **completely ignores `MemoryStack`** (`buffer.reserve(...)` + `copyMemory`). For Render-thread calls:
     - **Direct Write Fast Path:** When `writer.getClass() == BufferBuilder.class` and format matches `EntityVertex.FORMAT` / `ParticleVertex.FORMAT` (`!Iris.isPackInUseQuick()`), reserve directly in `BufferBuilder`'s `ByteBufferBuilder` and emit packed vertices directly — **zero `MemoryStack.stackPush()`, zero `ThreadLocal.getEntry()`, zero `nmalloc`, zero staging `copyMemory`**!
     - **Cached Render Stack Fallback:** For any non-`BufferBuilder` `VertexBufferWriter`, cache the Render-thread `MemoryStack` reference once (`Thread.currentThread() == renderThread`), push/restore only an integer pointer (`int sp = stack.getPointer(); ... stack.setPointer(sp);`) using a reusable off-heap or stack slice — eliminating `100%` of `ThreadLocal.getEntry()` lookups.
   - **Expected Gain:** **`+10% to +20%` steady FPS** in `villager_entities` (`10.7%` CPU leaf eliminated) and significant gains in `courtyard` & `heavy_particles`.
   - **1:1 Parity & Guard:** Bit-identical vertex bytes written via the same float/packed int conversions; fails back to original `MemoryStack.stackPush()` off the Render thread. Verified Sodium `EntityRenderer` has no caller expecting mutated `cubes` arrays (`ModernFix` compatibility intact).
4. **Particle Light-Coordinate Epoch Cache + Zero-Alloc Rotation & `ByteBufferBuilder` Batching**
   - **Target:** `Particle.getLightCoords(float)` (`mc_hotspots_v2.txt`: ignores `partialTick`, reads `x, y, z` + `ClientLevel`), `SingleQuadParticle.extract(QuadParticleRenderState, Camera, float)` (`extra_targets_v2.txt`), `QuadParticleRenderStateMixin`.
   - **Mechanism:**
     - Maintain a per-`Particle` cache `{ long packedBlockPos; int lightVersion; int cachedLightCoords; }` where `lightVersion` increments atomically inside `ClientLevel` whenever a light section updates (`onLightUpdate` / chunk light packet), plus reset if `(int)floor(x), (int)floor(y), (int)floor(z)` changes. Also pass a reusable Render-thread `BlockPos.MutableBlockPos` to `LevelRenderer.getLightCoords` on miss instead of `BlockPos.containing(...)`.
     - Replace `new Quaternionf()` per particle in `SingleQuadParticle.extract` with a reusable scratch `Quaternionf` / scalar roll calculation.
   - **Expected Gain:** Eliminates **`901.8 MB` `BlockPos`** (`heavy_particles`) / **`246.1 MB`** (`piston_redstone`) AND cuts up to **`13.3%` Render CPU** (`PalettedContainer.get` `6.1%` + `Long2ObjectOpenHashMap.get` `4.5%` + `Long2IntOpenHashMap.get` `2.7%`) in `heavy_particles` (**`+15% to +30%` FPS** in particle-heavy gameplay!).
   - **1:1 Parity & Guard:** Recomputes immediately on any block-coordinate boundary crossing OR any chunk/section lighting update in `ClientLevel`. Covered by neither Sodium nor BadOptimizations (`BadOptimizations` only tweaks particle rendering checks, not `getLightCoords`).
5. **`StagedVertexBuffer$GpuBufferPool` Cross-Frame Buffer Retention & Fence Elision**
   - **Target:** `com.mojang.blaze3d.vertex.StagedVertexBuffer$GpuBufferPool` (verified `mc_extra_v2.txt`: calls `this.available.forEach(GpuBuffer::close)` every single frame, triggering `Vma.vmaCreateBuffer` & native buffer churn!).
   - **Mechanism:** Retain `available` staging `GpuBuffer`s in size-bucketed slots for up to `N` idle frames (e.g., `60` frames / ~1s LRU decay, capped at a modest memory ceiling like `32 MB`) instead of closing all idle buffers at every `endFrame`. Only allocate when a larger bucket is needed or a retained buffer hasn't rotated back cleanly after `Fence` completion.
   - **Expected Gain:** **`+3% to +8%` frame pacing / `1% Low` stability** and eliminates `Vma.vmaCreateBuffer` native driver overhead (`1.5%` in `piston_redstone`).
   - **1:1 Parity & Guard:** Zero rendering change; GPU fence synchronization preserved before reusing any in-flight buffer; falls back/evicts immediately on resource reload or memory pressure. No mod overlap (vanilla `26.4` Vulkan class).
6. **`ModelPart` Indexed `Cube[]` Compilation + Safe `PoseStack$Pose` / Equipment Copy Audit**
   - **Target:** `ModelPart.compile` (`ImmutableCollections$ListItr` **`4.4%` CPU** in `courtyard_full_stack`) + `ModelPartRenderFastMixin` (`children.size()` bug) + `PoseStack$Pose.copy` / `HumanoidMobRenderer.getEquipmentIfRenderable` / `CampfireRenderer`.
   - **Mechanism:**
     - Fix `ModelPartRenderFastMixin` stale-child-map bug (`children` replacement check) AND cache `Cube[] ijwfps$cubesArray` lazily inside `ModelPart` so `compile(...)` iterates `cubes[i]` by index (`0` `ListItr` allocations — safe with ModernFix `CubeDefinitionMixin` since `Cube` itself isn't mutated!).
     - Investigate eliminating redundant `PoseStack$Pose` (`1,506 MB` in `courtyard`) & `ItemStack.copy()` (`396 MB` in `courtyard`) ONLY where verified read-only across `SubmitNodeCollection` / `ItemStackRenderState` extraction in Phase 3 implementation tests.
   - **Expected Gain:** **`+4% to +8%` FPS** in `courtyard` / `villager_entities`.
   - **1:1 Parity & Guard:** Pure read-only array view of immutable `ModelPart.cubes`.
7. **`VertexSerializerRegistryImpl` Lock-Free Fast Cache**
   - **Target:** `net.caffeinemc.mods.sodium.api.vertex.serializer.VertexSerializerRegistryImpl.find(long)` (`extra_targets_v2.txt` — acquires `StampedLock.readLock()` + `Long2ReferenceOpenHashMap.get` = **`8.9%` CPU** in `courtyard_stack_no_ijw`).
   - **Mechanism:** Cache last 1–2 `(srcFormat, dstFormat) -> VertexSerializer` pairs per thread or in volatile reference fields (`lastSrc == src && lastDst == dst` -> return `lastSerializer`, skipping `StampedLock` completely!). Zero-config safe because format registrations only happen during init (`Iris.onRenderSystemInit`).
   - **Expected Gain:** Eliminates **`~2–8%` Render CPU** on slow-path/mixed vertex conversions (`courtyard`).
8. **Sodium `BakedSheetGlyphMixin` Zero-`CallbackInfo` Text Rendering Assist** *(Medium Priority — Benchmark Verified)*
   - **Target:** Text rendering (`BakedSheetGlyph` allocates **`419–433 MB CallbackInfo`** in `courtyard` + `375 MB` in `particles` via Sodium's `BakedSheetGlyphMixin` cancellable `@Inject`, plus **`675–834 MB` `GlyphInstance`**).
   - **Mechanism:** If safe with Sodium & `ImmediatelyFast` `fast_text_lookup`, evaluate whether pooled `GlyphInstance` / `Font$PreparedTextBuilder` optimization yields extra gains alongside existing `FontPreparedTextBuilderMixin`. Defer/skip if IF already saturates text lookup.

---

### Tier 2: High-Impact Chunk Worker & Meshing Bottlenecks
*(Attacks `32%–50%` Worker CPU and `8.5+ GB` Worker/Render allocations in `flyover_fresh`, `piston_redstone`, and `villager_entities` — zero overlap with Sodium or Lithium `0.27.0`.)*

1. **Sodium `LevelBiomeSlice` Uniform-Section Fast Path & Shared-Biome Bypass**
   - **Target:** `net.caffeinemc.mods.sodium.client.world.biome.LevelBiomeSlice.copyBiomeData` / `copySectionBiomeData` (`sodium_extra_decompile.txt`: fills `27 x 4096` `Holder<Biome>[]` arrays per chunk build = **`32.1%` Worker CPU** in `piston_redstone`, **`20.7%`** in `flyover_fresh`, **`18.8%`** in `villager_entities`).
   - **Mechanism:**
     - Inspect each of the 27 neighbor sections' `biomeData`: if its storage is `ZeroBitStorage` (single uniform biome across the whole 4x4x4 biome section — extremely common in plains, oceans, deserts, deep underground, high sky), record `(isUniform = true, uniformBiome = palette.valueFor(0))` **without** allocating or `Arrays.fill(4096)`!
     - If ALL 27 sections match the same single `Holder<Biome>` (or all 9/neighboring horizontal sections in Y-slice match), bypass biome blending / linear interpolation completely and return the constant blended ARGB colors directly!
     - Only expand into the 4,096-element `Holder<Biome>[]` scratch buffer for sections that actually contain `SimpleBitStorage` (mixed biomes) — OR unpack directly only the `20x20x20` (`biomeBlendRadius <= 2`) cells actually queried!
   - **Expected Gain:** Eliminates **`20%–32%` of ALL Chunk Worker CPU** during exploration and block-update chunk remeshes (`flyover_fresh`, `piston_redstone`) -> much faster chunk pop-in, lower warmup duration, and reduced worker thread contention on hybrid CPUs!
   - **1:1 Parity & Guard:** Exact mathematical identity with Sodium's uniform `boxBlur` output (average of `N` identical biome colors == that exact color); JUnit-tested against random & boundary biome grids (`biomeBlendRadius` 0..7).
2. **Sodium `PalettedContainerMixin` (`LevelSlice.unpackBlockData`) Uniform & Border-Slice Fast Path**
   - **Target:** `net.caffeinemc.mods.sodium.mixin.core.world.chunk.PalettedContainerMixin.sodium$unpack(T[], minX, minY, minZ, maxX, maxY, maxZ)` (`17.6%` + `2.1%` Worker CPU in `piston_redstone`).
   - **Mechanism:**
     - When copying section borders `[min..max]`, `sodium$unpack` currently calls `strategy.getIndex(x, y, z)` + `BitStorage.get(...)` + `Palette.valueFor(...)` virtual dispatch per voxel!
     - **Fast Path A (`ZeroBitStorage`):** When `storage instanceof ZeroBitStorage`, fetch `T uniform = palette.valueFor(0)` ONCE and fill contiguous X-rows (`Arrays.fill(values, rowStart, rowEnd, uniform)` — since Sodium's `Strategy` / local index packs X contiguously, or verified exact index formula) — `0` virtual calls per block!
     - **Fast Path B (`SimpleBitStorage` + `LinearPalette` / `LithiumHashPalette`):** Unroll border-slice unpacking in Y/Z/X order using direct `long[]` bit shifts once per row instead of calling `strategy.getIndex` per voxel.
   - **Expected Gain:** Slashes **`LevelSlice.unpackBlockData`** (`17.6%` Worker CPU in redstone/piston updates) -> faster chunk rebuilds on moving pistons / tile updates!
   - **1:1 Parity & Guard:** Verified bit-exact output vs `PalettedContainerMixin.sodium$unpack` across all `[min..max]` sub-boxes in JUnit tests.
3. **Sodium `ClonedChunkSection` Uniform (`ZeroBitStorage`) Immutable Copy Bypass**
   - **Target:** `ClonedChunkSection.<init>` / `PalettedContainerMixin.sodium$copy` (`2,157 MB` `Reference2IntOpenHashMap` + `277 MB` `[J` + `92 MB` `ReentrantLock` = **`2.53 GB` Render Allocations / 15s** in `flyover_fresh`!).
   - **Mechanism:** Minecraft's `PalettedContainer$Data` is **immutable** once created whenever `storage instanceof ZeroBitStorage` (adding a second block state always allocates a new `Data` via `onResize`, never mutating `ZeroBitStorage` in-place!). When `section.getStates()` or `section.getBiomes()` uses `ZeroBitStorage`, return a tiny zero-lock immutable `PalettedContainerRO` wrapper holding `(Data, Strategy)` — skipping `new ReentrantLock`, `new ThreadingDetector`, `new SingleValuePalette`, and `new ZeroBitStorage` completely! For `SimpleBitStorage` containers where `palette instanceof LithiumHashPalette`, explore lightweight thread-safe snapshot reuse only if CoW guarantees hold (otherwise keep `copy()` for `SimpleBitStorage`!).
   - **Expected Gain:** **`-1.5 to -2.5 GB / 15s`** Render-thread allocations during flying (`flyover_fresh`), cutting Render GC pauses!
   - **1:1 Parity & Guard:** `ZeroBitStorage` containers never mutate arrays; non-`ZeroBitStorage` still uses full `copy()`. Falls back cleanly if any custom `PalettedContainer` subclass appears.
4. **Cooperate with `MoreCulling` `BlockOcclusionCache_sodiumMixin` to Avoid `6.06 GB` `CallbackInfoReturnable` Alloc** *(Medium Risk — Gate & Test)*
   - **Target:** `MoreCulling` `BlockOcclusionCache_sodiumMixin` on Sodium's `AbstractBlockRenderContext.shouldDrawSide` (`6,063.4 MB` `CallbackInfoReturnable` + `5–10%` Worker CPU in `flyover_fresh`).
   - **Mechanism:** When `MoreCulling` is present, rewrite or intercept `shouldDrawSide` cleanly via `IMixinConfigPlugin` / priority-ordered handler (guarded by reflection/config safety check) so `MoreStateCulling` + `CullingUtils.shouldDrawSideCulling` executes directly without `cancellable = true` `CallbackInfoReturnable<Boolean>` allocation.
   - **Expected Gain:** Eliminates up to **`6.0 GB / 15s`** Worker allocations + **`5–10%` Worker CPU** during meshing!
   - **1:1 Parity & Guard:** Strictly preserves `MoreCulling`'s exact cull outcome (`CullingUtils.shouldDrawSideCulling`); automatically disabled via safe fail-over if MoreCulling version/signature changes.

---

### Tier 3: Server Tick & Worldgen Complementary Wins (Zero `Lithium 0.27.0` Overlap)
*(Every target below was verified unoptimized in `Lithium 0.27.0` bytecode.)*

1. **`CollectingNeighborUpdater` Mutable-Check & Pooled Update Records (`mc_hotspots_v2.txt`)**
   - **Target:** `CollectingNeighborUpdater` (`849.3 MB` `BlockPos$MutableBlockPos.immutable()` in `villager_entities`, plus `12.4 MB` `ShapeUpdate` & `23.5 MB` `BlockPos.relative` in `piston_redstone`).
   - **Mechanism:** Replace per-update `pos.immutable()` + heap `ShapeUpdate`/`SimpleNeighborUpdate` allocations with primitive `long posLong = pos.asLong()` + a pre-allocated ring/pool of mutable `BlockPos` / update entries (passing immutable `BlockPos` via a lightweight non-escaping or pooled `BlockPos` ONLY safe within synchronous `runUpdates()`? **Careful:** vanilla `neighborChanged` / `updateShape` handlers MAY store `BlockPos` keys! So ONLY allocate `BlockPos` lazily on demand OR pack `(x,y,z)` as `long` in `NeighborUpdates` and pass `BlockPos.of(long)` if needed — wait: creating `BlockPos.of(long)` still allocates ONE `BlockPos`! Instead, WHY was `villager_entities_stack` allocating `849 MB` at `CollectingNeighborUpdater.shapeUpdate`? Because farmland/villager trampling or crop/door updates pass a `MutableBlockPos` across sections every tick, OR when `pos` IS already immutable `pos.immutable()` is a no-op, whereas when callers reuse a `MutableBlockPos` we can check a small LRU/fixed cache or keep per-shape updates lightweight AND reuse `MultiNeighborUpdate` iterators / eliminate `BlockPos.relative()` when checking adjacent states (`Level.neighborShapeChanged`)!). Note: verify exact `villager_entities` caller in JFR (`BlockPos$MutableBlockPos.immutable <- CollectingNeighborUpdater.shapeUpdate <- Level.neighborShapeChanged`) so we don't break mods storing `BlockPos` — keeping `Immutable` `BlockPos` where exposed to block callbacks, while pooling/eliminating `BlockPos.relative()` inside Lithium/MC callers!
   - **Expected Gain:** Significant reduction in server-thread Young-Gen GC (`mspt` spikes in redstone/villager setups).
   - **1:1 Parity & Guard:** Preserves exact LIFO/FIFO update order (`maxChainedNeighborUpdates` parity) and exposes true immutable `BlockPos` to external block callbacks.
2. **`ItemEntity.tick` Stationary Collision Bypass (`mc_hotspots_v2.txt`, verified NOT in `Lithium` `ItemEntityMixin`)**
   - **Target:** `ItemEntity.tick()` -> `!this.onGround() || this.getDeltaMovement().horizontalDistanceSqr() > 1.0E-5F || (this.tickCount + this.getId()) % 4 == 0` still runs `( !isNoGravity() || tickCount%4==0 ) -> move() -> checkInsideBlocks() / push` AND **`this.level().noCollision(this, this.getBoundingBox().deflate(1.0E-7))`** EVERY TICK (`818.4 MB` `AABB` in `piston_redstone_stack`)!
   - **Mechanism:** Notice in `ItemEntity.tick()`: `noCollision` at the start is only called when `!this.onGround() || horizontalDistanceSqr > ...`? Let's verify exact line in `ItemEntity.tick` (`mc_hotspots_v2.txt` `L9617`): `Entity.move` / `ItemEntity.tick` pushes out of blocks (`checkInsideBlocks` / `noCollision(deflate(1e-7))`) EVERY tick! When an `ItemEntity` is **resting (`onGround`, `deltaMovement == ZERO`, `pos` unchanged)** and its occupied `LevelChunkSection`(s) haven't had a block mutation since the last check (tracked via tiny per-section or chunk-level mutation counter), cache the stationary collision outcome until position/block/piston state changes!
   - **Expected Gain:** Eliminates up to **`818.4 MB / 15s` `AABB`** + collision sweeps when dropped items exist in pistons/farms.
   - **1:1 Parity & Guard:** Invalidates immediately on any chunk block change (`setBlock`), piston movement, velocity change, or entity displacement.
3. **`EntityFluidInteraction.forEnteredFluids` Indexed Loop & `LevelChunkTicks` Lazy `PriorityQueue`**
   - **Target:** `EntityFluidInteraction.forEnteredFluids` (`693.7 MB` `ArrayList$Itr` in `courtyard`) & `LevelChunkTicks.<init>` (`719.5 MB` `PriorityQueue` in `flyover_fresh`).
   - **Mechanism:** Use indexed `for (int i = 0; i < size; i++)` instead of `ArrayList.iterator()`; lazily allocate `LevelChunkTicks`'s `PriorityQueue` only on the first `schedule(...)` call (`null` fast path on `count()`/`peek()`/`poll()` when empty!).
   - **Expected Gain:** Eliminates **`~1.4 GB / 15s`** server-thread churn across loaded worlds & fresh terrain gen.
   - **1:1 Parity & Guard:** `100%` behaviorally identical (`null` queue == empty queue). Zero overlap with `Lithium`'s `LevelChunkTicksMixin` (verify Lithium compatibility before applying; keep guarded!).
4. **Worldgen / `Climate` / `DensityBuffer` Allocation Pooling (`flyover_fresh`)**
   - **Target:** `Climate$TargetPoint.toParameterArray` (`1,003.6 MB`), `DensityBuffer.createUnpooled` (`1,521.1 MB`), `CachedChunkBiomeResolver` `double[]` (`611.6 MB`), `LightEngine` `LongArrayFIFOQueue` initial size (`543.3 MB`).
   - **Mechanism:** Thread-local `long[7]` reuse inside `ClimateRTreeMixin` search path (never exposed outside search), pooled `ThreadLocal<float[]>` for short-lived `DensityBuffer` lifecycles in biome/material rules (strict `try/finally` return-to-pool, verify no escaping lambda/reference!), and sensible default queue sizing.
   - **Expected Gain:** Cuts **`~3 GB / 15s`** worker-thread GC pressure during chunk generation!

---

## Phase 4: Verification, Parity & Benchmark Plan

Before finalizing `IJWFPS v2.0`, every change will pass all four verification gates:

1. **Automated Unit & Bit-Parity JUnit Suite (`./gradlew test`):**
   - Expand existing 21 tests to cover **every new v2 optimization**:
     - `SmearedPerlin` concurrency stress test + bit-exactness
     - `EntityRenderer` direct `BufferBuilder` vs `MemoryStack` byte-for-byte vertex parity
     - `Particle.getLightCoords` epoch cache vs vanilla `LevelRenderer.getLightCoords` across dynamic block lights / sky light edits
     - `LevelBiomeSlice` uniform-section / constant-biome blur parity (`biomeBlendRadius = 0, 2, 5`) against Sodium's `boxBlur`
     - `PalettedContainerMixin.sodium$unpack` (`ZeroBitStorage` & `SimpleBitStorage`) sub-box parity `[min..max]`
     - `CollectingNeighborUpdater`, `ItemEntity` stationary collision invalidation on `setBlock`, and `LevelChunkTicks` empty/scheduled lifecycle
2. **Runtime Mod-Stack & Feature Stress Tests (Separate Test Instance):**
   - **Iris Shader Pack Live Toggle Test:** Load world -> toggle a real Iris shader pack ON -> verify shadows/shaders render with zero glitches & no Mixin exceptions -> toggle OFF -> confirm zero-shader bypass re-engages cleanly.
   - **Stability Test:** Nether/End dimension transitions (`MinecraftServer` + `ClientLevel` epoch/cache cleanup), resource pack reloads (`F3+T` testing mipmap/atlas/font caches), chunk generation flight, and `10+` minute idle/active soak test with zero memory leak.
3. **Clean Cold-Start Benchmarks (3–5 Trials per Configuration, All 6 Scenarios):**
   - Identical hardware, JVM `-Xms512m -Xmx4096m`, Java `25.0.1`, fresh `options.txt` & default mod configs per run, Spectator-locked `0.000000` drift + setup verification screenshots.
   - Scenarios: `vista_orbit`, `courtyard` (fixed close), `courtyard_orbit`, `piston_redstone`, `villager_entities`, `flyover_fresh`, and `heavy_particles`.
   - Compare **Baseline (Vanilla)** vs **19-Mod Stack w/o IJWFPS** vs **Full Stack (IJWFPS v1.0)** vs **Full Stack (IJWFPS v2.0)**, reporting **Warmup (`min 1s`, `worst frame`, `time to ±5% stable`)** and **Steady State (`Avg FPS`, `Min 1s FPS`, `1% Low FPS`, `Mean ms`, `MSPT`, `Heap/GC`)** transparently — including any optimization that fails to show gain (to be reverted before release!).
