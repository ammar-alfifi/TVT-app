# TVT-app — agent rules

Android/Kotlin/Compose app (`com.alfifi.tvtracker`, minSdk 24, 18 modules, Gradle 9.5, RTL Arabic-first,
offline-first). These rules bind every agent working in this repository. They are enforced by the gates and
tests below, not by good intent.

## Read before acting

Start every task by reading this file, then the documents that own the area you are touching:

| Area | Source of truth |
|---|---|
| What exists | Code + `git log` (never treat a doc as proof of implementation) |
| Roadmap, scope, contracts, open release debt, legal/data-source notes | `docs/PLAN.md` |
| Visual rules: tokens, components, states, RTL | `docs/DESIGN_SYSTEM.md` |
| Every user-facing Arabic/English string | `docs/TERMS.md` (`TerminologyTest` rejects violations) |
| Emulator driving and on-device proof | `docs/EMULATOR.md` |
| Spoiler-protection contract and remaining work | `docs/plans/SPOILER_PROTECTION.md` |
| Current notifications contract | `docs/plans/NOTIFICATIONS.md` |
| «مختار لك» thresholds | `docs/RECOMMENDATIONS.md` (`RecommendationPolicyTest`) |

Only the documents listed here (and `docs/play/*` for release assets) are authoritative; deleted research/
review plans live in Git history and are not a source of truth.

## Skills (discovery hints, not new rules)

| Skill | Use when |
|---|---|
| `.agents/skills/code-improvement` | تحسين/إصلاح/تدقيق/خطة على TVT-app |
| `.agents/skills/emulator-testing` | أي تغيير يمس واجهة/RTL/إشعارات/هجرة Room (إثبات على المحاكي) |
| `.agents/skills/ponytail` | طلب «أبسط حل/YAGNI» أو مراجعة هندسة زائدة — لا يلغي بوابات القبول |

A skill never overrides this file or the documents above. On terminology, `docs/TERMS.md` wins over the
`ux-araby` skill — in particular R5 (Western digits 0–9, `latn`) beats its «numeral style is the writer's
call» guidance.

If docs and code disagree, report the contradiction; do not silently pick one.

## Working contract

- **Acceptance before editing.** For any non-trivial task state — briefly, in the task notes or first reply —
  the goal, scope/allowed files, non-goals, acceptance proof (command/test/screen), and any hard constraint.
  If the user asked for a **plan only**, or said **do not execute / don't edit**, produce the plan/analysis
  and change nothing.
- **Code is not sacred.** If a screen or feature is structurally wrong, rebuild it cleanly instead of layering
  patches. Working behavior outside the requested change is not yours to rewrite.
- **No silent deviations.** Do not change unrelated behavior, layout, strings, schema, or public contracts.
  If a deviation is genuinely required, state it explicitly in the report and why.
- **Decisions.** Resolve small non-blocking choices yourself (pick the measured/default option and record it).
  Do not guess on destructive, product, privacy, or architecture decisions: ask one consolidated numbered
  question set once, then wait. Do not ask again what the code/docs already answer.
- **Finish the whole card.** Partial work must be reported as partial, with the exact remaining items.
  "Done" means verified, not attempted.
- **Reference-driven UX work.** When asked to compare with competitors or use REA, inspect and summarise what
  the user sees, then design against the app's own design system. Copy neither competitor assets, logos,
  text, nor external-site URLs/watermarks into the app or exported images.

## Gates

Run from the repo root. The environment variables are mandatory on **every** Gradle invocation — without
them KSP emits Arabic-Indic digits and `TvDatabase_Impl` fails to compile.

```
LC_ALL=C.UTF-8 JAVA_HOME=$HOME/.local/share/jdk/current ANDROID_HOME=$HOME/Android/Sdk \
  ./gradlew detekt testDebugUnitTest :app:assembleDebug
```

- **Fast loop while developing** (seconds, not minutes):
  `LC_ALL=C.UTF-8 JAVA_HOME=$HOME/.local/share/jdk/current ANDROID_HOME=$HOME/Android/Sdk ./gradlew :feature:x:compileDebugKotlin :feature:x:testDebugUnitTest --tests "*SomethingTest*"`
- Run the **full gate exactly once per card**, at the end, as the acceptance evidence.
- **Foreground, one call, `timeout=900`.** Never start a build in the background and poll it; a 180 s wait loop
  costs more than the build.
- `--rerun-tasks` only on that single final run (it rebuilds all 18 modules, ~10 min). Never `--offline`.
- Keep the Gradle daemon alive between runs.
- Do not run Gradle in parallel with another agent unless the task explicitly partitions modules; daemon
  contention costs more than it saves.

## Definition of done

A card is done when the full gate is green **and** the behavior was exercised on the running app when the change
touches UI, gestures, layout, RTL, notifications, or sharing/export. Unit tests have repeatedly missed Compose
defects here (swipe-to-read loop, dead undo) that only the emulator exposed.

Emulator: AVD `tvt35`, debug package `com.alfifi.tvtracker.debug`. Emulator install is permitted; physical
devices are not. Drive it through `scripts/emu.sh` (boot/install/launch/dump/tap/shot) — playbook in
`docs/EMULATOR.md`. A UI claim needs a quoted `dump`/`texts` line, `sides` assertion, `check` line, or a
`build/emu/` screenshot/frame path. Keep evidence files unless the user asks to delete them.

Specific proofs, not optional:
- notification changes → `scripts/emu.sh notify` and quote the `NotificationRecord` line;
- RTL changes → `scripts/emu.sh sides` with explicit assertions;
- Room schema/migration/query changes → `scripts/emu.sh androidtest <module>` after the gate;
- visual before/after/undo → `scripts/emu.sh compare` plus a quoted `texts` line.

## Product invariants

- **Arabic + RTL first.** User-facing strings live in `strings.xml`; no hardcoded Arabic in composables.
  Follow `docs/DESIGN_SYSTEM.md` (tokens, `TvSpacing`, shared components, semantic colours, empty/loading/error
  states) and `docs/TERMS.md` (one term per concept, Western digits 0–9). Do not add raw colours, dimensions,
  or one-off controls when a canonical token/component exists.
- **Data safety.** Offline-first: Room is the local source; migrations must preserve data and never be
  destructive. The cloud/backup payload format is Android-owned, versioned, and encrypted on the device
  before upload (no password verifier in the payload); storage is Google Drive through OAuth
  (`drive.file` + `openid email`) directly from the device, with no server/secret of the owner; the public
  client id/redirect come only from untracked config. Never commit, paste, or print real user backups, share
  tokens, OAuth tokens, private URLs, keystores, or credentials; use synthetic fixtures. Verify
  backup/restore and migrations with real tests.
- **Spoiler protection is a hard constraint.** Read `docs/plans/SPOILER_PROTECTION.md` before touching details,
  seasons, library, notifications, widgets, share/export, or cloud-profile screens. Never leak unwatched
  episode titles, stills, summaries, or cast details in UI, tests, fixtures, demo data, commit messages, or
  reports unless the user explicitly asks for them.
- **Performance by measurement.** No performance change without a before/after number and an explicit
  threshold/acceptance criterion. Performance cards must not change visible behavior or design unless asked.
- **Sharing/export follows app identity.** Exported share cards use the documented fixed-colour exception but
  must still match the app's layout, typography, theme roles, and Material 3 language. No external-site links,
  watermarks, or competitor branding in generated images. Sharing must not leak account tokens in logs or
  committed files.
- **Reversible by default.** For risky UX/feature work, keep a clean rollback path (small commits, no
  unrelated rewrites). Never leave two parallel implementations of the same concept.
- **Versioning.** `versionCode`/`versionName` changes, release bundles, signing, and store metadata happen only
  when explicitly requested; never invent a version bump.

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

## Multi-agent work

- Use sub-agents only when work splits into independent modules/files or independent review questions;
  trivial edits stay with the lead.
- Give each sub-agent disjoint ownership: allowed paths, read-only vs write permission, deliverable, and report
  path. No two writers edit the same file.
- Sub-agents inherit every prohibition here (`git push`, destructive deletes, secrets, physical devices, etc.).
- The lead owns the result: inspect `git status`/diff, verify the claim against code/tests, and run the gate
  yourself. Never accept an "Agent … finished" notice as proof.
- Concurrent agents share one tree. Re-read the diff before editing; never revert or overwrite another agent's
  uncommitted changes; report overlap instead of fighting it.
- Ask reviewers for concrete file/line evidence and a verdict (accept/reject/blocked). Prefer a compact
  adversarial review to another broad pass.

## Forbidden without explicit user approval

`git push`, merging to `main`, tagging, releasing, publishing or uploading artifacts, editing store listings,
installing on a physical device, recursive deletes, editing shell/system configuration, printing or writing
secrets, keystores, tokens, or private backups, and deleting emulator evidence the user asked to keep.

## Traps

- `LC_ALL=C.UTF-8` is required (see above). The visible symptom is a KSP failure on `TvDatabase_Impl`, not a
  locale warning.
- `JAVA_HOME` must be `~/.local/share/jdk/current` (JDK 21). System `java` is newer and not the launcher here.
- `minSdk 24`, RTL-first UI, Arabic text expansion and MIUI quirks are real constraints. Do not "clean up"
  workarounds that exist for them — check the git history first.
- `git status` will be dirty: agents work directly in the tree. Read the diff before assuming a file is yours.
- The app has a detekt baseline. Do not grow it; shrink it when touching a file listed there.
- Do not trust a green unit test for Compose gesture/layout/RTL work; exercise the emulator.
- If you cannot view screenshots, say so; prove changes with `dump`/`texts`/`sides`/`compare` instead of
  claiming visual inspection.
- `scripts/emu.sh` only talks to emulators; a connected physical device is ignored by policy.

## Conventions

- Conventional commits with an Arabic scope: `feat(الإشعارات): ...`, `fix(الملف): ...`, `تحسين(...)`, and
  `merge(...)` for merges. One logical change per commit; no unrelated drive-by edits in the same commit.
- Code, comments, and commit bodies stay in the project's existing style; user-facing text follows
  `docs/TERMS.md`. Prefer existing shared components/tokens over new ones; if a new canonical component or
  rule is needed, add it to the design-system doc/tests in the same change.
- Preserve unrelated dirty work; report files you intentionally did not touch.

## Honesty and reporting

- Never report a gate as passing without quoting its real output. If a check could not run, say so in one line.
- When an action broke something, changed data unexpectedly, or deviated from the request, state it in the
  first line of the report.
- Final report to the user is in Arabic and concise, in this order:
  1. status (done/partial/blocked) and anything broken;
  2. files changed;
  3. acceptance evidence — quoted gate line and emulator evidence path/line;
  4. deviations, risks, or open decisions.
- If no file changed, say so explicitly. Do not pad the report with process narration.
