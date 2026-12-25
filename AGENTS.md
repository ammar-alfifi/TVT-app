# TVT-app Project

TVT-app (مُتتبِّع المشاهدة) is a native Android application written in Kotlin. It is a personal, offline-first
watch tracker: library, lists, ratings, watch log, episode/movie release notifications, and an optional
end-to-end encrypted backup on Google Drive. Package `com.alfifi.tvtracker`, minSdk 24, 18 modules, Gradle
9.5, Arabic + RTL first. This file is based on the structure of android/nowinandroid's `AGENTS.md`; the
sections below are binding on every agent working in this repository.

## Documents to read before acting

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

Only the documents listed here (and `docs/play/*` for release assets) are authoritative; deleted
research/review plans live in Git history. If docs and code disagree, report the contradiction; do not
silently pick one. A skill never overrides this file or those documents (on terminology, `docs/TERMS.md`
wins over `ux-araby` — in particular R5 Western digits 0–9 beats its «writer's call» guidance). Local skills
live in `.agents/skills/` as discovery hints: `code-improvement` (تحسين/إصلاح/تدقيق/خطة), `emulator-testing`
(أي تغيير يمس واجهة/RTL/إشعارات/هجرة Room), and `ponytail` (أصغر تغيير كامل).

## Architecture

A modern Android application following Google's official architecture guidance: reactive,
single-activity, unidirectional data flow.

- **UI:** Jetpack Compose and Material 3, following `docs/DESIGN_SYSTEM.md`; RTL is the default, not a variant.
- **State management:** UDF with Kotlin Coroutines and `Flow`; `ViewModel`s expose UI state as streams.
- **Dependency injection:** Hilt throughout the app.
- **Navigation:** Navigation 3 for Compose, with deep links (`tvt://settings`, `tvt://notifications`, …).
- **Data:** repository pattern. Local is Room + DataStore (the local source of truth); remote is Retrofit
  (OkHttp via its dependency) through the owner's `shownow.pages.dev/api` proxy, except Cinemeta,
  TMDB/IMDb image URLs, and Google OAuth/Drive, which are called directly with no secret.
- **Background processing:** WorkManager, plus an optional exact alarm for notification delivery.
- **Account/backup:** Google Drive only, OAuth PKCE directly from the device (`drive.file` + `openid email`),
  client-side `tvt-backup-v3` encryption; no owner server and no client secret.

## Modules

- `app/` — `MainActivity`, Navigation 3 graph, DI, deep links, release/signing config.
- `core/` — `common`, `domain` (models and contracts), `network`, `database` (Room), `data` (repositories),
  `ui` (design system + shared components), `notifications`, `sync` (Google Drive backup/share), `testing`.
- `feature/` — `browse`, `details`, `library`, `explore`, `notifications`, `profile`, `auth`, `settings`.
- `build-logic/` — shared Gradle convention plugins.

## Commands to Build & Test

The environment variables are mandatory on **every** Gradle invocation — without them KSP emits
Arabic-Indic digits and `TvDatabase_Impl` fails to compile.

```bash
LC_ALL=C.UTF-8 JAVA_HOME=$HOME/.local/share/jdk/current ANDROID_HOME=$HOME/Android/Sdk \
  ./gradlew detekt testDebugUnitTest :app:assembleDebug     # the full gate
```

- **Fast loop while developing** (seconds, not minutes):
  `... ./gradlew :feature:x:compileDebugKotlin :feature:x:testDebugUnitTest --tests "*SomethingTest*"`
- Run the **full gate exactly once per card**, at the end, as the acceptance evidence.
- **Foreground, one call, `timeout=900`.** Never start a build in the background and poll it; keep the
  Gradle daemon alive between runs. Never `--offline`; `--rerun-tasks` only on that single final run.
- Release checks (no signing): `./gradlew :app:minifyReleaseWithR8 :app:packageReleaseResources`.
  Signed AAB needs `keystore.properties` or `TVT_*` env: `./gradlew :app:bundleRelease`.
- Emulator (AVD `tvt35`, debug package `com.alfifi.tvtracker.debug`): `scripts/emu.sh
  smoke|install|launch|dump|texts|tap|shot|check|sides|compare|notify|androidtest|record|frames` — playbook
  in `docs/EMULATOR.md`. `scripts/emu.sh boot` keeps app data by default; use `reset-app` or `boot --wipe`
  for a clean app, and `boot --cold` only when you do not want a snapshot. Emulator only; a connected
  physical device is ignored by policy. `androidtest` is not part of the gate; run it after the gate for
  Room schema/migration/query changes (`scripts/emu.sh androidtest [module]`; default = all modules with
  androidTest).

## Working contract

- **Acceptance before editing.** For any non-trivial task state — briefly, in the task notes or first
  reply — the goal, scope/allowed files, non-goals, acceptance proof (command/test/screen), and any hard
  constraint. If the user asked for a **plan only** or said **do not execute / don't edit**, produce the
  plan/analysis and change nothing.
- **No silent deviations.** Do not change unrelated behavior, layout, strings, schema, or public contracts.
  If a deviation is genuinely required, state it explicitly in the report and why.
- **Decisions.** Resolve small non-blocking choices yourself (pick the measured/default option and record
  it). Do not guess on destructive, product, privacy, or architecture decisions: ask one consolidated
  numbered question set once, then wait. Do not ask again what the code/docs already answer.
- **Finish the whole card.** Partial work must be reported as partial, with the exact remaining items.
  "Done" means verified, not attempted.
- **Code is not sacred.** If a screen or feature is structurally wrong, rebuild it cleanly instead of
  layering patches. Working behavior outside the requested change is not yours to rewrite.
- **Reference-driven UX work.** When asked to compare with competitors, inspect and summarise what the user
  sees, then design against the app's own design system. Copy neither competitor assets, logos, text, nor
  external-site URLs/watermarks into the app or exported images.

## Product invariants

- **Arabic + RTL first.** User-facing strings live in `strings.xml`; no hardcoded Arabic in composables.
  Follow `docs/DESIGN_SYSTEM.md` (tokens, `TvSpacing`, shared components, semantic colours, states) and
  `docs/TERMS.md` (one term per concept, Western digits 0–9). Do not add raw colours, dimensions, or
  one-off controls when a canonical token/component exists.
- **Data safety.** Offline-first: Room is the local source; migrations must preserve data and never be
  destructive. The cloud/backup payload format is Android-owned, versioned, and encrypted on the device
  before upload (no password verifier in the payload); storage is Google Drive through OAuth (`drive.file`
  + `openid email`) directly from the device, with no server/secret of the owner; the public client
  id/redirect come only from untracked config. Never commit, paste, or print real user backups, share
  tokens, OAuth tokens, private URLs, keystores, or credentials; use synthetic fixtures. Verify
  backup/restore and migrations with real tests.
- **Spoiler protection is a hard constraint.** Read `docs/plans/SPOILER_PROTECTION.md` before touching
  details, seasons, library, notifications, widgets, share/export, or cloud-profile screens. Never leak
  unwatched episode titles, stills, summaries, or cast details in UI, tests, fixtures, demo data, commit
  messages, or reports unless the user explicitly asks for them.
- **Performance by measurement.** No performance change without a before/after number and an explicit
  threshold/acceptance criterion. Performance cards must not change visible behavior or design unless asked.
- **Sharing/export follows app identity.** Exported share cards use the documented fixed-colour exception
  but must still match the app's layout, typography, theme roles, and Material 3 language. No external-site
  links, watermarks, or competitor branding in generated images. Sharing must not leak account tokens in
  logs or committed files.
- **Reversible by default.** For risky UX/feature work, keep a clean rollback path (small commits, no
  unrelated rewrites). Never leave two parallel implementations of the same concept.
- **No ads, analytics, trackers, or automatic crash reports.**
- **Versioning.** `versionCode`/`versionName` changes, release bundles, signing, and store metadata happen
  only when explicitly requested; never invent a version bump.

## Architecture rules

- **One canonical implementation per business concept.** Introducing a new standard means migrating every
  caller and deleting the replaced implementation in the same commit. Two parallel systems are never
  acceptable.
- **Deletion test before adding an abstraction**: if removing the layer would spread its complexity to
  callers, keep it; if removing it makes things simpler, delete it. Passing layers and leaky wrappers fail
  this test.
- **Locality of change**: changing one business concept must touch one logical place. If it requires edits
  in more than ~5 unrelated files, that coupling is the defect — report it instead of patching around it.
- **No `feature:*` → `feature:*` dependencies.** Shared behavior goes to `core:*`. `core:*` never depends
  on `app` or `feature:*`.
- **Enforceable over documented**: when a rule matters, express it as a detekt rule, lint check,
  architecture test, or contract test rather than a comment. A rule that cannot be checked will regress.
- **Detekt baseline:** never grow it; shrink it when touching a file listed there.

## Definition of done

A card is done when the full gate is green **and** the behavior was exercised on the running app when the
change touches UI, gestures, layout, RTL, notifications, migrations, or sharing/export. Unit tests have
repeatedly missed Compose defects here (swipe-to-read loop, dead undo) that only the emulator exposed.

Specific proofs, not optional:

- notification changes → `scripts/emu.sh notify` and quote the `NotificationRecord` line;
- RTL changes → `scripts/emu.sh sides` with explicit assertions;
- Room schema/migration/query changes → `scripts/emu.sh androidtest <module>` after the gate;
- visual before/after/undo → `scripts/emu.sh compare` plus a quoted `texts` line;
- UI claims quote a `dump`/`texts`/`check` line, a `sides` assertion, or a `build/emu/` screenshot/frame
  path. Keep evidence files unless the user asks to delete them; if you cannot view screenshots, say so.

## Forbidden without explicit user approval

`git push`, merging to `main`, tagging, releasing, publishing or uploading artifacts, editing store listings,
installing on a physical device, recursive deletes, editing shell/system configuration, printing or writing
secrets, keystores, tokens, or private backups, and deleting emulator evidence the user asked to keep.

## Multi-agent work

- Use sub-agents only when work splits into independent modules/files or independent review questions;
  trivial edits stay with the lead. Give each sub-agent disjoint ownership: allowed paths, read-only vs
  write permission, deliverable, and report path. No two writers edit the same file. Sub-agents inherit
  every prohibition here.
- The lead owns the result: inspect `git status`/diff, verify the claim against code/tests, and run the
  gate yourself. Never accept an "Agent … finished" notice as proof.
- Concurrent agents share one tree. Re-read the diff before editing; never revert or overwrite another
  agent's uncommitted changes; report overlap instead of fighting it. Ask reviewers for concrete
  file/line evidence and a verdict (accept/reject/blocked).

## Traps

- `LC_ALL=C.UTF-8` is required; the visible symptom is a KSP failure on `TvDatabase_Impl`, not a locale
  warning. `JAVA_HOME` must be `~/.local/share/jdk/current` (JDK 21).
- `minSdk 24`, RTL-first UI, Arabic text expansion and MIUI quirks are real constraints. Do not "clean up"
  workarounds that exist for them — check the git history first.
- `git status` will be dirty: agents work directly in the tree. Read the diff before assuming a file is yours.
- Do not trust a green unit test for Compose gesture/layout/RTL work; exercise the emulator.

## Conventions

- Conventional commits with an Arabic scope: `feat(الإشعارات): ...`, `fix(الملف): ...`, `تحسين(...)`, and
  `merge(...)` for merges. One logical change per commit; no unrelated drive-by edits in the same commit.
- Code, comments, and commit bodies stay in the project's existing style; user-facing text follows
  `docs/TERMS.md`. Prefer existing shared components/tokens over new ones; if a new canonical component or
  rule is needed, add it to the design-system doc/tests in the same change.
- Preserve unrelated dirty work; report files you intentionally did not touch.

## Honesty and reporting

- Never report a gate as passing without quoting its real output. If a check could not run, say so in one
  line. When an action broke something, changed data unexpectedly, or deviated from the request, state it
  in the first line of the report.
- Final report to the user is in Arabic and concise, in this order: (1) status (done/partial/blocked) and
  anything broken; (2) files changed; (3) acceptance evidence — quoted gate line and emulator evidence
  path/line; (4) deviations, risks, or open decisions. If no file changed, say so explicitly. Do not pad
  the report with process narration.

## Continuous integration

- Workflows live in `.github/workflows/*.yml` (`pre-merge.yml` runs detekt, unit tests, coverage checks,
  lint, `assembleDebug`, and R8 release resource checks under the same JDK 21 and `LC_ALL=C.UTF-8`).
- Instrumented (`androidTest`) tests and signed release uploads are not in CI yet; see `docs/PLAN.md` §3.

## Version control and code location

- The project uses git and is hosted at https://github.com/ammar-alfifi/TVT-app.
