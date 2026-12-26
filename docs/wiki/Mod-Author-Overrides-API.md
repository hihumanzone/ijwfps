# Mod Author Overrides API

While IJWFPS requires **zero configuration for players**, mod authors can declaratively disable specific IJWFPS optimizations (or entire subsystems) directly from their own `fabric.mod.json` using Lithium-style `custom."ijwfps:overrides"` metadata.

This mechanism is implemented in [`ExternalOverrideReader.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/registry/ExternalOverrideReader.java) and evaluated during mixin startup in [`FeatureResolver.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/registry/FeatureResolver.java).

---

## Quick Example

Add a `"custom"."ijwfps:overrides"` object to your mod's `fabric.mod.json`:

```json
{
  "schemaVersion": 1,
  "id": "my_awesome_mod",
  "version": "1.2.0",
  "custom": {
    "ijwfps:overrides": {
      "vulkan.checkpoints": false,
      "worldgen.*": false,
      "d7.*": false
    }
  }
}
```

---

## Supported Pattern Forms

Every key inside `"ijwfps:overrides"` maps a pattern string to a JSON boolean (`true` or `false`):

| Pattern Type | Example | Matches |
|---|---|---|
| **Exact feature ID** | `"vulkan.render_pass": false` | Only the single feature `vulkan.render_pass` (see [Feature Index](Feature-Index) for all `70` IDs). |
| **Feature prefix wildcard** | `"compat.sodium.*": false` or `"worldgen.*": false` | Every feature whose ID starts with `<prefix>.` (for example, all `worldgen.*` features). |
| **Domain code wildcard** | `"d3.*": false` or `"d7.*": false` | Every feature belonging to that domain code (`d1`, `d3`, `d4`, `d5`, `d6`, `d7`, `d9`, `d10`, `d11`, `d12`). |
| **Global wildcard** | `"*": false` | Disables every IJWFPS feature cleanly. |

---

## Resolution Semantics & Precedence

[`FeatureResolver.resolve`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/registry/FeatureResolver.java) enforces four strict, deterministic rules:

1. **Fail-Safe Precedence (`false` always wins):**
   If `mod_a` sets `"worldgen.*": false` and `mod_b` sets `"worldgen.perlin_noise": true`, `worldgen.perlin_noise` stays **disabled**. A mod can never break another mod's safety override.
2. **Hard Contracts Cannot Be Force-Enabled:**
   Setting `"render.vanilla_chunk_draw": true` when `Sodium` is installed has no effect—hard `requiresMods`, `conflictsWith`, and `supportedModRanges` checks run before external overrides and cannot be bypassed.
3. **Transitive Dependency Cascade (`dependsOn`):**
   If you disable a foundational feature, IJWFPS automatically cascades the disablement to every downstream feature that depends on it, so no mixin can ever run against a missing bridge or assumption.
4. **Malformed Entries Never Crash Startup:**
   Non-object `ijwfps:overrides` blocks, blank keys, non-boolean values (e.g. numbers or strings), or patterns matching zero features emit a clear `[IJWFPS]` `WARN` log and are safely ignored.

### Example: Transitive DAG Cascade

Disabling `render.direct_buffer_access` automatically cascades to every downstream consumer:

```mermaid
flowchart LR
    Override["my_mod: render.direct_buffer_access = false"] --> Base["render.direct_buffer_access\n(DISABLED)"]
    Base --> E1["compat.sodium.entity_batch\n(auto-disabled)"]
    Base --> E2["compat.sodium.baked_model_encoder\n(auto-disabled)"]
    Base --> E3["compat.sodium.quad_particle_batch\n(auto-disabled)"]
    Base --> E4["compat.sodium.baked_glyph_fast\n(auto-disabled)"]
    Base --> E5["ui.glyph_pose_scratch\n(auto-disabled)"]
    Base --> E6["ui.text_outline_single_pass\n(auto-disabled)"]
    Base --> E7["render.weather_column_cache\n(auto-disabled)"]
    E2 --> E8["compat.sodium.multi_quad_batch\n(auto-disabled)"]
```

---

## Verifying Your Override in Logs

When your mod disables any IJWFPS feature, `IjwfpsMixinPlugin` logs an `INFO` entry during startup:

```text
[IJWFPS] Feature 'worldgen.aquifer_column_cache' disabled via custom."ijwfps:overrides" by [my_awesome_mod]
```

This entire contract (precedence, wildcards, DAG cascade, hard-conflict protection, and malformed metadata handling) is continuously verified in [`RegistryAndHygieneTest`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java).
