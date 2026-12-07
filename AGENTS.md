# AGENTS.md — JDosBoxRemastered

Project-specific companion to the global `AGENTS.md`. Branching, commit shape
(TDD; bugfix = two commits; feature = green commits; maintenance = one),
short commit messages and the no-merge rule are defined there. This file only
adds what is specific to this repository.

## What this is

JDosBoxRemastered is a fork of [JDosBox](http://sourceforge.net/p/jdosbox): a
DOS emulator in Java that emulates x86 CPUs plus DOS, BIOS and Win16/Win32 APIs.

`rework` — the branch this worktree tracks — is the active development branch
(21 commits ahead of `master`, which it fully contains; there is no `main`). It
is a modernization branch (Java 8→17, Maven wrapper, de-wildcarded imports,
formatter pass, GUI split, `State`/`DebugListener` extraction), **not** a
package restructure. Do not "clean up" or reorganize the package layout.

## Build and run

The Maven wrapper pins Maven 3.3.3. The pom targets Java 17
(`maven.compiler.source/target = 17`); the host JDK may be newer (it is 25
here), and no toolchain enforces 17.

| Task | Command |
|------|---------|
| Compile (offline works) | `./mvnw -o compile` |
| Package | `./mvnw package` |
| Run | `java -jar target/jdosbox-1.0-SNAPSHOT-jar-with-dependencies.jar` |
| PCap forwarder | `java -jar target/jdosbox-1.0-SNAPSHOT-jar-with-dependencies.jar -pcap <nic> [-pcapport <port>]` |

`package` runs `maven-assembly-plugin`, producing a runnable
`jar-with-dependencies` whose main class is `jdos.gui.MainFrame`. There is no
checkstyle, spotless, `.editorconfig` or CI workflow.

## Tests

The default test phase runs **zero** tests: existing classes are named
`testFPU`, `testGrp2`, `testHeap`, … which do not match surefire's
`*Test`/`Test*` defaults.

```bash
./mvnw test -Dtest='test*' -DfailIfNoTests=false
```

- JUnit 3 style (`extends TestCase`) on JUnit 4.13.2 / surefire-junit4.
- Tests live under `src/test/java/jdos/{cpu/instructions,win/kernel,win/util}`.
- No integration tests.
- Known-failing baseline — not regressions; do not "fix" these as part of
  unrelated work:

| Test | Symptom |
|------|---------|
| `jdos.win.kernel.testHeap` | 4 errors: `PageFaultException` in `Paging` during `setUp` |
| `jdos.cpu.instructions.testFPU` | 4 assertion failures in the F32Com soft-float path |
| `jdos.cpu.instructions.testPrefix_66_0f` | 1 failure: surefire "No tests found" — the class body is empty, so this is not a broken assertion |

Baseline when run properly: 305 run, 296 passing, 9 failing units in 3 classes
(4 errors + 5 failures). The same counts reproduce on `master`, so the baseline is
inherited from the fork and branch-independent — not introduced by `rework`.

## Formatting

`.ide/formatter.xml` and `.ide/cleanup.xml` define the style: 4-space
indentation, spaces (no tabs), 120-column line split. Nothing enforces it in the
build. Match surrounding code and **do not reformat lines you did not change** —
`rework` already contains formatter churn; more adds noise to every diff.

- Do not reintroduce wildcard imports. On JDK 25 `master` does not compile at all —
  `import java.io.*` plus `import jdos.hardware.*` make `IO` ambiguous, because JDK 25
  added `java.io.IO` (colliding with `jdos.hardware.IO`); `rework` builds only with explicit imports.

## Architecture

All source is under `src/main/java`. Entry point: `jdos.gui.MainFrame.main`,
which starts `MainBase` on a separate "Main Thread".

| Package | Responsibility |
|---------|----------------|
| `jdos` | `Dosbox` bootstrap, global config and main-loop glue |
| `jdos.gui` | AWT/Swing front-end, render panel, window/key adapters, `MainBase` |
| `jdos.dos` | DOS layer: file/memory/PSP/MCB/FCB, `DriveManager`, `drives/` |
| `jdos.ints` | BIOS/interrupt services: `Bios*`, `Int10*`, `Mouse`, `XMS`, `EMS` |
| `jdos.win` | Win16/32 API emulation (largest area): `builtin/{user32,kernel32,gdi32,directx,…}`, `kernel`, `system`, `loader/winpe`, `controls`, `utils` |
| `jdos.cpu` | x86 core: `CPU`, `Core*` (`core_dynamic` JIT, `core_normal`, `core_switch`), `Paging`, `Modrm`, `Instructions`, `CPU_Regs`, `State` |
| `jdos.hardware` | Emulated devices: VGA, `Memory`, DMA, PIC, timer, Sound Blaster/Adlib, NE2000, IPX, keyboard, CMOS; `qemu`, `mame`, `pci`, `serialport` |
| `jdos.host` | Host networking: pcap/user ethernet, `router/` |
| `jdos.shell` | DOS shell and batch processing |
| `jdos.misc` | `Cross` (paths), `Log`, messages, config/`setup` menus |
| `jdos.util` | Primitives (`Ptr*`, `*Ref`), `FileIO*`, `BitUtils`, `LRUCache` |
| `jdos.debug` | `Debug`, `DebugListener`, `Debug_gui` tracing hooks |
| `jdos.sdl` | `GUI` interface and `JavaMapper` key binding |
| `jdos.fpu` | x87 `FPU` and `SoftFPU` |
| `jdos.types` | Enums: machine type, SVGA cards, log types/severities |

Layering: `gui` → `dos`/`ints`/`win` → `cpu` → `hardware`/`host`.
`javazoom/jl/decoder` is a vendored JavaLayer MP3 decoder — third-party; leave it
alone unless the task is specifically about MP3 playback.

## Emulator-specific constraints

- Machine state is process-wide **static mutable state** (`CPU_Regs` registers,
  `Memory`, `Paging` tables). `State` is a small package-private snapshot used by
  `Core_full`, not a per-instance object graph. Code and tests must explicitly
  initialise/reset the relevant subsystems; assuming independent instances breaks.
- Native dependencies: `jnetpcap` (from the Clojars repository) needs libpcap at
  runtime; `jnativehook` registers a global native keyboard hook
  (`JDOSWindowAdapter`). Failures there are environment/native issues, not logic bugs.
- Config is written to `Cross.CreatePlatformConfigDir()` →
  `$PWD/.dosbox/dosbox-0.74.conf` when `Dosbox.allPrivileges` is set (it defaults
  to true); `.dosbox` is gitignored. `MainFrame.saveFramePosition()` persists the
  window location into it.
- The UI stack is AWT/Swing (`JFrame`, `SwingDispatchService` for native events),
  not a separate toolkit.

## Fragile areas — do not break

- `DebugListener` / `Debug` tracing hooks (opcode execution, file reads, load
  events) are recent; `execution_end` and the empty-listener fix are still settling.
- The config-file creation path (`Cross`, `MainBase`, `MainFrame.saveFramePosition`).
- Keyboard handling moved to `jnativehook` (`Main`, `JavaMapper`,
  `JDOSWindowAdapter`) over several WIP commits.
- Clean shutdown is WIP: `e208887` removed `System.exit(0)` from the window-closing
  handler. Verify shutdown manually after touching it.

When a pre-existing failure or limitation is unrelated to your change, report it
instead of silently fixing or working around it.
