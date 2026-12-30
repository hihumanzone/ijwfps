# Building & Contributing

This guide covers building **IJWFPS** from source, running the full test and static-analysis suite, benchmarking optimizations with JMH and `benchJar`, and keeping the wiki synchronized when code changes.

---

## Prerequisites

- **Java 25 JDK** (configured via Gradle Java Toolchain in [`build.gradle`](https://github.com/hihumanzone/ijwfps/blob/main/build.gradle)).
- **Git** (no local Gradle installation needed—use the included `./gradlew` / `.\gradlew.bat` wrapper).

---

## Building From Source

Clone the repository and run the full verification + build pipeline:

```powershell
# Windows (PowerShell)
.\gradlew.bat check build
```

```bash
# Linux / macOS
./gradlew check build
```

- Built release JARs are written to `build/libs/` (for example, `build/libs/ijwfps-5.0.1+mc26.4.1.jar`).
- Compilation enforces `-Xlint:all,-processing,-serial,-classfile` on Java `25`.

---

## Gradle Tasks & Automated Quality Gates

| Task | Purpose |
|---|---|
| `check` | Runs all JUnit 5 + `jqwik` tests, `WikiSyncHygieneTest`, SpotBugs (`4.10.2`), Spotless formatting checks (`8.12.0`), and Fabric `:validateAccessWidener`. |
| `spotlessApply` | Auto-formats all Java source files to project style before `check`. |
| `jar` | Builds the clean production release JAR (with `LICENSE_ijwfps` bundled and constant-false `FeatureFilterHook`). |
| `benchJar` | Builds an ablation JAR weaving `src/bench/java` toggle hooks for automated ON/OFF benchmarking (**never shipped as a release**). |
| `jmh` | Runs OpenJDK JMH microbenchmarks from `src/jmh/java` (`-PjmhInclude=<regex>` to filter). |

### Test Suite Overview (`src/test/java/com/ijwfps/` & `src/jcstress/`)

IJWFPS ships **`106` automated tests** across `28+` JUnit 5 & `jqwik` test classes plus JCStress concurrency tests:
- **Registry, Bytecode, Finality & Wiki Hygiene:** [`RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java) (`1:1` `ijwfps.mixins.json` ↔ `FeatureRegistry` parity, companion version-range guards, external override precedence/cascade, zero bench hooks in production `.class` bytecode), [`BytecodeSizeAndFinalityGateTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/v5/BytecodeSizeAndFinalityGateTest.java) (enforcing `< 325 B` HotSpot C2 `FreqInlineSize` on V5 hot methods and zero new mutable access wideners), and [`WikiSyncHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/WikiSyncHygieneTest.java) (code-to-wiki parity).
- **Object Layout & Memory:** [`CoreObjectLayoutTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/CoreObjectLayoutTest.java) (OpenJDK JOL layout assertions, e.g., `IjwfpsSmallTagMap` `<= 32 B`).
- **V5 Engine & Concurrency Suites:** `M1ArbiterAndSafetyTest`, `M2EngineTests`, `M3EngineTests`, `M4EngineTests`, `M5EngineTests`, plus ARM64 `JCStress` tests in `src/jcstress/` executed via `.github/workflows/v5-ci.yml`.
- **V4 Subsystem Parity Suites:** `DescriptorCacheTest`, `FramebufferCacheTest`, `DynamicGpuDataWriteTest`, `M1FeaturesParityTest`–`M6FeaturesParityTest`, `CompoundTagSmallMapParityTest`, `OreFeatureScratchTest`, `PerlinNoiseParityTest`, `SmearedPerlinParityTest`, `XoroshiroFastMathParityTest`, `WorldgenStructuresParityTest`, `VertexConsumerMathParityTest`, `Tier1To3ParityTest`, `DifferentialPropertiesTest`, and `SanityTest`.

---

## Contributing an Optimization

IJWFPS follows an **evidence-first, strict 1:1 vanilla parity** engineering process:

1. **Declare in `FeatureRegistry`:** Add a `FeatureDef` in [`FeatureRegistry.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/registry/FeatureRegistry.java) with exact `Domain`, `RiskBand`, `mixins`, `dependsOn`, `requiresMods`/`conflictsWith`, and `supportedModRange` (if targeting a companion mod).
2. **Keep Logic Pure & Testable:** Place algorithms, caches, and data structures in `com.ijwfps.core.*` with narrow `com.ijwfps.bridge.*` interfaces so mixins remain thin and easy to review.
3. **Prove Parity & Gain:** Add JUnit/`jqwik` parity tests, run JMH microbenchmarks (if applicable), and measure real in-game interleaved benchmarks on an idle machine (comparing against the full companion stack, not just vanilla).
4. **Update the Wiki in the Same PR:** Document the feature in its domain page (`docs/wiki/Opt-*.md`) and `docs/wiki/Feature-Index.md` following the standard template (Simple Overview → How Vanilla Behaves → Why That Is Slow → How IJWFPS Improves It → Technical Depth → Measured Impact).

---

## How the Wiki Stays in Sync With Code

All GitHub Wiki pages are maintained as **Docs-as-Code** inside `docs/wiki/` in the main repository:

1. **Automated Test Gate (`WikiSyncHygieneTest`):** Every `.\gradlew.bat check` mechanically checks that:
   - `100%` of features in `FeatureRegistry.all()` are documented in their domain `Opt-*.md` page and listed in `Feature-Index.md` (no missing or retired phantom features).
   - `100%` of mixins in `ijwfps.mixins.json` are cited in their owning feature's documentation.
   - `100%` of internal wiki links (`[Text](Page-Slug)`) and cited `src/main/java/...` / `src/test/java/...` source paths resolve cleanly.
   - Companion version-range constants and declared `breaks` match `FeatureRegistry.java` and `fabric.mod.json`.
2. **Automatic GitHub Actions Sync (`.github/workflows/sync-wiki.yml`):** Every push to `main` touching `docs/wiki/**` automatically publishes the updated pages to `hihumanzone/ijwfps.wiki.git` with zero manual copy-pasting.
