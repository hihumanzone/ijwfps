# Installation & Requirements

IJWFPS is designed to be completely **zero-configuration**: drop the release JAR into your `mods` folder and play.

---

## Requirements

Values below match [`src/main/resources/fabric.mod.json`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/resources/fabric.mod.json) and [`gradle.properties`](https://github.com/hihumanzone/ijwfps/blob/main/gradle.properties) for the current `5.0.0` release:

| Requirement | Current Release (`5.0.0`) |
|---|---|
| **Mod Loader** | Fabric Loader `>=0.20.1` |
| **Minecraft** | `26.4.1` (`~26.4.1-`) |
| **Java Runtime** | Java `25` or newer (`>=25`; both official `ZGC` and legacy `G1GC` supported) |
| **Graphics Backend** | Vulkan `1.2+` (full acceleration) or OpenGL (`GlBackend` automatic fallback) |
| **Fabric API** | Optional for standalone vanilla; required by most companion mods (tested with `0.170.1+26.4.1`) |
| **Environment** | `"environment": "*"` — works on **Client**, **Singleplayer**, and **Dedicated Servers** |

---

## Installing IJWFPS

1. Download the release JAR (`ijwfps-5.0.0+mc26.4.1.jar`) from [GitHub Releases](https://github.com/hihumanzone/ijwfps/releases).
2. Place the JAR into your Fabric instance's `mods/` directory (client and/or dedicated server).
3. Launch the game—no config files are created or needed.

> **Recommended Companion Stack:** IJWFPS works standalone on pure vanilla Minecraft (automatically activating its vanilla-only fallback paths), and delivers its highest overall performance when paired with the companion stack listed in [Compatibility & Mod Stack](Compatibility-and-Recommended-Stack).

---

## Client vs. Dedicated Server Behavior

IJWFPS splits its **188 mixins** cleanly across Fabric's environment sections in [`src/main/resources/ijwfps.mixins.json`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/resources/ijwfps.mixins.json):

- **Common (`70` mixins — run on both Client and Dedicated Server):**
  - Core worker thread-priority arbitration (`D2`), server spatial chunk cache (`D9`), entity AI sensors, pathfinder, fluid/block effects, paletted containers, lighting propagation + `O(Δ)` Copy-on-Write paged light storage (`D10`), all `9` worldgen optimizations (`D11`), `CompoundTag` small map, direct chunk NBT serialization, and singleplayer chunk loopback (`D12`), `BlockState` dispatch cache & sub-box word unpacking (`D5`), and shared entity flags mirror (`D6`).
- **Client-only (`118` mixins — never loaded on Dedicated Servers):**
  - Render-thread priority & EcoQoS arbitration (`D2`), RenderPearl Vulkan backend (`D3`), core rendering & zero-copy staging (`D4`), Sodium/MoreCulling terrain meshing & worker arbitration (`D5`), hardware GPU entity part instancing, CPU cuboid/normal fast path & particle batching (`D6`), two-pass text un-interleaving, retained sign geometry & UI/HUD/font rendering (`D7`), and parallel mipmap/atlas + lazy font reloads (`D1`).

You do **not** need IJWFPS installed on the server to use it on a multiplayer client, and you do **not** need it on clients to run it on a dedicated server—every optimization preserves exact vanilla network protocols and gameplay mechanics.

---

## Verifying Installation in `latest.log`

On startup, [`IjwfpsMod`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/IjwfpsMod.java) writes a single summary line to `logs/latest.log`:

- **On the full 18-mod recommended stack (with Sodium, Iris, Lithium, MoreCulling, etc.):**
  ```text
  IJWFPS initialized (74/80 features active, 6 disabled; Sodium=true, Iris=true, Lithium=true, MoreCulling=true)
  ```
  The `6` disabled features are the vanilla-only fallbacks (`vulkan.vanilla_chunk_gpu_data`, `render.vanilla_chunk_draw`, `render.vanilla_vertex_math`, `render.vanilla_buffer_builder`, `entity.vanilla_model_part_compile`, and `world.simple_bit_storage`), which step aside automatically because `Sodium` and `Lithium` replace those paths.

- **On standalone Vanilla (no Sodium/Lithium/MoreCulling/FRAPI):**
  All `6` vanilla-only fallbacks activate automatically, while companion-specific `compat.*` features stay safely disabled without warnings.

- **If a companion mod updates outside a verified range:**
  IJWFPS logs a clear `[IJWFPS]` `WARN` line stating which `compat.*` feature auto-disabled itself so the game launches cleanly without crashing.
