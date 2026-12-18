# Changelog

## `3.5.0+mc26.4` — 2026-12-18

- **Comprehensive V3 audit & refinement (`-54.1%` mixins, `-44.9%` JAR size):** Conducted a line-by-line code audit and domain-matched per-optimization ablation across all 135 mixins and 67 helpers; removed 73 mixins and 31 helpers that gave no measurable benefit, regressed performance, or risked vanilla parity (`406 KiB → 224 KiB` JAR).
- **Removed regressive & parity-risking optimizations:** Removed all 5 net-negative lighting mixins (`-28.3%` faster light reads vs. `3.0.1`), all remaining audio mixins (restoring 100% vanilla audio), unsafe object/glyph/armor-stand/VRAM pools (`V4b`, `R3`, `R6`, `R7`, `G6`, `C2`, `R14`), defeated 3-deep pipelining (`V7`), dead/obsolete mixins (`G5`, `V9`, `L4`), and parity-risking world/GUI/network mixins (`W1`, `W4`–`W9`, `W11a`, `W12`, `R15`, `R16a–e`).
- **Fixed Vulkan, native lifecycle & concurrency bugs:** Deferred framebuffer/scratch teardown until after `VulkanQueue.waitIdle()`, fixed Vulkan Sync2 barrier masks (`DRAW_INDIRECT`, `TRANSFER_WRITE`, post-blit WAR) and `VK_IMAGE_LAYOUT_GENERAL`, stripped diagnostic GPU checkpoints before `vkCreateDevice`, rewrote `IjwfpsSmallTagMap` (`48 B → 32 B/instance`) fixing `Map` view/`shallowCopy` bugs, fixed off-thread `biomeBlendRadius` and `ThreadLocal` worker-thread leaks, upgraded `SodiumVertexSerializerCacheMixin` to a 16-slot direct-mapped cache, and replaced heavy `@Overwrite`s with minimal `@Redirect`/`@Inject`/`@WrapMethod` hooks.

## `3.0.1+mc26.4` — 2026-12-16

- **Fixed random missing sounds & silent in-game music:** Sounds were randomly dropped when uncached sound buffers or audio streams loaded asynchronously across a tick boundary. Pooled OpenAL channels were reset with `alSourceStop` into `AL_STOPPED` (`4116`) instead of `AL_INITIAL` (`4113`), causing `ChannelAccess.scheduleTick()` to release and null handles before playback began; removed OpenAL `Channel` source pooling (`LibraryChannelPoolMixin`, `IjwfpsChannelPoolAccess`) while preserving zero-allocation `Channel.setSelfPosition` (`AL10.alSource3f`) and `Listener` orientation updates.

## `3.0.0+mc26.4` — 2026-12-16

- RenderPearl Vulkan command submission pipelining, semaphore optimization, `FrameGraphBuilder` pooling, Iris zero-shader bypass, Sodium meshing/section array pooling, 8x8 structural-sharing lighting snapshots, worldgen/bit-storage optimizations, and tick/entity allocation reductions.

## `2.0.0+mc26.4` — 2026-12-14

- Initial public Fabric optimization release for Minecraft 26.4 with strict 1:1 vanilla parity.
