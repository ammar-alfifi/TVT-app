# TVT-app code improvement audit checklist

Use this as a search grid. Confirm each finding in code and assign a priority before fixing. Do not
mechanically churn files for P3 style items.

## A) Correctness and silent deviations

- [ ] Swallowed `CancellationException` / `catch (Exception)` around suspending work or flows that
      keeps a collector alive after cancellation or swallows failure.
- [ ] Error path silently replaced by empty/default data; user sees "empty" instead of an error.
- [ ] UI state desync: operation succeeds but list/detail/profile/settings state is stale, duplicated,
      or updated only after re-entry.
- [ ] Race/timer/debounce bugs: stale result overwrites newer state, undo/snackbar window is dead or
      looped, debounce fires during restore/sync, worker ignores cancellation.
- [ ] Null/empty/id mismatch handling: episode/season numbering, specials, movies vs series, anime
      classification, missing images (logo/title fallback), missing cast/crew.
- [ ] Cloud/backup invariants: payload key names/types/exclusions match `docs/PLAN.md`; no save before
      restore finishes; no empty payload save; restore lock respected.
- [ ] Spoiler protection: unwatched episode titles, stills, summaries, cast, or season details are not
      leaked in details, library, notifications, widgets, share/export, cloud profile, tests, fixtures,
      or reports. Re-read `docs/plans/SPOILER_PROTECTION.md` when touching these paths.
- [ ] Deep links/URL opening: scheme/host allow-listing, malformed/encoded URIs, external browser
      behavior, and token redaction.
- [ ] Lifecycle/process death: state saved/restored, flows have correct dispatcher/lifecycle, no leak.

## B) Data, Room, backup and cloud parity

- [ ] Destructive `fallbackToDestructiveMigration` or schema change without a migration and test.
- [ ] Migration test (`scripts/emu.sh androidtest core:database`) passes for every touched schema/query.
- [ ] Missing indexes, N+1 queries, query per list item, repeated preview/aggregation work on every
      emission, `Flow` re-collection on recomposition.
- [ ] Transaction/atomicity boundaries for multi-row updates and smart-list/list imports.
- [ ] Export/import/clear-all semantics match the label ("مسح كل البيانات" removes everything, no
      leftovers), and import excludes nothing silently.
- [ ] Share/cloud links do not expose access tokens, private IDs, or credentials in URLs, logs, diffs,
      or screenshots; generated JSON is not committed; real backups are never used as fixtures.
- [ ] Web/app data compatibility: field names, types, exclusion list, timestamp policy, and one-account
      model remain byte-compatible with `docs/PLAN.md`.
- [ ] Backup/restore failure is visible and retryable; no false "saved" state.

## C) Compose, UI, RTL, Arabic and design system

- [ ] Wrong recomposition/keys/state hoisting; unstable lambdas in rows; missing `LazyColumn` keys;
      side effects inside composition; effect firing repeatedly; scroll jumps.
- [ ] New raw `Color(0x…)`, hardcoded dp, or raw `Card`/control where a canonical token/component exists
      (`docs/DESIGN_SYSTEM.md`, `DesignTokensTest`).
- [ ] Layout breaks at 411×914dp, 914×411dp, `fontScale` 1.0/1.3/2.0; long Arabic lines wrap, are not
      truncated, touch targets ≥48dp, bottom bar labels obey the >1.3 rule.
- [ ] RTL: `start/end`, `Icons.AutoMirrored`, numeric `sides` assertion — no `left/right` assumptions.
- [ ] Empty/loading/error states exist and match the design system; skeleton dimensions match final
      content; error message is user-facing Arabic, not technical.
- [ ] Visual consistency: 1:1 card/row behavior between library, lists, share and public profile;
      shared components reused instead of new look-alikes.
- [ ] Share/export: follows app identity and Material 3 roles, reversible where required, no external
      site URLs/watermarks/competitor branding, and no `themoviedb.org` links or raw competitor assets.
- [ ] User-facing text follows `docs/TERMS.md`: one term per concept, Western digits, plural rules,
      no hardcoded Arabic in Composables, no engine jargon in UI.
- [ ] Accessibility: content descriptions on icon-only controls, semantics on custom controls, focus
      order, screen-reader labels not shortened.

## D) Performance (only claim with numbers)

- [ ] Record before/after metrics (frame timing, query count, time, allocations, APK size, etc.) before
      changing behavior; if no measurement is possible, say so and keep the change minimal.
- [ ] Baseline Profile / macrobenchmark impact considered for startup and heavy screens; R8/ProGuard
      serialization warnings not silently ignored.
- [ ] Repeated IMDb/network enrichment, image sizing/Coil cache, OkHttp disk cache, repeated mapping.
- [ ] Smart-list/search list recomputation on each emission; cache invalidation correctness vs speed.
- [ ] No visual/behavior changes in a performance-only card; no speculative micro-optimization without
      a measured hotspot.

## E) Security and privacy

- [ ] No API keys/keystores/passwords/user backups/share tokens in repository, logs, tests, fixtures,
      commit messages, or reports. Only the documented proxy endpoint is used.
- [ ] HTTPS validation for remote images/downloads; reject non-`https` URLs; WebView and mixed-content
      policy intentional; external intents restricted to allow-listed schemes.
- [ ] Logging (Timber/Chucker/debug) does not expose tokens, passwords, private URLs, or backup payloads;
      debug tooling is not shipped unexpectedly in release.
- [ ] Permissions and exported components (activities/providers/receivers) are intentional; deep-link
      entry points validate input.
- [ ] Auth/account flows do not print credentials or store secrets outside the documented session keys.

## F) Architecture and maintainability

- [ ] One canonical implementation per business concept; no old/new parallel paths left behind.
- [ ] Deletion test: does an abstraction earn its keep? If deleting it simplifies callers, delete it.
- [ ] No `feature:*` → `feature:*`; `core:*` never depends on `app`/`feature:*`.
- [ ] One business concept changed in one logical place; >~5 unrelated files means coupling defect to
      report, not patch around.
- [ ] Dead code/resources/strings/DAOs truly unreferenced (check tests, navigation, reflection, generated
      code); remove only when confirmed; do not grow detekt baseline.
- [ ] Existing workarounds for minSdk 24, RTL, Arabic expansion, MIUI, or web compatibility are not
      "cleaned up" without checking git history.
- [ ] Tests assert behavior/contracts, not implementation details; flaky timing, real network, and real
      fixture dependencies are fixed at the source.

## G) Release and change safety

- [ ] `versionCode`/`versionName` monotonic policy respected; never bump or release unless explicitly
      asked (`AGENTS.md`, `app/build.gradle.kts`, `README.md`).
- [ ] Signed-release path still works without committing keystore/tokens; mapping and store metadata are
      handled only when requested.
- [ ] No `git push`, merge to `main`, tagging, publishing, or physical-device testing without approval.
- [ ] `build/emu/` evidence requested by the user is preserved; destructive cleanup is not run implicitly.
