# Optimizations — Client Main Loop & Scheduling (D2)

Features in Domain `D2` (`d2`) eliminate frame-time hitches and OS thread starvation on constrained CPUs without altering game rendering, mechanics, or audio.

---

## `threading.core_priority_arbiter`

> **Quick Summary (Plain English):** Fixes Minecraft's `availableProcessors() > 4` bug that left the Render thread at normal priority on 4-core PCs, establishes a strict priority ladder (`Render > Server > Async Cull > Background Workers`), and applies Windows ThreadPowerThrottling (`HighQoS` for Render, `EcoQoS` for background workers).

| Property | Value |
|---|---|
| **Feature ID** | `threading.core_priority_arbiter` |
| **Domain / Risk Band** | `D2` (`d2`) · `R1` (**`V5-RFC-001`**, V5 Milestone M1) |
| **Environment** | Common + Client |
| **Companion Conditions** | Always active (Vanilla and Modded) |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
`Minecraft.run()` and `MinecraftServer.spin()` guard priority elevation with `if (Runtime.getRuntime().availableProcessors() > 4)`. On 4-core systems, the Render thread stays at `NORM_PRIORITY` (5) alongside the integrated server, `Util.BACKGROUND_EXECUTOR` (`Worker-Main-*`), and unbounded `IO-Worker-*` threads.

### Why That Is Slow
On 4-core CPUs, background worldgen and I/O threads run at equal OS priority to the Render thread, preempting frame submission and causing frequent `>16.7 ms` and `>33.3 ms` hitches even with `0 ms` ZGC pauses.

### How IJWFPS Improves It
1. On constrained CPUs (`<= 8` logical processors), elevates the Render thread to `Thread.MAX_PRIORITY` (10) and opts it out of Windows power throttling (`StateMask = 0`) via `WindowsThreadQoS`, while leaving high-core (`> 8` CPU) systems completely untouched (pure no-op).
2. Sets the server thread to priority `6` on `<= 6` cores (strictly below Render and above workers) and lowers `Util.BACKGROUND_EXECUTOR` and `Util.IO_POOL` workers to `Thread.MIN_PRIORITY` (1) with Windows `EcoQoS` (`StateMask = 1`) on `<= 8` cores.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d2_loop/core_priority_arbiter/MinecraftPriorityMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d2_loop/core_priority_arbiter/MinecraftPriorityMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d2_loop/core_priority_arbiter/MinecraftServerPriorityMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d2_loop/core_priority_arbiter/MinecraftServerPriorityMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d2_loop/core_priority_arbiter/UtilExecutorPriorityMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d2_loop/core_priority_arbiter/UtilExecutorPriorityMixin.java)
- **Core Policy & Native Adapter:** [`src/main/java/com/ijwfps/core/v5/ThreadBudgetPolicy.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/v5/ThreadBudgetPolicy.java), [`src/main/java/com/ijwfps/bridge/v5/WindowsThreadQoS.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/v5/WindowsThreadQoS.java).
- **Covering Tests:** [`src/test/java/com/ijwfps/v5/M1ThreadBudgetTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/v5/M1ThreadBudgetTest.java).

</details>
