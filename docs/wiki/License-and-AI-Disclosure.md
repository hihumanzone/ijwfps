# License & AI Disclosure

---

## License (MIT)

**I Just Want FPS (`IJWFPS`)** is open-source software licensed under the **MIT License**. The canonical license file lives in the repository root at [`LICENSE`](https://github.com/hihumanzone/ijwfps/blob/main/LICENSE) and is bundled inside every release JAR as `LICENSE_ijwfps`.

```text
MIT License

Copyright (c) 2026 IJWFPS Contributors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

### What This Means in Practice
- **Permitted:** You may use IJWFPS in modpacks, servers, and personal or commercial projects, study the code, fork it, and redistribute modified or unmodified versions.
- **Condition:** Retain the copyright notice and MIT permission notice in copies or substantial portions of the software.
- **Warranty:** Provided "as is", without warranty of any kind.

---

## Note on AI Use

> Almost all of the code in this project was written with AI. Humans defined the goals and design, reviewed the code between sessions, and studied the project thoroughly. Every change and addition was benchmarked and tested to confirm that it improves performance without side effects, including parity checks against vanilla. This is not blind AI output — the mod was built with real effort and care, using AI as a tool to make something good.

### How Development & Verification Actually Work
- **Human-Driven Goals & Review:** Every major phase (profiling methodology, zero-config policy, strict 1:1 vanilla parity constraint, compatibility override design, and release approval) was directed, inspected, and play-tested by humans.
- **Evidence-First Engineering:** Before any optimization ships in `4.0.0`, it must pass microbenchmark screening, real in-game interleaved benchmarks (`Kalibera-Jones` bootstrap confidence intervals), and all 5 differential parity layers (see [Vanilla Parity & Safety](Vanilla-Parity-and-Safety)).
- **Honest Pruning:** Ideas that fail to deliver measurable gains or introduce risk are cut—for example, `3.5.0` removed over half of the V3 mixin classes after a forensic audit, and `4.0.0` retired `11` prototypes during M1–M6 rather than shipping speculative code (see [Rejected & Retired Ideas](Rejected-and-Retired-Optimizations)).
