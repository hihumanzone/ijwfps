# Changelog

## `3.0.1+mc26.4` — 2026-12-16

- **Fixed random missing sounds & silent in-game music:** Sounds were randomly dropped when uncached sound buffers or audio streams loaded asynchronously across a tick boundary. Pooled OpenAL channels were reset with `alSourceStop` into `AL_STOPPED` (`4116`) instead of `AL_INITIAL` (`4113`), causing `ChannelAccess.scheduleTick()` to release and null handles before playback began; removed OpenAL `Channel` source pooling (`LibraryChannelPoolMixin`, `IjwfpsChannelPoolAccess`) while preserving zero-allocation `Channel.setSelfPosition` (`AL10.alSource3f`) and `Listener` orientation updates.

## `3.0.0+mc26.4` — 2026-12-16

- RenderPearl Vulkan command submission pipelining, semaphore optimization, `FrameGraphBuilder` pooling, Iris zero-shader bypass, Sodium meshing/section array pooling, 8x8 structural-sharing lighting snapshots, worldgen/bit-storage optimizations, and tick/entity allocation reductions.

## `2.0.0+mc26.4` — 2026-12-14

- Initial public Fabric optimization release for Minecraft 26.4 with strict 1:1 vanilla parity.
