# RenderPearl / Vulkan Backend (Domain D3)

Domain **D3** optimizes Minecraft's low-level **RenderPearl** GPU backend—eliminating redundant Vulkan state binds, repeated `VkFramebuffer` and `VkDescriptorSet` object churn, over-broad `ALL_COMMANDS` pipeline stalls, extra swapchain blit command buffers, and non-debug driver crash checkpoints.

Every Vulkan-level optimization in D3 is validated under LunarG Vulkan **SyncVal** (`syncval_full_validation=true`, `0` errors / `0` sync hazards) and `2×` live `F3 + T` resource reloads with deterministic post-`waitIdle()` native memory teardown.

## Features on This Page (`8` Features · `15` Client Mixins)

| Feature ID | Risk | Era / RFC | Active on 17-Mod Stack | Summary |
|---|---|---|---|---|
| [`vulkan.checkpoints`](#vulkancheckpoints) | `R2` | V3 Foundation | Active | Skips AMD/NVIDIA GPU diagnostic crash checkpoints when Vulkan validation layers are off |
| [`vulkan.frontend_pass`](#vulkanfrontend_pass) | `R2` | V2/V3 Foundation | Active | Deduplicates `FrontendRenderPass` pipeline binds, uniform writes, and `TextureViewAndSampler` allocations |
| [`vulkan.direct_buffer_mapping`](#vulkandirect_buffer_mapping) | `R3` | V2/V3 + M6 | Active | Persistently maps VMA host-visible `Direct` buffers and caches up to 16 `VkBufferView`s per buffer |
| [`vulkan.encoder_state`](#vulkanencoder_state) | `R3` | V2/V3 Foundation | Active | Caches `VkFramebuffer`s with lock-free view invalidation plus encoder-owned off-heap descriptor scratch & cache |
| [`vulkan.render_pass`](#vulkanrender_pass) | `R3` | V2/V3 Foundation | Active | Shadowed state deduplication, zero-`MemoryStack` Vulkan commands, and per-submit descriptor set caching |
| [`vulkan.scoped_barriers`](#vulkanscoped_barriers) | `R3` | V2/V3 Foundation | Active | Replaces blanket `ALL_COMMANDS` Sync2 barriers with 4 spec-compliant producer→consumer barrier profiles |
| [`vulkan.surface_blit`](#vulkansurface_blit) | `R3` | V3 Foundation | Active | Records final swapchain/D3D12 present blit on the primary command buffer with `BLIT_BIT_KHR` acquire overlap |
| [`vulkan.vanilla_chunk_gpu_data`](#vulkanvanilla_chunk_gpu_data) | `R2` | V2/V3 Foundation | Auto-disabled (`conflictsWith: sodium`) | Direct little-endian writes for `ChunkSectionInfo` / `IndexedDraw` and open-hash `UberGpuBuffer` map |

---

## `vulkan.checkpoints`

> **Quick Summary (Plain English):** Stops Minecraft's Vulkan renderer from enabling GPU crash-diagnostic extensions and injecting dozens of driver checkpoint markers every frame when debug validation layers are turned off.

| Property | Value |
|---|---|
| **Feature ID** | `vulkan.checkpoints` |
| **Domain / Risk Band** | `D3` (`d3`) · `R2` (V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Always active (automatically preserves checkpoints when validation layers are enabled) |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
`VulkanBackend.createDevice` unconditionally iterates `VulkanFeatureSets.optionalFeatureSets()`. If the GPU driver advertises `VK_AMD_buffer_marker` or `VK_NV_device_diagnostic_checkpoints`, RenderPearl enables the extension and instantiates `AmdCheckpointExtension` or `NvidiaCheckpointExtension` even when `debugOptions.useValidationLayers()` is `false`. `VulkanCommandEncoder` then calls `recordCheckpoint(...)` twice per render pass (`BEGIN_RENDER_PASS` / `END_RENDER_PASS`), allocating `Checkpoint` records and issuing driver markers that are only ever inspected if a 6-second GPU hang timeout occurs.

### Why That Is Slow
Enabling diagnostic checkpoint extensions puts GPU drivers onto crash-tracking instrumentation paths and emits `16–26+` driver marker commands (`vkCmdSetCheckpointNV` / `vkCmdWriteBufferMarker2AMD`) plus per-pass `Checkpoint` label allocations every single frame.

### How IJWFPS Improves It
Records `debugOptions.useValidationLayers()` at the entry of `VulkanBackend.createDevice`. When validation layers are disabled, filters `AMD_BUFFER_MARKER_FEATURESET` and `NV_DIAGNOSTIC_CHECKPOINT_FEATURESET` out of `VulkanFeatureSets.optionalFeatureSets()` *before* `vkCreateDevice`, so RenderPearl leaves `checkpointExtension = NoopCheckpointExtension.INSTANCE` and the Vulkan driver never activates checkpoint instrumentation.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d3_vulkan/checkpoints/VulkanBackendCheckpointMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d3_vulkan/checkpoints/VulkanBackendCheckpointMixin.java) (`@Inject(HEAD)` + `@Redirect` on `VulkanFeatureSets.optionalFeatureSets()` inside `VulkanBackend#createDevice`)
- **Vanilla Parity & Safety Guards:**
  - Zero visual or gameplay effect—checkpoints exist solely for post-mortem hang dumps.
  - Whenever `debugOptions.useValidationLayers()` is `true`, the filter is bypassed so full driver diagnostics remain intact.
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java).

</details>

### Measured Impact
- **Jointly Measured (V3/V4 D3 Client Baseline):** Not isolated via a standalone V4 LOO ablation. Together with the D3/D4 foundation, eliminated all pure Vulkan methods `>= 1.0%` CPU in Phase 1 `STACK_350` profiling and contributed to full-stack V4 `W1_draw` (`746.8 → 1,091.3 FPS`, `+46.1%`) and `W2_entities` (`321.6 → 515.8 FPS`, `+60.4%`).

---

## `vulkan.frontend_pass`

> **Quick Summary (Plain English):** Skips redundant graphics pipeline rebinds and identical uniform/texture updates inside each render pass, avoiding unnecessary backend state clears and per-draw wrapper allocations.

| Property | Value |
|---|---|
| **Feature ID** | `vulkan.frontend_pass` |
| **Domain / Risk Band** | `D3` (`d3`) · `R2` (V2/V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
In `FrontendRenderPass.setPipeline`, vanilla unconditionally reassigns `this.boundPipeline`, forwards to `this.backend.setPipeline(...)` even when the exact same `FrontendRenderPipeline` is already bound, and runs `this.uniforms.forEach(this::setUniform)`—allocating a capturing `BiConsumer` lambda and re-mutating `this.uniforms` on every entry. In `setUniform(String, GpuTextureView, GpuSampler)`, vanilla always allocates `new TextureViewAndSampler(textureView, sampler)` and forwards to the backend even when the bound texture view and sampler did not change.

### Why That Is Slow
Redundant pipeline binds dirty downstream backend descriptors; `forEach(this::setUniform)` allocates closures and doubles `HashMap` probes; and `new TextureViewAndSampler(...)` churns short-lived wrapper objects on repeated texture binds across draws within a pass.

### How IJWFPS Improves It
1. **Identity Pipeline Short-Circuit:** After performing vanilla's subpass validation and setting `constantsPushed = false`, `setPipeline` returns immediately if `frontendPipeline == this.boundPipeline`. On genuine pipeline changes, it iterates `this.uniforms.entrySet()` directly without allocating a lambda or re-inserting into `this.uniforms`.
2. **Zero-Alloc Texture/Sampler Deduplication:** `setUniform(name, view, sampler)` checks the existing map entry first; if `prev.view() == textureView && prev.sampler() == sampler`, it returns immediately with zero heap allocation.
3. **Value Deduplication:** `setUniform(name, Object)` captures the previous value in a single `put`/`remove` and skips backend forwarding when unchanged (`prev == value || Objects.equals(prev, value)`).

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d3_vulkan/frontend_pass/FrontendRenderPassMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d3_vulkan/frontend_pass/FrontendRenderPassMixin.java) (`@Overwrite` on `setPipeline`, `setUniform(String, GpuTextureView, GpuSampler)`, and `setUniform(String, Object)`)
- **Vanilla Parity & Safety Guards:**
  - Preserves every vanilla validation exception (`IllegalArgumentException` for incompatible subpass, attachment bound as sampler, or mismatched null view/sampler; `IllegalStateException` for subpass index mismatch).
  - Always resets `constantsPushed = false` even on same-pipeline early returns.
  - Render-thread confined to the lifetime of each `FrontendRenderPass`.
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java).

</details>

### Measured Impact
- **Jointly Measured (V3/V4 D3 Client Baseline):** Contributed jointly to reducing all pure Vulkan frontend/backend methods below `1.0%` CPU in `STACK_350` and to full-stack V4 `W1_draw` (`+46.1%`), `W2_entities` (`+60.4%`), and `W4_gui_tooltip` (`+47.8%`).

---

## `vulkan.direct_buffer_mapping`

> **Quick Summary (Plain English):** Keeps host-visible Vulkan buffers permanently mapped in memory instead of mapping and unmapping them on every frame, and caches reusable Vulkan buffer views right on the buffer.

| Property | Value |
|---|---|
| **Feature ID** | `vulkan.direct_buffer_mapping` |
| **Domain / Risk Band** | `D3` (`d3`) · `R3` (V2/V3 Foundation; extended in M6 for `RFC-040`) |
| **Environment** | Client only |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None *(depended on by [`vulkan.render_pass`](#vulkanrender_pass), [`render.staged_vertex_upload`](Opt-Core-Rendering-and-Staging#renderstaged_vertex_upload), and [`render.staged_direct_write`](Opt-Core-Rendering-and-Staging#renderstaged_direct_write))* |

### How Vanilla Behaves
Every `VulkanGpuBuffer.Direct.map(...)` call pushes a `MemoryStack`, calls `Vma.vmaMapMemory(...)`, allocates an anonymous unmap `Runnable` capturing `Direct.this`, and calls `Vma.vmaUnmapMemory(...)` when the `MappedView` closes. Additionally, `VulkanGpuBuffer.Direct` holds no `VkBufferView` cache, so every texel-buffer descriptor update in `VulkanRenderPass.pushDescriptors` creates a brand-new `VkBufferView` and queues it for destruction.

### Why That Is Slow
Repeated `vmaMapMemory`/`vmaUnmapMemory` transitions acquire VMA's internal synchronization and cross native boundaries every frame on dynamic uniform and staging buffers, while per-draw `vkCreateBufferView`/`vkDestroyBufferView` churns Vulkan driver objects on texel buffers.

### How IJWFPS Improves It
1. **Persistent VMA Mapping:** Calls `Vma.vmaMapMemory` once per host-visible `Direct` buffer and caches the native address in `volatile long ijwfps$persistentPtr`. Subsequent `map(...)` calls slice `MemoryUtil.memByteBuffer(basePtr + offset, length)` paired with a lightweight idempotent `PersistentUnmapRunnable` that only decrements `mappingRefCount`.
2. **Direct Pointer & Memory-Property Bridge:** Exposes raw `ijwfps$ensurePersistentAddress()` (allowing D4 staging features to write directly without `MappedView`/`ByteBuffer` wrappers) and tri-state cached `ijwfps$isHostCachedCoherent()` checking VMA flags `(HOST_VISIBLE | HOST_COHERENT | HOST_CACHED)` for [`render.staged_direct_write`](Opt-Core-Rendering-and-Staging#renderstaged_direct_write).
3. **Bounded `BufferViewCache`:** Stores up to `16` persistent `VkBufferView` handles per buffer in compact parallel primitive arrays (`offsets[]`, `ranges[]`, `formats[]`, `views[]`), falling back to per-submit transient views if full.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d3_vulkan/direct_buffer_mapping/VulkanGpuBufferDirectMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d3_vulkan/direct_buffer_mapping/VulkanGpuBufferDirectMixin.java) (`@Overwrite close`, `@Overwrite map`, `@Inject(HEAD)` on `destroy`)
- **Core Helpers:**
  - [`src/main/java/com/ijwfps/core/vulkan/BufferViewCache.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/vulkan/BufferViewCache.java)
  - [`src/main/java/com/ijwfps/core/vulkan/PersistentUnmapRunnable.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/vulkan/PersistentUnmapRunnable.java)
- **Bridges:**
  - [`src/main/java/com/ijwfps/bridge/vulkan/BufferViewCacheHolder.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/vulkan/BufferViewCacheHolder.java)
  - [`src/main/java/com/ijwfps/bridge/vulkan/PersistentMappingHolder.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/vulkan/PersistentMappingHolder.java)
  - [`src/main/java/com/ijwfps/bridge/vulkan/PersistentMappingTarget.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/vulkan/PersistentMappingTarget.java)
- **Vanilla Parity & Safety Guards:**
  - `synchronized (this)` atomically coordinates `closed`, `mappingRefCount`, `vmaMapMemory`, and `vmaUnmapMemory`; `close()` still throws vanilla's `IllegalStateException("Attempt to close a mapped buffer")` if `mappingRefCount != 0`.
  - `destroy()` (invoked by RenderPearl's `DestructionQueue` only after GPU fence completion) destroys all cached `VkBufferView`s and unmaps VMA memory exactly once before `vmaDestroyBuffer`.
  - `ijwfps$isHostCachedCoherent()` catches `Throwable` and latches `-1` so unsupported GPUs/drivers cleanly disable direct cached staging.
- **Covering Tests:** [`src/test/java/com/ijwfps/DescriptorCacheTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/DescriptorCacheTest.java) (`persistentBufferViewCacheIsBoundedAtSixteenEntries`).

</details>

### Measured Impact
- **Jointly Measured + Enabling Foundation:** Measured jointly in the D3/D4 client baseline and serves as the zero-copy native pointer foundation for [`render.staged_vertex_upload`](Opt-Core-Rendering-and-Staging#renderstaged_vertex_upload) and [`render.staged_direct_write`](Opt-Core-Rendering-and-Staging#renderstaged_direct_write) (`RFC-040`, isolated `+16.83%` `WIN_99` on `W2_entities`).

---

## `vulkan.encoder_state`

> **Quick Summary (Plain English):** Caches reusable Vulkan framebuffers across frames (automatically evicting them when textures resize or reload), and attaches reusable off-heap native struct scratch and per-submit descriptor caches to the command encoder.

| Property | Value |
|---|---|
| **Feature ID** | `vulkan.encoder_state` |
| **Domain / Risk Band** | `D3` (`d3`) · `R3` (V2/V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None *(depended on by [`vulkan.render_pass`](#vulkanrender_pass) and [`vulkan.scoped_barriers`](#vulkanscoped_barriers))* |

### How Vanilla Behaves
Every `VulkanCommandEncoder.createRenderPass` calls `vkCreateFramebuffer` to allocate a new `VkFramebuffer` object and immediately passes a destruction lambda to `queueForDestroy(...)`—creating and destroying `8–16+` Vulkan framebuffers every single frame. The encoder also holds no reusable off-heap struct scratch or per-submit descriptor set cache, forcing repeated `MemoryStack.stackPush()`/`calloc` allocations across barriers, copies, and descriptor writes.

### Why That Is Slow
At `1,000+` FPS, `8–16+` render passes per frame translate to `8,000–16,000+` `vkCreateFramebuffer`/`vkDestroyFramebuffer` driver calls and deferred-destroy lambda allocations every second, plus continuous `MemoryStack` struct initialization overhead.

### How IJWFPS Improves It
1. **Zero-Alloc `FramebufferCache`:** An open-addressed hash table (capped at `512` entries with LRU eviction) keyed by `(renderPass, width, height, layers, attachment VkImageView[])`. Cache hits read directly from `VkFramebufferCreateInfo.pAttachments()` with zero heap allocation, and a reverse index (`Long2ObjectOpenHashMap<ObjectArrayList<Entry>>`) invalidates all framebuffers referencing a closed texture view in `O(k)`.
2. **Lock-Free-Read `FramebufferInvalidationBus`:** When `VulkanGpuTextureView.close()` runs, it publishes its `VkImageView` handle into a 256-slot sequence ring buffer. Before framebuffer lookup, `FramebufferCache.syncInvalidations()` performs a single volatile read on the fast path and drains any closed views (or safely defers-clears all entries if the ring wrapped).
3. **Encoder-Owned `DescriptorScratch` & `FrameDescriptorCache`:** Holds pre-allocated off-heap LWJGL structs (`VkWriteDescriptorSet`, `VkDescriptorBufferInfo`, `VkDescriptorImageInfo`, `VkViewport`, `VkRect2D`, `VkMemoryBarrier2`, `VkDependencyInfo`, `VkBufferCopy`) and per-submit descriptor set / transient view tables (`max 4,096` sets, `max 1,024` transient views), plus a coalesced staged-copy helper (`ijwfps$copyStagedBuffers`).

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d3_vulkan/encoder_state/VulkanCommandEncoderMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d3_vulkan/encoder_state/VulkanCommandEncoderMixin.java) (`createRenderPass` `@Inject` + `@Redirect`s, `submit` `@Inject(HEAD)`, `destroy` `@Inject` after `VulkanQueue;waitIdle()V`)
  - [`src/main/java/com/ijwfps/mixin/d3_vulkan/encoder_state/VulkanGpuTextureViewMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d3_vulkan/encoder_state/VulkanGpuTextureViewMixin.java) (`@Inject(HEAD)` on `close`)
- **Core Helpers:**
  - [`src/main/java/com/ijwfps/core/vulkan/FramebufferCache.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/vulkan/FramebufferCache.java)
  - [`src/main/java/com/ijwfps/core/vulkan/FramebufferInvalidationBus.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/vulkan/FramebufferInvalidationBus.java)
  - [`src/main/java/com/ijwfps/core/vulkan/DescriptorScratch.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/vulkan/DescriptorScratch.java)
  - [`src/main/java/com/ijwfps/core/vulkan/FrameDescriptorCache.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/vulkan/FrameDescriptorCache.java)
- **Bridges:**
  - [`src/main/java/com/ijwfps/bridge/vulkan/VulkanEncoderAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/vulkan/VulkanEncoderAccess.java)
- **Vanilla Parity & Safety Guards:**
  - Stale framebuffers referencing closed `VkImageView`s are evicted via `queueForDestroy` before any `vkCreateFramebuffer` lookup (preventing use-after-destroy hazards across window resizes and `F3 + T` reloads).
  - `ijwfps$skipNextFramebufferDestroy` is reset at both `HEAD` and `RETURN` of `createRenderPass` so exceptions never suppress unrelated destruction hooks.
  - Deterministic post-`VulkanQueue.waitIdle()` teardown immediately destroys all cached framebuffers and transient buffer views and frees `DescriptorScratch` native memory (`0` native/handle leaks).
- **Covering Tests:** [`src/test/java/com/ijwfps/FramebufferCacheTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/FramebufferCacheTest.java) (4 tests incl. multi-threaded publish/drain stress), [`src/test/java/com/ijwfps/DescriptorCacheTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/DescriptorCacheTest.java), [`src/test/java/com/ijwfps/CoreObjectLayoutTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/CoreObjectLayoutTest.java).

</details>

### Measured Impact
- **Jointly Measured (V3/V4 D3 Client Baseline):** Passed LunarG SyncVal with `0` hazards and `2×` reload with `0` leaks. In V3 profiling (`village_rd`), the encoder state + render pass caching pipeline cut per-frame descriptor binds from `265 → 32` alongside Sodium.

---

## `vulkan.render_pass`

> **Quick Summary (Plain English):** Tracks the currently bound Vulkan pipeline, buffers, viewport, scissor, and descriptor sets inside each render pass so identical driver calls are skipped and repeated uniform combinations reuse already-built descriptor sets.

| Property | Value |
|---|---|
| **Feature ID** | `vulkan.render_pass` |
| **Domain / Risk Band** | `D3` (`d3`) · `R3` (V2/V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | [`vulkan.encoder_state`](#vulkanencoder_state), [`vulkan.direct_buffer_mapping`](#vulkandirect_buffer_mapping) |

### How Vanilla Behaves
Every `VulkanRenderPass` setter (`setPipeline`, `setViewport`, `enableScissor`, `disableScissor`, `setVertexBuffer`, `setIndexBuffer`) unconditionally records Vulkan commands, pushing a `MemoryStack` and zero-filling structs on each call. `pushDescriptors()` unconditionally allocates a brand-new `VkDescriptorSet` from `DescriptorPool`, builds all `VkWriteDescriptorSet` structs on `MemoryStack`, creates + queues destruction of a new `VkBufferView` on every texel buffer, calls `vkUpdateDescriptorSets`, and rebinds the descriptor set.

### Why That Is Slow
Redundant driver commands, constant `MemoryStack` push/pop churn, `DescriptorPool` exhaustion/reset cycles, repeated `vkUpdateDescriptorSets` driver work for identical uniform states within a submit, and per-draw `VkBufferView` creation/destruction waste CPU time across every draw call.

### How IJWFPS Improves It
1. **Shadowed State Deduplication:** Tracks `lastVkPipeline`, `lastBoundDescriptorSet` / `lastBoundDescriptorLayout`, inline vertex slots `0–1` (zero array allocation for standard 1–2 slot binds; lazily growing overflow arrays for `slot >= 2`), `lastIndexBuffer`/`lastIndexType`, viewport, and scissor (seeded from `renderArea` at construction). Identical state calls return immediately.
2. **Zero-`MemoryStack` Commands:** Routes `vkCmdSetViewport`, `vkCmdSetScissor`, `vkCmdBindVertexBuffers`, `vkCmdBindDescriptorSets`, and `vkUpdateDescriptorSets` through encoder-owned `DescriptorScratch`.
3. **Per-Submit Descriptor & BufferView Caching:** Hashes `(descriptorSetLayout, uniformCount, keyScratch)` and probes `FrameDescriptorCache`. Hits skip `allocateDescriptorSet` and `vkUpdateDescriptorSets` entirely (and skip `vkCmdBindDescriptorSets` if already bound). Texel buffers resolve through persistent `BufferViewCacheHolder` first, then `FrameDescriptorCache` transient views, before creating an uncached view.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d3_vulkan/render_pass/VulkanRenderPassMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d3_vulkan/render_pass/VulkanRenderPassMixin.java) (`@Inject(RETURN)` on `<init>`, `@Overwrite` on 7 state setters, MixinExtras `@WrapMethod` on `pushDescriptors`)
- **Core Helpers & Bridges:** `DescriptorScratch`, `FrameDescriptorCache`, `BufferViewCache`, `VulkanEncoderAccess`, `BufferViewCacheHolder`.
- **Vanilla Parity & Safety Guards:**
  - Invalidates `lastBoundDescriptorSet = 0L` whenever `next.pipelineLayout() != lastBoundDescriptorLayout` (satisfying Vulkan's pipeline layout compatibility rule).
  - Preserves RenderPearl's exact `VK_IMAGE_LAYOUT_GENERAL` for samplers/input attachments, preserves missing-uniform `IllegalStateException`, and leaves `pushConstants` untouched.
  - Falls back cleanly to vanilla (`original.call()` / `MemoryStack`) if `encoder` does not implement `VulkanEncoderAccess`.
- **Covering Tests:** [`src/test/java/com/ijwfps/DescriptorCacheTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/DescriptorCacheTest.java), [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java).

</details>

### Measured Impact
- **Jointly Measured (V3/V4 D3 Client Baseline):** Contributed jointly to eliminating all pure Vulkan methods `>= 1.0%` CPU in `STACK_350` and verified with `0` LunarG SyncVal hazards in `V4_RELEASE_REPORT.md`.

---

## `vulkan.scoped_barriers`

> **Quick Summary (Plain English):** Replaces Minecraft's blanket "stop everything on the GPU" Vulkan barriers with precise, spec-compliant Synchronization2 barriers so buffer copies, texture clears, and rendering stages can overlap safely.

| Property | Value |
|---|---|
| **Feature ID** | `vulkan.scoped_barriers` |
| **Domain / Risk Band** | `D3` (`d3`) · `R3` (V2/V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Always active (automatically adds `COMPUTE_SHADER` masks when `Iris` is loaded) |
| **Dependencies (`dependsOn`)** | [`vulkan.encoder_state`](#vulkanencoder_state) |

### How Vanilla Behaves
`VulkanCommandEncoder.memoryBarrier(VkCommandBuffer, MemoryStack)` emits a single blanket Synchronization2 barrier (`ALL_COMMANDS_BIT_KHR` / `MEMORY_READ | MEMORY_WRITE` → `ALL_COMMANDS_BIT_KHR` / `MEMORY_READ | MEMORY_WRITE`) for every buffer write, buffer copy, texture clear, texture copy, render pass submission, and transient memory submission—allocating `VkMemoryBarrier2` and `VkDependencyInfo` from `MemoryStack` each time.

### Why That Is Slow
`ALL_COMMANDS → ALL_COMMANDS` with full `MEMORY_READ | MEMORY_WRITE` forces full GPU pipeline bubbles and L2 cache flushes/invalidations across unrelated graphics, ROP, and transfer units on every synchronization point.

### How IJWFPS Improves It
Replaces the blanket barrier with **four spec-compliant Sync2 producer→consumer profiles** in `IjwfpsVulkanBarriers`, emitted via encoder-owned `DescriptorScratch` with zero stack allocation:
1. **Buffer Transfer (`writeToBuffer`, `copyToBuffer`, `VulkanTransientMemory.endSubmit`):** `TRANSFER_BIT` / `TRANSFER_WRITE` → `DRAW_INDIRECT | INDEX_INPUT | VERTEX_ATTRIBUTE_INPUT | VERTEX_SHADER | FRAGMENT_SHADER | TRANSFER` (explicitly excluding `ALL_COMMANDS`, `ALL_GRAPHICS`, and `COLOR_ATTACHMENT_OUTPUT` ROP stalls).
2. **Texture Transfer / Clear:** `TRANSFER_BIT` / `TRANSFER_WRITE` → `VERTEX_SHADER | FRAGMENT_SHADER | EARLY/LATE_FRAGMENT_TESTS | COLOR_ATTACHMENT_OUTPUT | TRANSFER`.
3. **Render Pass End (`submitRenderPass`):** Graphics producer stages (`DRAW_INDIRECT` through `COLOR_ATTACHMENT_OUTPUT` for WAR ordering) / attachment + shader writes → union of buffer & texture consumer stages.
4. **GPU-to-CPU Readback (`copyTextureToBuffer`):** `TRANSFER_BIT` / `TRANSFER_WRITE` → `HOST | TRANSFER | EARLY/LATE_FRAGMENT_TESTS | COLOR_ATTACHMENT_OUTPUT`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d3_vulkan/scoped_barriers/VulkanCommandEncoderBarrierMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d3_vulkan/scoped_barriers/VulkanCommandEncoderBarrierMixin.java) (`priority = 1100`, `@WrapOperation` on `submitRenderPass`, `@Redirect`s on buffer/texture/readback transfers)
  - [`src/main/java/com/ijwfps/mixin/d3_vulkan/scoped_barriers/VulkanTransientMemoryMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d3_vulkan/scoped_barriers/VulkanTransientMemoryMixin.java) (`@Redirect` on `endSubmit`)
- **Core Helpers:** [`src/main/java/com/ijwfps/core/vulkan/IjwfpsVulkanBarriers.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/vulkan/IjwfpsVulkanBarriers.java), `DescriptorScratch`.
- **Vanilla Parity & Safety Guards:**
  - `priority = 1100` ensures Iris's `submitRenderPass` hook wraps outside IJWFPS's.
  - Dynamically includes `VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT_KHR` and `SHADER_READ | SHADER_WRITE` whenever `IjwfpsConfig.IRIS_LOADED` is `true`.
  - Falls back to vanilla `memoryBarrier(...)` if `VulkanEncoderAccess` is absent.
  - Verified with LunarG Vulkan SyncVal (`syncval_full_validation=true`, `0` hazards).
- **Covering Tests:** [`src/test/java/com/ijwfps/DescriptorCacheTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/DescriptorCacheTest.java) (`scopedBarriersIncludeSpecRequiredMasksWithoutAllCommandsOrRopStall`).

</details>

### Measured Impact
- **Jointly Measured (V3/V4 D3 Client Baseline):** Zero LunarG SyncVal hazards (`V4_RELEASE_REPORT.md`); contributed jointly to full-stack `W1_draw` (`+46.1%`) and `W2_entities` (`+60.4%`) gains over the stack without IJWFPS.

---

## `vulkan.surface_blit`

> **Quick Summary (Plain English):** Records the final copy to the display swapchain directly onto the active frame's primary Vulkan command buffer instead of allocating a separate command buffer and submission stage every frame.

| Property | Value |
|---|---|
| **Feature ID** | `vulkan.surface_blit` |
| **Domain / Risk Band** | `D3` (`d3`) · `R3` (V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Always active (supports both native Vulkan and D3D12 interop surfaces) |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
Both `VulkanGpuSurface.blitFromTexture` and `D3D12GpuSurface.blitFromTexture` allocate a brand-new transient `VkCommandBuffer` every frame, push `MemoryStack` three separate times to populate pre-blit barriers, `VkImageBlit`, and post-blit barriers, end the primary command buffer, and (on `VulkanGpuSurface`) create a second `SubmitStage` that waits on the swapchain `acquireSemaphore` at `ALL_COMMANDS_BIT_KHR`.

### Why That Is Slow
Splitting every frame across an extra transient command buffer and an extra `VkSubmitInfo2` stage adds per-frame driver submission overhead, `3×` `MemoryStack` struct initializations, and blocks offscreen work behind `ALL_COMMANDS_BIT_KHR` on swapchain acquisition.

### How IJWFPS Improves It
Records the pre-blit barrier, vertically flipped `vkCmdBlitImage`, and post-blit barrier directly into the encoder's already-open primary `VkCommandBuffer` using persistent off-heap structs in `SurfaceBlitScratch`. On `VulkanGpuSurface`, attaches the binary `acquireSemaphore` wait onto the active `SubmitStage` at `VK_PIPELINE_STAGE_2_BLIT_BIT_KHR` (and signals `presentSemaphore` at `BLIT_BIT_KHR`), allowing offscreen rendering in the same command buffer to overlap with swapchain acquisition until the final blit stage. On `D3D12GpuSurface`, records the interop release barrier (`graphicsQueueFamilyIndex → QUEUE_FAMILY_EXTERNAL`) directly on the primary command buffer before the D3D12 fence handoff.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d3_vulkan/surface_blit/VulkanCommandEncoderBlitMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d3_vulkan/surface_blit/VulkanCommandEncoderBlitMixin.java) (`@Inject` post-`VulkanQueue;waitIdle()V` teardown)
  - [`src/main/java/com/ijwfps/mixin/d3_vulkan/surface_blit/VulkanQueueSubmissionMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d3_vulkan/surface_blit/VulkanQueueSubmissionMixin.java) (`IjwfpsVulkanSubmissionAccess` bridge)
  - [`src/main/java/com/ijwfps/mixin/d3_vulkan/surface_blit/VulkanGpuSurfaceBlitMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d3_vulkan/surface_blit/VulkanGpuSurfaceBlitMixin.java) (`@Inject(HEAD, cancellable=true)` on `blitFromTexture`)
  - [`src/main/java/com/ijwfps/mixin/d3_vulkan/surface_blit/D3D12GpuSurfaceBlitMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d3_vulkan/surface_blit/D3D12GpuSurfaceBlitMixin.java) (`@Inject(HEAD, cancellable=true)` on `blitFromTexture`)
- **Core Helpers:** [`src/main/java/com/ijwfps/core/vulkan/SurfaceBlitScratch.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/vulkan/SurfaceBlitScratch.java)
- **Bridges:** [`src/main/java/com/ijwfps/bridge/vulkan/IjwfpsEncoderBlitAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/vulkan/IjwfpsEncoderBlitAccess.java), [`src/main/java/com/ijwfps/bridge/vulkan/IjwfpsVulkanSubmissionAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/vulkan/IjwfpsVulkanSubmissionAccess.java)
- **Vanilla Parity & Safety Guards:**
  - `ijwfps$flushIfTopStageHasSignals()` ends the command buffer first if the top submission stage already holds signal semaphores, preventing stage-ordering violations.
  - Pre-blit `srcStageMask = BLIT_BIT_KHR` explicitly overlaps the `acquireSemaphore` wait stage as required by Vulkan SyncVal for `UNDEFINED → TRANSFER_DST_OPTIMAL`.
  - Preserves vanilla's post-blit `VkMemoryBarrier2` (`TRANSFER_READ → ALL_COMMANDS / MEMORY_READ|WRITE`) protecting `mainRenderTarget` against inter-frame WAR hazards.
  - Preserves all swapchain validity guards and frees `SurfaceBlitScratch` deterministically after `VulkanQueue.waitIdle()`.
- **Covering Tests:** [`src/test/java/com/ijwfps/CoreObjectLayoutTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/CoreObjectLayoutTest.java), LunarG SyncVal (`0` hazards).

</details>

### Measured Impact
- **Jointly Measured (V3/V4 D3 Client Baseline):** Zero LunarG SyncVal hazards (`syncval_full_validation=true`); contributed jointly to full-stack client frame-time reductions across `W1_draw`–`W13_anim_audio`.

---

## `vulkan.vanilla_chunk_gpu_data`

> **Quick Summary (Plain English):** Speeds up vanilla chunk draw-data packing (when Sodium is not installed) by writing chunk section structs directly into native buffers and replacing `UberGpuBuffer`'s `HashMap` with a compact open-addressed map.

| Property | Value |
|---|---|
| **Feature ID** | `vulkan.vanilla_chunk_gpu_data` |
| **Domain / Risk Band** | `D3` (`d3`) · `R2` (V2/V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Auto-disabled when `sodium` is installed (`conflictsWith: ["sodium"]`) |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
Without Sodium, `DynamicGpuData.ChunkSectionInfo.write(ByteBuffer)` allocates a `Std140Builder` for every visible chunk section every frame to write 24 bytes, `IndexedDraw.write(ByteBuffer)` runs 5 bounds-checked `ByteBuffer.putInt` calls, and `UberGpuBuffer` tracks GPU allocations in a `java.util.HashMap<>(256)` (`HashMap$Node` allocation + pointer chasing).

### Why That Is Slow
Across hundreds of visible sections per frame in vanilla-renderer mode, per-section `Std140Builder` allocations, per-field alignment checks, and `HashMap$Node` cache misses add avoidable Render-thread CPU and GC work.

### How IJWFPS Improves It
1. **Direct Native Little-Endian Writes:** When running on little-endian hardware with a direct little-endian `ByteBuffer` of sufficient remaining capacity (`>= 24` B / `>= 20` B), `ChunkSectionInfoFastWriteMixin` and `IndexedDrawFastWriteMixin` write all 6 / 5 fields directly via `MemoryUtil.memPutInt` / `memPutFloat` and advance `buffer.position(...)` once.
2. **Open-Addressed Allocation Table:** `UberGpuBufferMixin` swaps `UberGpuBuffer.allocationMap` to FastUtil `Object2ObjectOpenHashMap<>(256)` at construction.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d3_vulkan/vanilla_chunk_gpu_data/ChunkSectionInfoFastWriteMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d3_vulkan/vanilla_chunk_gpu_data/ChunkSectionInfoFastWriteMixin.java) (`@Overwrite write`)
  - [`src/main/java/com/ijwfps/mixin/d3_vulkan/vanilla_chunk_gpu_data/IndexedDrawFastWriteMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d3_vulkan/vanilla_chunk_gpu_data/IndexedDrawFastWriteMixin.java) (`@Overwrite write`)
  - [`src/main/java/com/ijwfps/mixin/d3_vulkan/vanilla_chunk_gpu_data/UberGpuBufferMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d3_vulkan/vanilla_chunk_gpu_data/UberGpuBufferMixin.java) (`@Inject(RETURN)` on `<init>`)
- **Vanilla Parity & Safety Guards:**
  - Automatically disabled whenever Sodium is installed (`conflictsWith("sodium")`).
  - Non-direct, big-endian, or undersized `ByteBuffer`s fall back verbatim to vanilla `Std140Builder` / `ByteBuffer.putInt`.
- **Covering Tests:** [`src/test/java/com/ijwfps/DynamicGpuDataWriteTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/DynamicGpuDataWriteTest.java) (`chunkSectionStd140LayoutMatchesNativePutOrder`), [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java).

</details>

### Measured Impact
- **Jointly Measured (True Vanilla-Only Matrix, zero companion mods):** Verified in `V4_RELEASE_REPORT.md` `v4_release_vanilla_only` (`5/5` tracks PASS, `0` errors): `W1_draw` `476.8 → 605.0 FPS` (`+26.9%`), `W2_entities` `213.6 → 330.4 FPS` (`+54.7%`), `W4_text_f3` `167.5 → 358.2 FPS` (`+113.9%`). Disabled on the 17-mod stack because Sodium replaces vanilla chunk rendering.
