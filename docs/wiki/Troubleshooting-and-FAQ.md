# Troubleshooting & FAQ

---

## Frequently Asked Questions

### Why does IJWFPS have no configuration file?
Every optimization shipped in IJWFPS `5.0.0` is designed and verified to maintain **strict 1:1 vanilla parity**—meaning there is no visual, audio, or gameplay trade-off for a player to toggle. Features that depend on companion mods or graphics backends auto-enable or auto-disable via [`FeatureResolver`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/registry/FeatureResolver.java) and runtime capability probes, and mod authors who discover a conflict can disable specific features declaratively via [Mod Author Overrides API](Mod-Author-Overrides-API). Keeping production JARs free of runtime toggle branches also keeps hot loops cleaner for the JIT compiler (enforced by [`RegistryAndHygieneTest`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java)).

### Does IJWFPS change visuals, sounds, redstone, mob AI, or world generation?
**No.** Every optimization targets redundant allocations, redundant GPU/Vulkan state binds, virtual dispatch overhead, or algorithmically wasteful loops while keeping observable output identical to vanilla:
- **Worldgen:** Verified bit-exact `SHA-256` across Overworld, Nether, and End.
- **Visuals:** Verified with Class-B draw-stream exact comparison (`56/56`), Class-C Golden Frames + 4-scene fog suite (`0` differing pixels on dense text/HUD and `0` diffs on GPU-instanced entities), and LunarG Vulkan SyncVal (`0` sync hazards).
- **Audio:** Domain `D8` has `0` active mixins; verified `702/702` `AL_PLAYING` (ZGC) and `631/631` `AL_PLAYING` (G1) with `0` dropped sounds.
- **AI / Mechanics:** Tie-breaking order, sensor predicates, fluid checks, and block effects are preserved identically.

See [Vanilla Parity & Safety](Vanilla-Parity-and-Safety) for the complete verification methodology.

### Can I use IJWFPS without Sodium or Lithium, or on OpenGL?
**Yes.** On pure vanilla Minecraft, IJWFPS automatically enables its `6` vanilla fallback optimizations alongside all core Vulkan, staging, UI/text, entity, particle, AI, lighting, worldgen, and I/O optimizations (`-35.8%` to `-67.9%` frame time on standalone Vanilla). On systems falling back to **OpenGL (`GlBackend`)**, Vulkan-specific optimizations (`render.staged_direct_write`, `render.entity_gpu_part_instancing`) automatically yield cleanly to CPU paths.

### Does IJWFPS work on dedicated servers?
**Yes.** Fabric loads only the `70` common mixins on dedicated servers (worker priority arbitration, server spatial chunk cache, entity AI, pathfinder, CoW paged lighting, paletted containers, all `9` worldgen features, NBT serialization, `BlockState` dispatch cache, and shared entity flags), skipping all `118` client-only rendering/UI/Vulkan mixins automatically.

### Why did `latest.log` say a feature was auto-disabled after I updated Sodium / Lithium / MoreCulling?
Each companion interop feature checks a verified SemVer range in [`FeatureRegistry.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/registry/FeatureRegistry.java) (for example, `sodium >=0.9.0 <0.10.0`). If a companion mod crosses a breaking version boundary, IJWFPS safely turns off only that seam and logs a `WARN` rather than crashing at startup. Check [GitHub Releases](https://github.com/hihumanzone/ijwfps/releases) for an updated IJWFPS build supporting the newer companion version.

### Why does the README mention AI?
See [License & AI Disclosure](License-and-AI-Disclosure) for a full explanation of how AI was used as a tool alongside human goals, code review, benchmarking, and parity verification.

---

## Troubleshooting Checklist

### 1. Check the IJWFPS Startup Line
Open `logs/latest.log` and search for `IJWFPS`:
- **Healthy full stack:** `IJWFPS initialized (74/80 features active, 6 disabled; ...)`
- **Any `[IJWFPS]` `WARN` line:** Tells you immediately if a companion mod version fell outside its verified range, if an ASM post-apply seam fell back cleanly, or if another mod's `ijwfps:overrides` metadata was malformed.
- **Runtime fail-safes:** Both `render.staged_direct_write` and `render.entity_gpu_part_instancing` include runtime circuit breakers (`SwitchPoint` + `OnDiskCrashSentinel` in `config/ijwfps/sentinels/`) that fall back automatically to CPU paths if a driver anomaly or native crash occurs.

### 2. Rule Out Known Conflicts
- Confirm neither **Moonrise** (`moonrise`) nor **Particle Core** (`particle_core`) is installed (Fabric Loader blocks startup automatically via `breaks`).
- If you suspect an unlisted mod conflict, check whether a mod adds an `ijwfps:overrides` entry or whether removing that single mod resolves the issue.

### 3. Reporting a Bug
Open an issue on [GitHub Issues](https://github.com/hihumanzone/ijwfps/issues) and include:
1. Exact **IJWFPS version**, **Minecraft version**, **Fabric Loader version**, and **Java version**.
2. Your complete **mod list** (and GPU + driver version if rendering-related).
3. Your full **`logs/latest.log`** (or `crash-reports/` file).
4. Minimal **steps to reproduce** and whether the issue disappears when IJWFPS is removed.
