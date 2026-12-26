# Core Rendering & Staging (Domain D4)

Domain **D4** sits between Minecraft's gameplay renderers and the RenderPearl GPU backend—handling how vertex data is reserved, staged, copied to the GPU, how per-frame matrices/poses are allocated, how rain/snow columns are built, and how vanilla chunk drawing works when Sodium is absent.

Its flagship V4 additions are **`render.staged_direct_write` (`RFC-040`)**, which eliminates CPU-side `memCopy` passes by writing vertices directly into `HOST_CACHED` Vulkan staging memory (`+16.83%` isolated FPS on `W2_entities`), and **`render.weather_column_cache` (`RFC-005`)**, which caches rain/snow geometry in L1-resident primitive arrays (`+15.1%` isolated FPS on `W3_particles_active`).

## Features on This Page (`10` Features · `21` Client Mixins)

| Feature ID | Risk | Era / RFC | Active on 17-Mod Stack | Summary |
|---|---|---|---|---|
| [`render.direct_buffer_access`](#renderdirect_buffer_access) | `R2` | V3 + M1 Foundation | Active | Shared zero-overhead duck bridges for raw `BufferBuilder` reservation, 2D glyphs, frustum tests, and particle storage |
| [`render.byte_buffer_access`](#renderbyte_buffer_access) | `R2` | V3 Foundation | Active | Exposes native `ByteBufferBuilder$Result` pointer/offset/size without transient `DirectByteBuffer` wrappers |
| [`render.staged_vertex_upload`](#renderstaged_vertex_upload) | `R3` | V3 Foundation | Active | Persistent-pointer upload path with single-pass unsorted free and coalesced dual-buffer Sync2 barrier |
| [`render.staged_direct_write`](#renderstaged_direct_write) | `R4` | **`RFC-040`** (M6) | Active | Zero-copy vertex writing directly into `HOST_CACHED` Vulkan staging memory + 2-frame pool hysteresis |
| [`render.frame_arena`](#renderframe_arena) | `R2` | V3 + M1 Foundation | Active | Frame-scoped Render-thread slab arena pooling `PoseStack$Pose`, `Matrix4f`, and GUI item render states |
| [`render.feature_group_prepare`](#renderfeature_group_prepare) | `R1` | V2/V3 Foundation | Active | Turns `RenderTypeFeatureRenderer.prepareGroup` from `O(N²)` re-iteration into `O(1)` newest-group iteration |
| [`render.weather_column_cache`](#renderweather_column_cache) | `R2` | **`RFC-005`** (M1) | Active | Light-epoch-invalidated SoA weather column grid, MoreCulling zero-alloc frustum parity, and persistent staging |
| [`render.vanilla_chunk_draw`](#rendervanilla_chunk_draw) | `R2` | V2/V3 Foundation | Auto-disabled (`conflictsWith: sodium`) | Zero-slice-alloc vanilla chunk draw grouping and ordinal-indexed uber-buffer lookup |
| [`render.vanilla_vertex_math`](#rendervanilla_vertex_math) | `R2` | V2/V3 Foundation | Auto-disabled (`conflictsWith: sodium`) | Allocation-free scalar matrix/normal transforms and thread-local `BakedQuadScratch` for vanilla `VertexConsumer` |
| [`render.vanilla_buffer_builder`](#rendervanilla_buffer_builder) | `R2` | V2/V3 Foundation | Auto-disabled (`conflictsWith: sodium, iris`) | Outlined `BufferBuilder` diagnostics for C2 inlining + batch entity reservation for vanilla mode |

---

## `render.direct_buffer_access`

> **Quick Summary (Plain English):** Provides a shared set of safe, direct-memory hooks that let IJWFPS's entity, particle, weather, and text optimizers reserve and write whole batches of vertices at once instead of one vertex at a time.

| Property | Value |
|---|---|
| **Feature ID** | `render.direct_buffer_access` |
| **Domain / Risk Band** | `D4` (`d4`) · `R2` (V3 + M1 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None *(depended on by 8 downstream features across D4, D6, and D7)* |

### How Vanilla Behaves
Vanilla `BufferBuilder` only accepts vertices one element/vertex at a time (`addVertex`, `setColor`, `setUv`, `setLight`), updating `elementsToFill` bitmasks and calling `ByteBufferBuilder.reserve(stride)` per vertex. Sodium's `VertexBufferWriter.push` stages vertices into `MemoryStack` and copies them into `ByteBufferBuilder`. Meanwhile, `Frustum.isVisible(AABB)` requires an `AABB` object, and `BakedSheetGlyph` / `QuadParticleRenderState.Storage` keep their internal metrics and arrays private.

### Why That Is Slow
Per-vertex reservations, element-mask tracking, intermediate `MemoryStack` + `memCopy` passes, and `AABB` / `Matrix4f` heap allocations sit inside the hottest loops of entity, particle, weather, and text rendering.

### How IJWFPS Improves It
Attaches four pure duck-interface mixins (zero vanilla method overrides or injections on their own) plus two core utilities:
1. **`DirectBufferBuilderAccess` (`BufferBuilderDirectAccessMixin`):** Validates exact class identity (`getClass() == BufferBuilder.class`), `building`, `elementsToFill == 0`, non-`LINES` topology, exact `VertexFormat`, and vertex count cap (`<= 16,777,215`), then reserves `vertexCount * stride` bytes in ONE `ByteBufferBuilder.reserve(...)` call.
2. **`DirectVertexFormats`:** Validates little-endian byte order, vertex strides, and every `VertexFormatElement` offset once at class init for 3D world text (`28 B`), 2D GUI text (`24 B`), and particles/weather (`28 B`).
3. **`BakedSheetGlyphFastAccess` (`BakedSheetGlyphAccessMixin`):** Exposes direct 2D `Matrix3x2fc` glyph/effect emission (1 single reservation for 1–4 quads, bypassing `new Matrix4f().mul(pose)`).
4. **`FrustumFastAccess` & `QuadParticleStorageAccess` & `RenderThreadStack`:** Enables zero-`AABB` primitive frustum checks, flat particle array reads, and fast `Thread.currentThread() == renderThread` scratch access without `ThreadLocal.get()`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d4_render/direct_buffer_access/BufferBuilderDirectAccessMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/direct_buffer_access/BufferBuilderDirectAccessMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d4_render/direct_buffer_access/BakedSheetGlyphAccessMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/direct_buffer_access/BakedSheetGlyphAccessMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d4_render/direct_buffer_access/FrustumFastAccessMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/direct_buffer_access/FrustumFastAccessMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d4_render/direct_buffer_access/QuadParticleStorageAccessMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/direct_buffer_access/QuadParticleStorageAccessMixin.java)
- **Core Helpers:**
  - [`src/main/java/com/ijwfps/core/render/DirectVertexFormats.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/render/DirectVertexFormats.java)
  - [`src/main/java/com/ijwfps/core/render/RenderThreadStack.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/render/RenderThreadStack.java)
- **Bridges:**
  - [`src/main/java/com/ijwfps/bridge/render/DirectBufferBuilderAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/DirectBufferBuilderAccess.java)
  - [`src/main/java/com/ijwfps/bridge/render/BakedSheetGlyphFastAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/BakedSheetGlyphFastAccess.java)
  - [`src/main/java/com/ijwfps/bridge/render/FrustumFastAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/FrustumFastAccess.java)
  - [`src/main/java/com/ijwfps/bridge/render/QuadParticleStorageAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/QuadParticleStorageAccess.java)
- **Vanilla Parity & Safety Guards:**
  - Zero behavior change unless called by an enabled downstream feature; disabling `render.direct_buffer_access` transitively disables all 8 dependent features via the DAG resolver.
  - `ijwfps$reserveRawDirect` returns `0L` on subclasses, `LINES` topology, incomplete vertices, mismatched format, or overflow, forcing callers onto vanilla `VertexConsumer`.
  - `DirectVertexFormats.*_VALID` disables raw writes automatically on big-endian hardware or altered vertex layouts.
  - `RenderThreadStack` allocates fresh scratch instances if invoked off the Render thread.
- **Covering Tests:** [`src/test/java/com/ijwfps/M1FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M1FeaturesParityTest.java) (`directVertexFormatsMatchMinecraft264Layouts`, `rfc002Glyph2dTransformMatchesVanillaMatrix4f`), [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java).

</details>

### Measured Impact
- **Measured via Dependent Features:** Directly powers [`ui.text_outline_single_pass`](Opt-UI-HUD-Text-and-Fonts#uitext_outline_single_pass) (`+90.5%` FPS `W4_text_f3`), [`render.weather_column_cache`](#renderweather_column_cache) (`+15.1%` FPS `W3`), [`compat.sodium.multi_quad_batch`](Opt-Entities-and-Particles#compatsodiummulti_quad_batch) (`+5.43%` `W1_draw`), [`compat.sodium.quad_particle_batch`](Opt-Entities-and-Particles#compatsodiumquad_particle_batch) (`+2.2%–3.3%` `W3`), and [`ui.glyph_pose_scratch`](Opt-UI-HUD-Text-and-Fonts#uiglyph_pose_scratch) (`+1.44%` `W4_gui_tooltip`).

---

## `render.byte_buffer_access`

> **Quick Summary (Plain English):** Lets IJWFPS read the native memory address, byte offset, and size of completed vertex slices directly as primitives instead of allocating temporary `DirectByteBuffer` wrapper objects during every upload.

| Property | Value |
|---|---|
| **Feature ID** | `render.byte_buffer_access` |
| **Domain / Risk Band** | `D4` (`d4`) · `R2` (V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None *(depended on by [`render.staged_vertex_upload`](#renderstaged_vertex_upload))* |

### How Vanilla Behaves
`ByteBufferBuilder.Result.byteBuffer()` validates its generation counter and allocates a new `DirectByteBuffer` wrapper (`MemoryUtil.memByteBuffer(pointer + offset, size)`) every time the staging uploader needs to copy vertex data.

### Why That Is Slow
Every slice of every draw in `StagedVertexBuffer.uploadDrawsToBuffers` allocated a short-lived `DirectByteBuffer` solely to obtain its address and length for native memory copying, and `Result.offset` was inaccessible for direct-staging alignment verification.

### How IJWFPS Improves It
Adds two pure read-only duck-interface mixins exposing `ijwfps$address()` (`pointer + offset`), `ijwfps$size()`, and `ijwfps$offset()` directly as primitives with zero wrapper allocation.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d4_render/byte_buffer_access/ByteBufferBuilderFastReserveMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/byte_buffer_access/ByteBufferBuilderFastReserveMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d4_render/byte_buffer_access/ByteBufferBuilderResultMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/byte_buffer_access/ByteBufferBuilderResultMixin.java)
- **Bridges:**
  - [`src/main/java/com/ijwfps/bridge/render/IjwfpsByteBufferBuilderAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/IjwfpsByteBufferBuilderAccess.java)
  - [`src/main/java/com/ijwfps/bridge/render/IjwfpsBufferResultAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/IjwfpsBufferResultAccess.java)
- **Vanilla Parity & Safety Guards:**
  - Zero vanilla method modifications.
  - `ijwfps$address()` verifies `generation == this.generation && this.pointer != 0L` and throws vanilla's exact `IllegalStateException("Buffer is no longer valid")` on stale or freed results.
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java).

</details>

### Measured Impact
- **Jointly Measured:** Serves as the zero-allocation slice bridge for [`render.staged_vertex_upload`](#renderstaged_vertex_upload) and [`render.staged_direct_write`](#renderstaged_direct_write).

---

## `render.staged_vertex_upload`

> **Quick Summary (Plain English):** Eliminates temporary buffer-mapping wrappers during GPU vertex uploads, skips a redundant second loop over unsorted draws, and combines vertex and index GPU copies behind a single Vulkan barrier.

| Property | Value |
|---|---|
| **Feature ID** | `render.staged_vertex_upload` |
| **Domain / Risk Band** | `D4` (`d4`) · `R3` (V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | [`render.byte_buffer_access`](#renderbyte_buffer_access), [`vulkan.direct_buffer_mapping`](Opt-RenderPearl-Vulkan-Backend#vulkandirect_buffer_mapping) |

### How Vanilla Behaves
`StagedVertexBuffer.uploadDrawsToBuffers` slices and maps a staging `GpuBuffer` (allocating `GpuBufferSlice`, `MappedView`, `DirectByteBuffer`, and an unmap callback), copies vertex slices in one pass, loops a second time to sort translucent quads and free data, and then invokes up to two separate `commandEncoder.copyToBuffer(...)` calls—each issuing its own Vulkan memory barrier.

### Why That Is Slow
Before V3, `uploadDrawsToBuffers` consumed `3.88%` of Tour Render-thread JFR CPU (`V3_PERFORMANCE_REPORT.md`) due to per-upload map/unmap churn, per-slice `DirectByteBuffer` allocations, unnecessary second loops over opaque draws, and double GPU barriers when both vertices and sorted indices are uploaded.

### How IJWFPS Improves It
1. **Direct Persistent Pointer:** Acquires `stagingBuffer`'s persistent native address directly via `PersistentMappingHolder` (skipping `slice`/`map`/`MappedView`/`Runnable`).
2. **Single-Pass Copy & Free:** Copies slices via `MemoryUtil.memCopy(access.ijwfps$address(), dst, len)`, frees unsorted draws immediately on the first pass, and skips the second pass completely when no draw requires translucent quad sorting.
3. **Coalesced GPU Copy + Single Barrier:** `StagedVertexUploadHelper.copyStagingToDevice(...)` calls `VulkanEncoderAccess.ijwfps$copyStagedBuffers(...)`, issuing `vkCmdCopyBuffer` for both vertex and optional index buffers followed by ONE scoped Sync2 `vkCmdPipelineBarrier2KHR`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d4_render/staged_vertex_upload/StagedVertexBufferUploadMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/staged_vertex_upload/StagedVertexBufferUploadMixin.java) (`@Overwrite uploadDrawsToBuffers`)
- **Core Helpers:** [`src/main/java/com/ijwfps/core/render/StagedVertexUploadHelper.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/render/StagedVertexUploadHelper.java)
- **Bridges:** `IjwfpsBufferResultAccess`, `PersistentMappingHolder`, `VulkanEncoderAccess`.
- **Vanilla Parity & Safety Guards:**
  - Falls back verbatim to vanilla `stagingBuffer.slice(...).map(false, true)` if the buffer is closed, not a `PersistentMappingHolder`, or returns `0L`.
  - Falls back to standard `commandEncoder.copyToBuffer(...)` if called inside an active render pass or on a non-Vulkan backend.
  - Preserves `decodeSortingPoints(draw)` so Sodium's translucent quad-sorting hook runs identically.
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java), LunarG SyncVal (`0` hazards).

</details>

### Measured Impact
- **Jointly Measured (V3/V4 Baseline + Fallback):** Eliminated wrapper allocations and duplicate barriers in `STACK_350`; remains the fast fallback path beneath [`render.staged_direct_write`](#renderstaged_direct_write) for interleaved multi-slice buffers.

---

## `render.staged_direct_write`

> **Quick Summary (Plain English):** Lets Minecraft write entity, item, particle, and UI vertices straight into CPU-cached Vulkan staging memory instead of writing them into a temporary C-heap buffer and copying megabytes per frame before sending them to the GPU.

| Property | Value |
|---|---|
| **Feature ID** | `render.staged_direct_write` |
| **Domain / Risk Band** | `D4` (`d4`) · `R4` (**`RFC-040`**, Milestone M6) |
| **Environment** | Client only |
| **Companion Conditions** | Always active on Vulkan GPUs exposing `HOST_VISIBLE \| HOST_COHERENT \| HOST_CACHED` memory (automatic runtime circuit breaker otherwise) |
| **Dependencies (`dependsOn`)** | [`render.staged_vertex_upload`](#renderstaged_vertex_upload), [`vulkan.direct_buffer_mapping`](Opt-RenderPearl-Vulkan-Backend#vulkandirect_buffer_mapping) |

### How Vanilla Behaves
`StagedVertexBuffer` accumulates vertices into a C-heap `ByteBufferBuilder`, then on `upload()` acquires a Write-Combined (`usage = 22`) Vulkan staging `GpuBuffer` and copies `1–4 MB/frame` from C-heap into staging via `MemoryUtil.memCopy` before `vkCmdCopyBuffer` transfers it to `DEVICE_LOCAL` VRAM. Additionally, `StagedVertexBuffer.GpuBufferPool.endFrame` immediately destroys every buffer left unused for even a single quiet frame, causing repeated `vmaCreateBuffer`/`vmaDestroyBuffer` churn.

### Why That Is Slow
Phase 1 JEP 520 profiling showed `StagedVertexBuffer.uploadDrawsToBuffers` still taking **`6.54%` self CPU** (`374.3 ms` / `1,900` calls) in `W2_entities`, `4.48%` (`290.6 ms`) in `W4_text_f3`, `4.46%` (`234.1 ms`) in `W1_draw`, and `3.70%` in `W4_gui_tooltip`—with `97–100%` of that time spent in pure `memCopy` bandwidth copying vertices twice.

### How IJWFPS Improves It
1. **Dedicated `HOST_CACHED` Direct Staging Pool (`usage = 23`):** Lazily allocates a pool requesting `COPY_SRC | HINT_CLIENT_STORAGE | MAP_WRITE | MAP_READ`, which selects VMA `HOST_VISIBLE | HOST_COHERENT | HOST_CACHED` memory (fast L1/L2 cached CPU writes *and* fast `decodeSortingPoints` translucent readbacks), starting at `512 KiB` and growing organically via high-water tracking.
2. **External Buffer Attachment on `ByteBufferBuilder`:** Before the first draw of a cycle, attaches the persistently mapped staging pointer directly to `StagedVertexBuffer`'s `ByteBufferBuilder` and aligns `writeOffset` to each draw's `vertexSize`. `BufferBuilder` writes vertices directly into Vulkan staging memory (`0` CPU `memCopy` bytes on upload!).
3. **Zero-Copy Upload + 2-Frame Pool Hysteresis:** `upload()` verifies single-slice alignment, writes any sorted indices into the staging tail, detaches `ByteBufferBuilder`, and triggers `vkCmdCopyBuffer` + scoped Sync2 barrier. `StagedVertexBufferPoolHysteresisMixin` retains up to `6` idle buffers across 1 quiet frame before releasing them on a 2nd consecutive idle frame.
4. **Exponential Interleave Backoff:** Interleaved multi-slice buffers (such as `Shared Buffer` in `W4_text_f3`) automatically back off exponentially (`240 → 3,600` frames) onto vanilla WC `usage = 22` without churning direct buffers.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d4_render/staged_direct_write/ByteBufferBuilderDirectWriteMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/staged_direct_write/ByteBufferBuilderDirectWriteMixin.java) (`@Inject(HEAD, cancellable=true)` on `resize`, `@Inject(HEAD)` on `close`)
  - [`src/main/java/com/ijwfps/mixin/d4_render/staged_direct_write/StagedVertexBufferPoolHysteresisMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/staged_direct_write/StagedVertexBufferPoolHysteresisMixin.java) (`@Overwrite endFrame`, `@Inject(HEAD)` on `close`)
  - [`src/main/java/com/ijwfps/mixin/d4_render/staged_direct_write/StagedVertexBufferDirectWriteMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/staged_direct_write/StagedVertexBufferDirectWriteMixin.java) (`<init>`, `getVertexBuilder`, `upload`, `endDraw`, `endFrame`, `close`)
- **Core Helpers & Bridges:** `StagedVertexUploadHelper`, [`src/main/java/com/ijwfps/bridge/render/IjwfpsDirectByteBufferAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/IjwfpsDirectByteBufferAccess.java), `IjwfpsBufferResultAccess`, `PersistentMappingHolder`.
- **Vanilla Parity & Safety Guards:**
  - **Runtime Circuit Breaker:** Verifies `holder.ijwfps$isHostCachedCoherent()` (`(flags & 14) == 14`). On non-Vulkan backends or GPUs lacking a coherent cached host heap, latches `ijwfps$directCircuitBroken = true`, logs once, and falls back permanently to [`render.staged_vertex_upload`](#renderstaged_vertex_upload).
  - **Safe Overflow Fallback (Never `realloc`/`free` Vulkan Pointer):** If a frame exceeds the attached staging buffer's capacity, `ByteBufferBuilderDirectWriteMixin` intercepts `resize()` at `HEAD`, restores `savedHeapPtr`, grows C-heap, copies written bytes `extPtr → heapPtr`, clears `directActive`, and cancels vanilla `resize`. `close()` always detaches before freeing C-heap.
  - **Strict SyncVal Detachment:** Detaches the external buffer in `upload()` before `vkCmdCopyBuffer`, on `upload()` fallback return, `endDraw()`, `endFrame()`, and `close()`.
- **Covering Tests:** [`src/test/java/com/ijwfps/M6FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M6FeaturesParityTest.java) (`rfc040VertexOffsetAlignmentMatchesVanillaRoundToward` — 1,000 `jqwik` tries; `rfc040BufferUsageBitmaskPreservesCopySrcAndAddsMapRead`), LunarG SyncVal (`0` hazards), FLIP 1.7 golden frames (`golden_w4_text` `0` diff pixels).

</details>

### Measured Impact
- **M6 Isolated LOO (`M6_GATE4_REPORT.md`, tuned v2 on top of 17-mod stack + M1–M5):**
  - **`W2_entities`:** **`473.69 → 553.42 FPS`** (**`+16.83%` `WIN_99`**, 95% KJ CI `[+13.01%, +20.90%]`, CoV `1.6% / 1.5%`, 1% low **`+13.9%`**).
  - **`W4_text_f3`:** `-1.72%` NOISE (`439.24 → 431.70 FPS`, exponential backoff keeps interleaved buffer on WC staging).
- **JFR Samples:** `StagedVertexBuffer.uploadDrawsToBuffers` dropped **`138 → 0`** samples in `W2_entities` and **`83 → 0`** samples in `W1_draw`.

---

## `render.frame_arena`

> **Quick Summary (Plain English):** Reuses temporary pose and matrix snapshot objects across each rendered frame using a self-shrinking slab pool instead of allocating thousands of short-lived `PoseStack$Pose` and `Matrix4f` objects every frame.

| Property | Value |
|---|---|
| **Feature ID** | `render.frame_arena` |
| **Domain / Risk Band** | `D4` (`d4`) · `R2` (V3 Foundation; extended in M1 for `RFC-004`) |
| **Environment** | Client only |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None *(depended on by [`ui.item_render_state_pool`](Opt-UI-HUD-Text-and-Fonts#uiitem_render_state_pool))* |

### How Vanilla Behaves
Every render submission in `SubmitNodeCollection` (`submitModel`, `submitItem`, `submitBlockModel`, `submitShadow`, `submitNameTag`, etc.) allocates a brand-new `PoseStack.Pose` (wrapping a fresh `Matrix4f` + `Matrix3f`) or `new Matrix4f(Matrix4fc)` snapshot that is immediately discarded at the end of `Minecraft.renderFrame`.

### Why That Is Slow
Per-frame pose and matrix snapshots were the **#1 JVM heap allocator** in the V3 profiling study (`16,904.5 MB` / `16.51 GiB` across Tour, `~11.2 GiB` in `SubmitNodeCollection` alone), driving frequent G1GC young pauses and frame-time spikes.

### How IJWFPS Improves It
`MinecraftRenderFrameArenaMixin` wraps `Minecraft.renderFrame` in `beginFrame()` / `try { ... } finally { endFrame(); }`, scoping `IjwfpsRenderFrameArena`'s three bounded Render-thread slabs:
- `poseSlab`: initial `128`, hard cap `4,096` (`SubmitNodeCollection` `Pose.copy()` redirects across 8 methods)
- `mat4Slab`: initial `128`, hard cap `4,096` (`new Matrix4f(Matrix4fc)` redirects across 5 methods)
- `itemStateSlab`: initial `64`, hard cap `512` (consumed by [`ui.item_render_state_pool`](Opt-UI-HUD-Text-and-Fonts#uiitem_render_state_pool))

Value-only `Matrix4f`/`Matrix3f` objects have zero outgoing object references (avoiding G1GC Old→Young card-table barriers), and oversized slabs automatically shrink back down after `300` consecutive frames below `25%` utilization.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d4_render/frame_arena/MinecraftRenderFrameArenaMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/frame_arena/MinecraftRenderFrameArenaMixin.java) (`@WrapMethod` on `Minecraft#renderFrame`)
  - [`src/main/java/com/ijwfps/mixin/d4_render/frame_arena/SubmitNodeCollectionFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/frame_arena/SubmitNodeCollectionFastMixin.java) (`@Redirect`s across 13 submit methods)
- **Core Helpers & Bridges:** [`src/main/java/com/ijwfps/core/render/IjwfpsRenderFrameArena.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/render/IjwfpsRenderFrameArena.java), [`src/main/java/com/ijwfps/core/collections/SafeListKeyMap.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/collections/SafeListKeyMap.java), [`src/main/java/com/ijwfps/bridge/render/TrackingItemStatePoolAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/TrackingItemStatePoolAccess.java).
- **Vanilla Parity & Safety Guards:**
  - Strictly checks `Thread.currentThread() == renderThread && inFrame && cursor < MAX_CAP`, falling back immediately to vanilla heap allocations off-thread, outside `renderFrame`, or above the slab cap.
  - `try/finally` guarantees `endFrame()` resets every acquired `TrackingItemStackRenderState` (releasing all model/quad references so nothing leaks into Old-gen).
- **Covering Tests:** [`src/test/java/com/ijwfps/M3ArenasAndPoolsTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M3ArenasAndPoolsTest.java) (`poseAndMatrixArenaReusesWithinFrameAndFallsBackOffThreadAndAtCap`), [`src/test/java/com/ijwfps/M1FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M1FeaturesParityTest.java).

</details>

### Measured Impact
- **Jointly Measured (V3/V4 Client Baseline):** Targeted `~11.2 GiB` of `SubmitNodeCollection` allocation churn diagnosed in `V3_PERFORMANCE_REPORT.md`; its downstream M1 extension [`ui.item_render_state_pool`](Opt-UI-HUD-Text-and-Fonts#uiitem_render_state_pool) (`RFC-004`) independently cut `W4_gui_tooltip` render allocations by **`-8.8%`** (`321.7 → 293.3 MiB/s`).

---

## `render.feature_group_prepare`

> **Quick Summary (Plain English):** Fixes a quadratic `O(N²)` loop in `RenderTypeFeatureRenderer.prepareGroup` that re-scanned every previously prepared draw group each time a new group was added.

| Property | Value |
|---|---|
| **Feature ID** | `render.feature_group_prepare` |
| **Domain / Risk Band** | `D4` (`d4`) · `R1` (V2/V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
Each time `RenderTypeFeatureRenderer.prepareGroup(...)` appends `this.currentGroup` to `this.groups`, vanilla loops over **all** groups in `this.groups` from index `0` to `size - 1`, calling `context.stagedVertexBuffer().requestIndexCount(draw)` repeatedly on groups that were already requested earlier in the same frame.

### Why That Is Slow
Re-iterating all prior groups makes index-buffer reservation `O(N²)` in the number of groups per feature renderer and allocates an `ArrayList$Itr` on every `prepareGroup` call.

### How IJWFPS Improves It
Redirects the outer `this.groups.iterator()` call to a per-renderer `SingleItemIterator` (`<= 24` bytes, verified via JOL) yielding only `groups.get(size - 1)`—the newly appended group—reducing the loop to `O(1)` per group with zero iterator allocation.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d4_render/feature_group_prepare/RenderTypeFeatureRendererMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/feature_group_prepare/RenderTypeFeatureRendererMixin.java) (`@Redirect` on `List;iterator()`)
- **Core Helpers:** [`src/main/java/com/ijwfps/core/collections/SingleItemIterator.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/collections/SingleItemIterator.java)
- **Vanilla Parity & Safety Guards:**
  - `requestIndexCount(draw)` is strictly idempotent (tracks max index count); every group is still requested once when added.
  - `SingleItemIterator.next()` immediately nulls `this.item` so no `Group` reference is retained across frames; falls back to `groups.iterator()` if `groups.isEmpty()`.
- **Covering Tests:** [`src/test/java/com/ijwfps/CoreObjectLayoutTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/CoreObjectLayoutTest.java) (`SingleItemIterator <= 24 B`), [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java).

</details>

### Measured Impact
- **Jointly Measured (V3/V4 Client Baseline):** Contributes cleanly across `W1_draw`, `W2_entities`, `W4_gui_tooltip`, and `W4_text_f3` with zero overhead or allocation.

---

## `render.weather_column_cache`

> **Quick Summary (Plain English):** Caches rain and snow column heights, biomes, and lighting in compact primitive arrays instead of recalculating hundreds of world lookups and allocating native memory on every single frame during storms.

| Property | Value |
|---|---|
| **Feature ID** | `render.weather_column_cache` |
| **Domain / Risk Band** | `D4` (`d4`) · `R2` (**`RFC-005`**, Milestone M1) |
| **Environment** | Client only |
| **Companion Conditions** | Always active (full live parity with `MoreCulling.CONFIG.rainCulling` and `Sodium Extra` weather toggles) |
| **Dependencies (`dependsOn`)** | [`render.direct_buffer_access`](#renderdirect_buffer_access), [`particle.light_cache`](Opt-Entities-and-Particles#particlelight_cache) |

### How Vanilla Behaves
During rain or snow, `WeatherEffectRenderer.extractRenderState` scans `(2r + 1)²` columns (`441` columns at default radius `10`) on every rendered frame—calling `level.getHeight(...)`, `level.getPrecipitationAt(pos)` (3D biome query), `LightCoordsUtil.getLightCoords(...)`, and allocating `new ColumnInstance(...)` records. When MoreCulling is installed, it adds a second `getHeight`, `new AABB`, and `new Object[2]` per column. Then `prepare()` allocates and frees a fresh off-heap `ByteBufferBuilder` (`malloc` + `free`) every single frame.

### Why That Is Slow
Phase 1 profiling measured `WeatherEffectRenderer.extractRenderState` + `createRainColumnInstance` at **`10.28%` self CPU** (`280.9 ms` / `2,985` calls/3s) + `236.6 MiB/trial` in `W3_particles_active` and **`11.85%` self (`15.16%` inclusive)** + `303.6 MiB/trial` in `W13_anim_audio`.

### How IJWFPS Improves It
1. **L1-Resident SoA Column Grid (`WeatherColumnCache`):** Caches static per-column geometry, heightmap `y0/y1`, light coords, and deterministic RNG offsets in flat primitive arrays (up to `radius = 15` / `961` cells), keyed by `(level, camBlockX/Y/Z, radius, ClientLevelLightEpoch)`. Rebuilds reuse cached `LevelChunk` pointers (`2–4` chunk lookups instead of `441+`).
2. **Zero-Alloc Extraction & MoreCulling Parity:** On cache hits (`>99%` of frames), computes only time-varying rain/snow UV offsets into primitive arrays on `WeatherRenderState` (`0` `ColumnInstance` allocations). When `MoreCulling.CONFIG.rainCulling` is active (read via cached `MethodHandle`s), tests each column with zero-alloc `FrustumFastAccess.ijwfps$isBoxVisible(...)`.
3. **Persistent Off-Heap Vertex Staging:** Writes 28-byte `PARTICLE` quads straight into a reusable `MemoryUtil.memAlloc` `ByteBuffer` (freed on `WeatherEffectRenderer.close()`) via `DirectVertexFormats.putParticleVertex`, eliminating per-frame `malloc`/`free` and `BufferBuilder` overhead.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d4_render/weather_column_cache/WeatherEffectRendererCacheMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/weather_column_cache/WeatherEffectRendererCacheMixin.java) (`extractRenderState`, `prepare`, `render` `List.size()` redirect, `close`)
  - [`src/main/java/com/ijwfps/mixin/d4_render/weather_column_cache/WeatherRenderStateFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/weather_column_cache/WeatherRenderStateFastMixin.java) (`WeatherRenderStateFastAccess` + `reset`)
- **Core Helpers & Bridges:** [`src/main/java/com/ijwfps/core/render/WeatherColumnCache.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/render/WeatherColumnCache.java), `DirectVertexFormats`, `RenderThreadStack`, [`src/main/java/com/ijwfps/bridge/render/WeatherRenderStateFastAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/WeatherRenderStateFastAccess.java), `FrustumFastAccess`, `ClientLevelLightEpoch`.
- **Vanilla Parity & Safety Guards:**
  - Invalidates immediately on any `ClientLevelLightEpoch` bump (block/heightmap change, light update, chunk load/unload), level switch, camera block step, or `weatherRadius` change.
  - Falls back cleanly to vanilla for `radius < 0 || radius > 15`, non-epoch levels, or invalid vertex format layouts.
  - Never cancels `WeatherEffectRenderer.render()` at `HEAD` (only redirects `List.size()`), preserving **Sodium Extra**'s rain/snow detail toggle cleanly.
- **Covering Tests:** [`src/test/java/com/ijwfps/M1FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M1FeaturesParityTest.java) (`rfc005WeatherColumnMathBitExactToVanilla` — 300 `jqwik` tries).

</details>

### Measured Impact
- **M1 Isolated LOO (`M1_GATE4_REPORT.md`, `W3_particles_active`):** **`1,627.8 → 1,874.2 FPS` (`+15.1%` isolated FPS)**, **`12×` reduction in weather CPU**, `100%` MoreCulling rain-culling parity.
- **M1 Gate 4 (`n = 5`, `STACK_350 → STACK_V4`):** Contributed to `W3_particles_active` **`+28.36%`** (`1,476.08 → 1,894.76 FPS`, `WIN_99`) and `W13_anim_audio` **`+18.91%`** (`1,584.72 → 1,884.37 FPS`, `WIN_99`).

---

## `render.vanilla_chunk_draw`

> **Quick Summary (Plain English):** Eliminates per-section slice allocations, enum-array cloning, and hash-map grouping overhead in vanilla chunk rendering when Sodium is not installed.

| Property | Value |
|---|---|
| **Feature ID** | `render.vanilla_chunk_draw` |
| **Domain / Risk Band** | `D4` (`d4`) · `R2` (V2/V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Auto-disabled when `sodium` is installed (`conflictsWith: ["sodium"]`) |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
In `LevelRenderer.prepareChunkRenders` / `extractSectionDrawGroups`, vanilla clones `ChunkSectionLayer.values()` repeatedly, allocates an `Int2ObjectOpenHashMap<ChunkDrawGroup>` keyed by a lossy 32-bit `combinedHash`, calls `getRenderSectionSlice(sectionMesh, layer)` on **every** section × layer even when `draw == null` (allocating `RenderSectionBufferSlice` and querying both vertex and index maps), and regrows `sectionInfos` from capacity `10`.

### Why That Is Slow
In vanilla-renderer profiling (`V3_PERFORMANCE_REPORT.md`), `extractSectionDrawGroups` generated heavy allocation pressure from per-section/layer `RenderSectionBufferSlice` records, enum clones, map allocations, and redundant index-buffer lookups.

### How IJWFPS Improves It
Caches `ChunkSectionLayer.values()` statically, pre-sizes `sectionInfos` from the previous frame's high-water mark, exposes `O(1)` ordinal-indexed uber-buffer arrays on `SectionRenderDispatcher`, checks `hasRenderableLayers()` and `draw == null` before touching GPU maps, skips index-buffer lookups when `!draw.hasCustomIndexBuffer()`, and matches `ChunkDrawGroup`s by exact buffer/index-type identity with zero `RenderSectionBufferSlice` or `Int2ObjectOpenHashMap` allocations.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d4_render/vanilla_chunk_draw/SectionRenderDispatcherMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/vanilla_chunk_draw/SectionRenderDispatcherMixin.java) (`SectionRenderDispatcherAccess` ordinal cache)
  - [`src/main/java/com/ijwfps/mixin/d4_render/vanilla_chunk_draw/LevelRendererChunkDrawMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/vanilla_chunk_draw/LevelRendererChunkDrawMixin.java) (`@Redirect`s + `@Overwrite extractSectionDrawGroups`)
- **Bridges:** [`src/main/java/com/ijwfps/bridge/render/SectionRenderDispatcherAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/SectionRenderDispatcherAccess.java)
- **Vanilla Parity & Safety Guards:**
  - Automatically disabled when Sodium is installed (`conflictsWith("sodium")`).
  - Preserves `dispatcher.lock()`/`unlock()` in `try/finally`, clears scratch group references in `finally` to prevent retention across frames, preserves exact `sortTranslucent` sequential batching, and eliminates vanilla's potential 32-bit `combinedHash` collision.
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java).

</details>

### Measured Impact
- **Jointly Measured (True Vanilla-Only Matrix):** Active when running without Sodium (`V4_RELEASE_REPORT.md` `v4_release_vanilla_only`: `W1_draw` `476.8 → 605.0 FPS`, `W2_entities` `213.6 → 330.4 FPS`, `W4_text_f3` `167.5 → 358.2 FPS`, `5/5` tracks PASS).

---

## `render.vanilla_vertex_math`

> **Quick Summary (Plain English):** Removes temporary `Vector3f` and `Vector2f` allocations from vanilla `VertexConsumer` matrix transforms and baked-quad submission when Sodium is not installed.

| Property | Value |
|---|---|
| **Feature ID** | `render.vanilla_vertex_math` |
| **Domain / Risk Band** | `D4` (`d4`) · `R2` (V2/V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Auto-disabled when `sodium` is installed (`conflictsWith: ["sodium"]`) |
| **Dependencies (`dependsOn`)** | None *(depended on by [`entity.vanilla_model_part_compile`](Opt-Entities-and-Particles#entityvanilla_model_part_compile))* |

### How Vanilla Behaves
Vanilla `VertexConsumer` default methods allocate `new Vector3f()` in `addVertex(Matrix4fc, ...)` and `setNormal(PoseStack.Pose, ...)`, `new Vector2f()` in `addVertexWith2DPose(Matrix3x2fc, ...)`, and **5** `new Vector3f()` objects (1 normal + 4 positions) inside every `putBakedQuad` call.

### Why That Is Slow
Across megamorphic `VertexConsumer` call sites where HotSpot escape analysis fails, allocating `1–5` temporary vectors per vertex or quad produces heavy young-generation GC pressure in vanilla-renderer mode.

### How IJWFPS Improves It
Computes 3D affine position, 2D pose, and normal transforms directly in scalar float locals via `org.joml.Math.fma` and `org.joml.Math.invsqrt` (skipping normalization when `PoseStack.Pose.trustedNormals` is true), and reuses a `ThreadLocal<BakedQuadScratch>` holding two scratch `Vector3f` instances inside `putBakedQuad`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d4_render/vanilla_vertex_math/PoseStackPoseAccessor.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/vanilla_vertex_math/PoseStackPoseAccessor.java)
  - [`src/main/java/com/ijwfps/mixin/d4_render/vanilla_vertex_math/VertexConsumerMatrixFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/vanilla_vertex_math/VertexConsumerMatrixFastMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d4_render/vanilla_vertex_math/VertexConsumerPutBakedQuadMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/vanilla_vertex_math/VertexConsumerPutBakedQuadMixin.java)
- **Core Helpers:** [`src/main/java/com/ijwfps/core/render/BakedQuadScratch.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/render/BakedQuadScratch.java)
- **Vanilla Parity & Safety Guards:**
  - Automatically disabled when Sodium is installed (`conflictsWith("sodium")`).
  - `BakedQuadScratch` is `ThreadLocal` so multi-threaded callers never race.
  - Float-bit-exact (`Float.floatToRawIntBits`) against JOML `mulPosition`, `transformPosition`, and `PoseStack.Pose.transformNormal`.
- **Covering Tests:** [`src/test/java/com/ijwfps/VertexConsumerMathParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/VertexConsumerMathParityTest.java) (`scalarVertexTransformsMatchJomlAndPoseStack` — 200 randomized poses).

</details>

### Measured Impact
- **Jointly Measured (True Vanilla-Only Matrix):** Active in vanilla-renderer mode (`V4_RELEASE_REPORT.md` `v4_release_vanilla_only`: `W1_draw` `476.8 → 605.0 FPS`, `W2_entities` `213.6 → 330.4 FPS`, `W4_text_f3` `167.5 → 358.2 FPS`).

---

## `render.vanilla_buffer_builder`

> **Quick Summary (Plain English):** Shrinks `BufferBuilder`'s hot vertex-writing methods so the JVM can inline them, and adds bulk 36-byte entity vertex reservation for vanilla mode when Sodium and Iris are not installed.

| Property | Value |
|---|---|
| **Feature ID** | `render.vanilla_buffer_builder` |
| **Domain / Risk Band** | `D4` (`d4`) · `R2` (V2/V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Auto-disabled when `sodium` or `iris` is installed (`conflictsWith: ["sodium", "iris"]`) |
| **Dependencies (`dependsOn`)** | None *(depended on by [`entity.vanilla_model_part_compile`](Opt-Entities-and-Particles#entityvanilla_model_part_compile))* |

### How Vanilla Behaves
`BufferBuilder.endLastVertex()` embeds an inline `IntStream` diagnostic string builder that bloats bytecode past HotSpot C2's inlining threshold on every `beginVertex()` call. `addVertex` (11-argument overload) checks `blockFormat` before `entityFormat` and routes fields through separate helpers, and no batch-reservation method exists for vanilla entity cubes.

### Why That Is Slow
Failed C2 inlining on `endLastVertex()`/`beginVertex()` and per-vertex reserve overhead slow down entity and block vertex emission in vanilla-renderer mode.

### How IJWFPS Improves It
Outlines the cold `IntStream` error formatter and `LINES` duplication into a separate slow method so `endLastVertex()` and `beginVertex()` inline cleanly, prioritizes `entityFormat` with direct native little-endian `MemoryUtil` writes, and implements `BufferBuilderBatchWriter.ijwfps$reserveEntityBatch(int)` for [`entity.vanilla_model_part_compile`](Opt-Entities-and-Particles#entityvanilla_model_part_compile).

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d4_render/vanilla_buffer_builder/BufferBuilderFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d4_render/vanilla_buffer_builder/BufferBuilderFastMixin.java) (`@Overwrite endLastVertex`, `beginVertex`, 11-arg `addVertex`, plus `ijwfps$reserveEntityBatch`)
- **Bridges:** [`src/main/java/com/ijwfps/bridge/render/BufferBuilderBatchWriter.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/BufferBuilderBatchWriter.java)
- **Vanilla Parity & Safety Guards:**
  - Automatically disabled when Sodium or Iris is installed (`conflictsWith("sodium", "iris")`).
  - Fixes a subtle vanilla bitmask bug in the cold missing-element exception path (`(elementsToFill & (1 << idx)) != 0`) while preserving exact `IllegalStateException` behavior.
  - `ijwfps$reserveEntityBatch` validates `building`, `entityFormat`, `vertexSize == 36`, `elementsToFill == 0`, non-`LINES`, and vertex cap before returning a non-zero address.
- **Covering Tests:** [`src/test/java/com/ijwfps/VertexConsumerMathParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/VertexConsumerMathParityTest.java) (`entityBatchBinaryLayoutMatchesVanillaBufferBuilder`).

</details>

### Measured Impact
- **Jointly Measured (True Vanilla-Only Matrix):** Active when running without Sodium/Iris (`V4_RELEASE_REPORT.md` `v4_release_vanilla_only`: `W2_entities` `213.6 → 330.4 FPS`, `W1_draw` `476.8 → 605.0 FPS`).
