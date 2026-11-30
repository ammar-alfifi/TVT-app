# TVT-app — agent rules

Android/Kotlin/Compose app (package `com.alfifi.tvtracker`, minSdk 24, 18 modules, Gradle 9.5).
These rules bind every agent working in this repository. They are enforced by the gates below, not by good intent.

## Gates

Run from the repo root. The environment variables are mandatory — without them KSP emits Arabic-Indic digits
and `TvDatabase_Impl` fails to compile.

```
LC_ALL=C.UTF-8 JAVA_HOME=$HOME/.local/share/jdk/current ANDROID_HOME=$HOME/Android/Sdk \
  ./gradlew detekt testDebugUnitTest :app:assembleDebug
```

- **Fast loop while developing** (seconds, not minutes):
  `./gradlew :feature:x:compileDebugKotlin :feature:x:testDebugUnitTest --tests "*SomethingTest*"`
- Run the **full gate exactly once per card**, at the end, as the acceptance evidence.
- **Foreground, one call, `timeout=900`.** Never start a build in the background and poll it; a 180 s wait loop
  costs more than the build.
- `--rerun-tasks` only on that single final run (it rebuilds all 18 modules, ~10 min). Never `--offline`.
- Keep the Gradle daemon alive between runs.

## Definition of done

A card is done when the full gate is green **and** the behavior was exercised on the running app when the change
touches UI, gestures, layout, RTL or notifications. Unit tests have repeatedly missed Compose gesture defects
here (swipe-to-read loop, dead undo) that only the emulator exposed.

Emulator: AVD `tvt35`, debug package `com.alfifi.tvtracker.debug`. Emulator install is permitted; physical
devices are not. Drive it through `scripts/emu.sh` (boot/install/launch/dump/tap/shot) — playbook in
`docs/EMULATOR.md`; a UI claim needs a quoted `dump`/`texts` line or a `build/emu/` screenshot path.

## Architecture rules

- **One canonical implementation per business concept.** Introducing a new standard means migrating every
  caller and deleting the replaced implementation in the same commit. Two parallel systems are never acceptable.
- **Deletion test before adding an abstraction**: if removing the layer would spread its complexity to callers,
  keep it; if removing it makes things simpler, delete it. Passing layers and leaky wrappers fail this test.
- **Locality of change**: changing one business concept must touch one logical place. If it requires edits in
  more than ~5 unrelated files, that coupling is the defect — report it instead of patching around it.
- **No `feature:*` → `feature:*` dependencies.** Shared behavior goes to `core:*`. `core:*` never depends on
  `app` or `feature:*`.
- **Enforceable over documented**: when a rule matters, express it as a detekt rule, lint check, architecture
  test, or contract test rather than a comment. A rule that cannot be checked will regress.
- Read `docs/` before changing product behavior; it holds the decisions that are not visible in code.

## Forbidden without explicit user approval

`git push`, merging to `main`, tagging, releasing, publishing, installing on a physical device, recursive
deletes, editing shell/system configuration, printing or writing secrets or keystore material.

## Traps

- `LC_ALL=C.UTF-8` is required (see above). The visible symptom is a KSP failure on `TvDatabase_Impl`, not a
  locale warning.
- `JAVA_HOME` must be `~/.local/share/jdk/current` (JDK 21). System `java` is newer and not the launcher here.
- `minSdk 24`, RTL-first UI, Arabic text expansion and MIUI quirks are real constraints. Do not "clean up"
  workarounds that exist for them — check the git history first.
- `git status` will be dirty: agents work directly in the tree. Read the diff before assuming a file is yours.
- The app has a detekt baseline. Do not grow it; shrink it when touching a file listed there.

## Conventions

- Conventional commits with an Arabic scope: `feat(الإشعارات): ...`, `fix(الملف): ...`, `تحسين(...)`, and
  `merge(...)` for merges. One logical change per commit.
- User-facing strings are Arabic and live in `strings.xml`; no hardcoded Arabic in composables.
- Report to the user in Arabic. Code, comments, and commit bodies stay in the project's existing style.

## Honesty

Never report a gate as passing without quoting its real output. If a check could not run, say so in one line.
When an action broke something or changed data unexpectedly, state it in the first line of the report.
