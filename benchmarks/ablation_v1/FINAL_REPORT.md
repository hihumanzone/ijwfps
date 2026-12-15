# Minecraft 26.4 Fabric Optimization Mod Ablation & Discovery Report

- **Total valid cold-start trials:** `881` across `62` configurations (`0` crashed/interfered runs kept; discarded logs/crashes = `5`)
- **Environment:** MC `26.4`, Fabric Loader `0.20.1`, Java `25`, default `options.txt` (`1280x720`, VSync OFF, cap `260`, RD `12`), isolated test instance, fixed Spectator camera, pre-generated worlds.
- **Windows:** Part 2 & initial Part 3 references ran `30s warmup + 21s steady`; remaining Part 3 candidates ran `25s warmup + 15s steady` (empirically verified on `656` runs to match `30+21s` within `-0.17%` to `+0.10%` mean bias).

## 1. Key Reference Stacks Summary (Raw FPS / 1% Low / Min / MSPT / Heap / Render Alloc)

| Config | Vista FPS (1% / Min) | Courtyard FPS (1% / Min) | Villager FPS (1% / Min) | Piston FPS (1% / Min) | Mean MSPT | Mean Heap | Render Alloc |
|---|---:|---:|---:|---:|---:|---:|---:|
| Vanilla + FAPI | **1902.0** (619/138) | **435.4** (199/69) | **927.1** (352/79) | **1717.4** (397/78) | 4.22 ms | 678 MB | 493.3 MB/s |
| Vanilla + FAPI + Sodium | **1945.0** (709/57) | **557.2** (241/95) | **1070.6** (421/37) | **2067.0** (481/41) | 4.25 ms | 762 MB | 291.7 MB/s |
| User Full Stack (20 JARs) | **2052.7** (595/45) | **645.3** (255/56) | **1129.4** (424/53) | **2171.4** (464/35) | 3.27 ms | 671 MB | 300.0 MB/s |
| Full - {Iris, SodExtra, RSO} | **2185.2** (762/132) | **705.0** (294/28) | **1208.3** (508/25) | **2307.3** (568/37) | 3.20 ms | 761 MB | 307.9 MB/s |
| Best Installed (6 JARs) | **2169.7** (664/34) | **680.9** (269/49) | **1207.3** (461/130) | **2303.0** (535/86) | 3.32 ms | 651 MB | 307.7 MB/s |
| **Best Final Stack (+BBE 1.4.1)** | **2161.9** (692/52) | **875.5** (332/34) | **1232.2** (467/93) | **2302.3** (536/65) | 3.32 ms | 685 MB | 248.6 MB/s |
| Best Final Stack **- IJWFPS** | **2141.7** (700/38) | **717.5** (285/36) | **1048.7** (416/51) | **2162.9** (507/39) | 3.37 ms | 673 MB | 249.4 MB/s |

## 2. Direct Isolation of `IJWFPS` Inside the Optimal Final Stack (`cand_best_bbe` vs `best_final_minus_ijwfps`)

| Scenario | Best Final (with IJWFPS) | Without IJWFPS | IJWFPS Gain | 95% CI | Verdict |
|---|---:|---:|---:|---:|---|
| Vista | 2161.90 | 2141.65 | **+0.95%** (removal `-0.94%`) | ±3.51% | NO_IMPACT (`n=3`) |
| Courtyard | 875.49 | 717.45 | **+22.03%** (removal `-18.05%`) | ±3.12% | HELP (`n=2`) |
| Villager | 1232.24 | 1048.68 | **+17.50%** (removal `-14.90%`) | ±7.33% | HELP (`n=2`) |
| Piston | 2302.30 | 2162.95 | **+6.44%** (removal `-6.05%`) | ±2.94% | HELP (`n=2`) |

## 3. Unified Ranked Mod Table (Installed + New Modrinth 26.4 Candidates)

Positive % always means the mod **improved FPS** in that test mode. `NO_IMP` = indistinguishable from run-to-run noise at 95% confidence.

| Rank | Mod (Version) | Origin | Stack / Best Mean Effect | Alone (vs Vanilla/Sodium) Mean | MSPT Effect (Stack/Best) | Stack/Best Per-Scenario Breakdown | Notes / Conflicts |
|---:|---|---|---:|---:|---:|---|---|
| 1 | **Sodium 0.9.4** | Installed | +12.93% isolated (`+4.40%` group) | +15.71% | -4.47% | Isolated: Vist `+0.1%` / Cour `+26.4%` / Vill `+16.7%` / Pist `+8.6%` (group removal `-6.4%` vist due to Iris/addons) | Required FAPI; needed by Iris/SodExtra/RSO/BBE/SodiumLeafCulling |
| 2 | **IJWFPS 2.0.0 (Our Mod)** | Installed | +8.16% | +11.22% | -2.31% | Vist `-0.3%±0.7% (n2 NO_IMP)` / Cour `+15.6%±2.5% (n2 HELP)` / Vill `+9.3%±5.2% (n5 HELP)` / Pist `+8.0%±2.7% (n2 HELP)` | Conflicts w/ Moonrise & Particle Core |
| 3 | **Better Block Entities 1.4.1** | New (Modrinth) | **+7.56%** vs Best | +4.37% | +0.82% | Vist `-0.4%` / Cour `+28.6%` / Vill `+2.1%` / Pist `-0.0%` | Requires Sodium; +29.4% courtyard in Best |
| 4 | **CullLeaves 4.1.2** | Installed | +2.74% | +4.59% | +2.05% | Vist `+10.0%±0.6% (n2 HELP)` / Cour `-1.5%±3.0% (n5 NO_IMP)` / Vill `-0.9%±6.5% (n5 NO_IMP)` / Pist `+3.4%±2.0% (n3 HELP)` | Bundles MidnightLib; thins internal leaf layers visually |
| 5 | **Optimized Block Entities 1.2.17** | New (Modrinth) | +2.68% | +2.20% | -2.13% | Vist `-0.7%±0.4% (n2 NO_IMP)` / Cour `+7.9%±6.0% (n2 HELP)` / Vill `+3.4%±5.7% (n5 NO_IMP)` / Pist `+0.1%±1.7% (n2 NO_IMP)` | Smaller block-entity gain than BBE |
| 6 | **ServerCore 1.6.0** | New (Modrinth) | +1.17% | +0.88% | +2.86% | Vist `-0.3%±1.5% (n2 NO_IMP)` / Cour `+2.0%±4.8% (n4 NO_IMP)` / Vill `+4.2%±5.9% (n5 NO_IMP)` / Pist `-1.1%±1.2% (n3 NO_IMP)` | Intrusive tweaks OFF by default |
| 7 | **ModernFix 5.27.21-build.3** | Installed | +0.74% | +2.85% | -5.21% | Vist `+0.2%±0.7% (n2 NO_IMP)` / Cour `+4.6%±2.4% (n2 HELP)` / Vill `-1.1%±5.3% (n5 NO_IMP)` / Pist `-0.8%±1.8% (n4 NO_IMP)` | Also cuts mean heap ~50-90MB vs Vanilla |
| 8 | **ScalableLux 0.3.0-alpha.0.10** | New (Modrinth) | +0.56% | +0.57% | +2.60% | Vist `+0.2%±0.8% (n3 NO_IMP)` / Cour `+0.4%±4.1% (n5 NO_IMP)` / Vill `+1.1%±5.8% (n5 NO_IMP)` / Pist `+0.6%±1.4% (n4 NO_IMP)` | Light engine rewrite; breaks Moonrise |
| 9 | **VMP 0.2.0+beta.7.239** | New (Modrinth) | +0.34% | -1.25% | -5.10% | Vist `+0.1%±0.3% (n2 NO_IMP)` / Cour `-0.4%±4.0% (n5 NO_IMP)` / Vill `+2.6%±4.9% (n5 NO_IMP)` / Pist `-0.9%±2.3% (n2 NO_IMP)` | Server player/entity tracking |
| 10 | **C2ME 0.4.2-alpha.0.159** | New (Modrinth) | +0.32% | -0.59% | +2.89% | Vist `+0.4%±0.3% (n2 NO_IMP)` / Cour `+0.2%±4.1% (n5 NO_IMP)` / Vill `+0.7%±5.7% (n5 NO_IMP)` / Pist `+0.0%±1.7% (n2 NO_IMP)` | Worldgen/chunk I/O threading; breaks Moonrise |
| 11 | **Particle Core 0.3.3** | New (Modrinth) | CRASH | +0.28% | CRASH | Crashed on boot w/ Best | Crashes w/ IJWFPS on Particle.getLightCoords |
| 12 | **AsyncParticles 26.4.2.0** | New (Modrinth) | +0.19% | +1.59% | -2.83% | Vist `-2.7%±0.8% (n3 HURT)` / Cour `+4.0%±4.3% (n5 NO_IMP)` / Vill `+1.1%±5.7% (n5 NO_IMP)` / Pist `-1.7%±1.2% (n3 HURT)` | Hurts vista & piston FPS |
| 13 | **Moonrise 1.3.0** | New (Modrinth) | CRASH | -0.07% | CRASH | Crashed on boot w/ Best | Crashes w/ IJWFPS; -28% Vanilla MSPT; breaks C2ME/ScalableLux |
| 14 | **Alternate Current 1.9.0** | New (Modrinth) | -0.32% | +0.71% | -0.92% | Vist `-0.4%±0.4% (n5 NO_IMP)` / Cour `-1.2%±6.0% (n2 NO_IMP)` / Vill `+1.9%±6.5% (n4 NO_IMP)` / Pist `-1.6%±1.2% (n3 HURT)` | Alters redstone dust update order |
| 15 | **Dynamic FPS 3.11.11** | Installed | -0.47% | +0.32% | -0.53% | Vist `+0.5%±0.6% (n2 NO_IMP)` / Cour `-1.8%±2.1% (n5 NO_IMP)` / Vill `-0.2%±6.3% (n5 NO_IMP)` / Pist `-0.3%±1.9% (n3 NO_IMP)` | Background/idle limiter; 0% active penalty |
| 16 | **ImmediatelyFast 1.18.0** | Installed | -0.48% | +0.51% | -0.49% | Vist `+0.3%±0.6% (n2 NO_IMP)` / Cour `+0.7%±2.3% (n5 NO_IMP)` / Vill `-2.6%±7.0% (n5 NO_IMP)` / Pist `-0.4%±1.9% (n4 NO_IMP)` | Covered in stack by Sodium+IJWFPS |
| 17 | **Sodium Leaf Culling 2.0.0** | New (Modrinth) | -0.99% | +1.73% | +1.23% | Vist `-3.7%±1.2% (n2 HURT)` / Cour `-0.5%±6.0% (n2 NO_IMP)` / Vill `+3.0%±5.0% (n5 NO_IMP)` / Pist `-2.9%±1.4% (n3 HURT)` | Needs TxniLib+SodOptAPI; swaps out CullLeaves |
| 18 | **Reese's Sodium Options 2.2.9** | Installed | -1.03% | -0.12% | -0.46% | Vist `-0.1%±0.6% (n2 NO_IMP)` / Cour `-1.5%±3.5% (n5 NO_IMP)` / Vill `-1.1%±5.2% (n5 NO_IMP)` / Pist `-1.5%±1.9% (n4 NO_IMP)` | UI mod; requires Sodium |
| 19 | **Cull Fewer Leaves 1.1.3** | New (Modrinth) | -1.31% | +2.52% | +0.08% | Vist `-4.5%±0.4% (n2 HURT)` / Cour `+0.5%±6.0% (n2 NO_IMP)` / Vill `+1.0%±8.9% (n4 NO_IMP)` / Pist `-2.1%±1.2% (n3 HURT)` | Swaps out CullLeaves; breaks MoreCulling |
| 20 | **FerriteCore 9.0.0** | Installed | -1.45% | +0.02% | -0.55% | Vist `+0.3%±0.6% (n2 NO_IMP)` / Cour `-2.2%±2.4% (n5 NO_IMP)` / Vill `-3.5%±6.7% (n5 NO_IMP)` / Pist `-0.3%±2.1% (n4 NO_IMP)` | Heap/RAM structure optimizer |
| 21 | **BadOptimizations 3.0.2** | Installed | -1.47% | +0.18% | +0.06% | Vist `+0.5%±0.6% (n2 NO_IMP)` / Cour `-2.0%±2.5% (n5 NO_IMP)` / Vill `-3.5%±5.8% (n5 NO_IMP)` / Pist `-0.9%±1.8% (n4 NO_IMP)` | Mixes into lightmap/biome/sky |
| 22 | **Lithium 0.27.0** | Installed | -1.50% | +0.93% | +30.04% | Vist `+0.3%±0.4% (n4 NO_IMP)` / Cour `-2.4%±2.0% (n4 HURT)` / Vill `-3.2%±6.1% (n5 NO_IMP)` / Pist `-0.8%±1.8% (n4 NO_IMP)` | Cuts server MSPT -25.7%..-30.0% |
| 23 | **Ixeris 4.7.0** | Installed | -1.71% | -0.48% | -0.31% | Vist `-0.2%±0.6% (n2 NO_IMP)` / Cour `-3.2%±2.5% (n5 HURT)` / Vill `-2.2%±5.8% (n5 NO_IMP)` / Pist `-1.3%±1.9% (n4 NO_IMP)` | Off-thread GLFW polling |
| 24 | **EntityCulling 1.12.3** | Installed | -1.92% | -1.16% | -1.91% | Vist `+0.1%±0.6% (n2 NO_IMP)` / Cour `-3.9%±3.3% (n3 HURT)` / Vill `-3.1%±6.3% (n5 NO_IMP)` / Pist `-0.8%±2.1% (n5 NO_IMP)` | Hurts when all entities are visible (open courtyard) |
| 25 | **Krypton 0.3.3** | Installed | -2.21% | +2.85% | +0.31% | Vist `+0.5%±1.5% (n3 NO_IMP)` / Cour `-2.9%±2.4% (n3 HURT)` / Vill `-6.0%±5.8% (n5 HURT)` / Pist `-0.5%±1.9% (n4 NO_IMP)` | Multiplayer Netty stack optimization |
| 26 | **MoreCulling 1.10.0-beta.1** | Installed | -2.23% | +1.88% | -0.97% | Vist `+0.5%±0.6% (n2 NO_IMP)` / Cour `-3.3%±2.7% (n5 HURT)` / Vill `-4.7%±6.2% (n5 NO_IMP)` / Pist `-1.4%±1.9% (n4 NO_IMP)` | Needs Cloth Config; breaks Cull Fewer Leaves |
| 27 | **Sodium Extra 0.9.9** | Installed | -2.90% | -0.75% | -0.70% | Vist `-1.8%±0.6% (n3 HURT)` / Cour `-3.0%±2.7% (n5 HURT)` / Vill `-4.5%±5.2% (n5 NO_IMP)` / Pist `-2.3%±1.8% (n4 HURT)` | Requires Sodium; conflicts w/ Chloride |
| 28 | **Iris 1.12.4 (shaders OFF)** | Installed | -5.78% | -5.67% | +0.03% | Vist `-4.2%±0.6% (n2 HURT)` / Cour `-6.6%±2.8% (n2 HURT)` / Vill `-8.2%±6.2% (n5 HURT)` / Pist `-4.1%±2.7% (n2 HURT)` | Requires Sodium; shaders OFF cost |

## 4. Installed Stack Dependency Map & Non-Optimization Mods (20 JARs in `Main`)

- **Required base:** `fabric-api-0.169.4+26.4.1.jar` (needed by `Sodium`, `EntityCulling`, `MoreCulling`, `Dynamic FPS`).
- **Sodium addon group (tested together & separately):** `sodium-fabric-0.9.4+mc26.4.jar` is required by `iris-fabric-1.12.4+mc26.4.jar`, `sodium-extra-fabric-0.9.9+mc26.4.jar`, and `reeses-sodium-options-fabric-2.2.9+mc26.4.jar`.
- **Cloth Config dependency:** `moreculling-fabric-26.4-1.10.0-beta.1.jar` requires `cloth-config-fabric-26.4.173.jar` (`0` mixins).
- **Bundled MidnightLib:** `cullleaves-fabric-4.1.2+26.4.jar` embeds `midnightlib-1.10.0+26.4-fabric.jar` via JiJ.
- **Excluded utility/cosmetic mods (mixin-verified):** `fast-ip-ping-v1.0.13-mc26.4.jar` (server ping DNS/address lookup mixins only) and `scoreboard-scale-1.0.3+mc26.4.jar` (scoreboard HUD scaling mixin only).

## 5. Recommended Final Stack, Removals, Parity & Confirmed Conflicts

- **Recommended Optimal Stack (`cand_best_bbe`, 7 JARs):**
  1. `fabric-api-0.169.4+26.4.1.jar` (required baseline)
  2. `sodium-fabric-0.9.4+mc26.4.jar` (`+12.93%` isolated stack / `+15.71%` solo)
  3. `ijwfps-2.0.0+mc26.4.jar` (**essential:** `+22.03%` Courtyard, `+17.50%` Villager, `+6.44%` Piston directly inside this exact final stack; `NO_IMPACT` on Vista)
  4. `bbe-fabric-1.4.1+mc26.4.jar` (new — **`+28.58%`** on Courtyard over `best_installed` at n=4/5, pushing Courtyard from `435.4` Vanilla -> **`875.5` FPS = 2.01x**)
  5. `lithium-fabric-0.27.0+mc26.4.jar` (`-25.7%` to `-30.0%` server `MSPT` reduction)
  6. `modernfix-5.27.21-build.3.jar` (`+4.6%` Courtyard / `+7.1%` solo, lower mean heap)
  7. `cullleaves-fabric-4.1.2+26.4.jar` (`+10.0%` Vista / `+3.4%` Piston; **parity note:** visually thins internal leaf layers in forest trees — omit for strict 100% vanilla foliage)
  - *Optional utility mods with `NO_IMPACT` active cost:* `FerriteCore 9.0.0` (extra static RAM savings in heavy packs) and `Dynamic FPS 3.11.11` (power savings when tabbed out, `NO_IMPACT` while active).
- **Recommended Removals from `Main`:** `Iris` (unless actively running shaders — costs `-4.1%` to `-8.2%` even with shaders off), `Sodium Extra` (`-2.90%` stack drain), `Reese's Sodium Options` (`NO_IMPACT` UI add-on), `EntityCulling` (`-3.9%` in all-visible open Courtyard; only helps behind solid walls), `MoreCulling` (`-3.3%` in stack Courtyard despite helping Vanilla alone), `Ixeris` (`-3.2%` Courtyard / `-4.5%` Villager solo), `Krypton` (`-2.9%` Courtyard / `-6.0%` Villager in stack singleplayer), `ImmediatelyFast` (`NO_IMPACT` alongside `Sodium + IJWFPS`), `BadOptimizations` (`NO_IMPACT` in stack, `-6.3%` Villager solo).
- **Confirmed Conflicts / Crashes & Exclusions:**
  - **Runtime crash (`Best + Particle Core 0.3.3`):** `ParticleBrightnessCacheMixin` (`particle_core`) collides with `IJWFPS` `ParticleLightCacheMixin` on `Particle.getLightCoords(F)I` at priority `1000`.
  - **Runtime world-load failure (`Best + Moonrise 1.3.0`):** `IJWFPS` `ClimateRTreeNodeMixin` (`protected @Overwrite distance`) violates visibility against `Moonrise` (`public` target on `Climate$RTree$Node`), aborting biome registry loading (Safe Mode prompt).
  - **Declared JAR breaks (`fabric.mod.json` / Modrinth):** `Moonrise` breaks `C2ME`, `ScalableLux`, `Starlight`, `NotEnoughCrashes`; `Cull Fewer Leaves 1.1.3` breaks `MoreCulling`; `Chloride 2.0.3` breaks `Sodium Extra` & `Reese's Sodium Options`.
  - **Platform / Vanilla-Parity Exclusions:** `Slipstream` & `GLA` (macOS only); `Distant Horizons`, `Let Me Despawn`, `Despawn Tweaks` (alter vanilla render distance / mob despawn mechanics); `Alternate Current` (alters vanilla redstone dust order & scored `-1.6%` Piston / `NO_IMPACT` overall).
  - **Visual Parity Check (`vanilla_fapi` vs `cand_best_bbe` screenshots):** Chests, signs (with text), banners, campfires, hoppers, slime blocks, pistons, and lamps in `courtyard` & `piston_redstone` rendered identically; only `CullLeaves` visibly hollowed interior leaf faces in `vista`.
