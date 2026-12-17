---
name: code-improvement
description: Run a disciplined TVT-app code improvement, refactor, audit, bug-hunt, or cleanup round with real evidence and behavior safety. Use when the user asks حسّن الكود، جولة إصلاح/تحسين، راجع المشروع/التغييرات، كسر التطبيق ثم أصلح، إصلاح الأخطاء، تحسين دون تغيير ظاهري، or asks for refactor, hardening, cleanup, security/perf review, or fixing reported issues.
---

# Code improvement for TVT-app

This skill is the executable workflow layer on top of `AGENTS.md`. It encodes the owner's repeated
standards: verify real defects before fixing, keep visual/behavioral changes explicit, prefer clean
rebuilds over layered patches when structure is the defect, and never claim success without evidence.

Read `AGENTS.md` first. Read `docs/PLAN.md`, `docs/DESIGN_SYSTEM.md`, `docs/TERMS.md`, and the relevant
`docs/plans/*.md` before touching product behavior. If the change touches UI, gestures, layout, RTL,
notifications, sharing, or Room migrations, also load the `emulator-testing` skill and follow
`docs/EMULATOR.md`.

## 1) Classify the request before touching files

| Mode | Trigger | Allowed output |
|---|---|---|
| Improve (behavior-preserving) | «حسّن الكود دون تغيير ظاهري», refactor, hardening, cleanup | Code + tests, no visible behavior/UI change |
| Break-hunt & fix | «كسر التطبيق ثم أصلح», bug round, reported issues | Findings + fixes + regression tests |
| Audit only | «راجع / حلّل / اعطني ملاحظات» | Report only, no edits |
| Plan only | «خطة», «لا تنفذ», «دون تعديل» | Plan or analysis only, zero edits |

State the mode and one-line acceptance contract (goal, allowed scope/non-goals, proof, constraints)
before editing. If the request is audit-only or plan-only, stop with the report/plan — do not "helpfully"
edit code.

## 2) Intake: protect the tree and the facts

- Check `git status --short`, `git diff --stat`, and `git log -1 --oneline`. The tree may be dirty from
  other agents: read the diff and never revert or overwrite work that is not yours.
- Read the actual code, callers, tests, and `git log` around suspicious workarounds. Headers/comments and
  docs are not proof of implementation; code + `git log` are.
- Do not run the full gate as a baseline. Use targeted module tests or existing evidence before edits;
  the full gate runs once at the end.
- Record any known baseline failure/dirty file that affects the task, and tell the user if it blocks a
  clean claim.

## 3) Audit with `references/audit-checklist.md`

Use the checklist as a search grid, not a mandate to change everything. Classify each finding:

- **P0** — data loss, crash, security/privacy leak, spoiler leak, broken migration/cloud parity.
- **P1** — wrong behavior, stale state, swallowed cancellation/error, race, broken RTL/Arabic contract.
- **P2** — measurable performance issue, coupling defect, duplicated concept, dead code, inconsistent UI.
- **P3** — style/preference only: usually leave untouched unless asked.

Each finding needs: `file:line`, observable symptom, expected behavior, evidence (test/read/diff/log),
and proposed fix risk. Do not report speculative findings as defects. Distinguish "confirmed bug" from
"needs owner decision".

For broad sweeps (whole repo, many modules, «جولة كاملة»):
- Partition by disjoint module/file slices; use read-only sub-agents for independent audits, then
  deduplicate and re-verify every claimed finding against the code yourself before editing.
- One writer per file; never run concurrent writers on the same module. Do not run Gradle in parallel
  unless modules are explicitly partitioned.
- Prefer one adversarial review of a proposed fix over another broad scan.

## 4) Decide and plan the fix

- Fix confirmed defects in scope immediately when the user asked for execution.
- Ask **one** consolidated numbered question set, once, for decisions that are destructive, product-facing,
  privacy/security-sensitive, or change a public contract. Resolve non-blocking defaults yourself and
  record them in the report.
- **Code is not sacred**: if the current structure is the defect and a clean rebuild is safer than a
  patch, rebuild within scope and delete the replaced implementation in the same change. Do not rewrite
  unrelated working behavior just because it is possible.
- **No parallel systems**: migrate all callers and remove the old path in one logical change. Apply the
  deletion test before adding an abstraction.
- **Locality check**: if a fix needs edits in more than ~5 unrelated files, report the coupling defect
  instead of patching around it.
- Define the acceptance proof per item before coding: unit test, contract test, migration test, emulator
  `texts`/`dump`/`sides`/`compare`, notification `NotificationRecord`, or before/after measurement.

## 5) Implement safely

- One logical change per commit; keep each commit independently reviewable.
- Preserve working behavior, strings, layout, schema, and contracts outside scope. If a deviation is
  unavoidable, declare it explicitly in the report and why.
- Follow `docs/DESIGN_SYSTEM.md` (tokens/components/states), `docs/TERMS.md` (terminology, Arabic strings
  in `strings.xml`, no hardcoded Arabic), and the spoiler rules in `docs/plans/SPOILER_PROTECTION.md`.
- Add or update regression tests that assert observable behavior, not internal implementation details.
- Never add real user backups, share tokens, private URLs, credentials, or keystores to the repo, tests,
  fixtures, logs, or reports. Use synthetic fixtures.
- Performance fixes need a measured before/after number and must not change visible behavior unless asked.
- Sharing/export fixes must keep app identity and Material 3 language, with no external site links,
  watermarks, or competitor branding in generated images.
- Room changes must preserve data and pass migration/instrumented tests; never use destructive fallback
  as a shortcut.
- Do not grow the detekt baseline; shrink it when touching a listed file. Delete dead code only after
  confirming no references (including reflection, strings, navigation, tests, and generated code).

## 6) Verify and report with evidence

1. Fast loop per module using the exact environment prefix from `AGENTS.md`.
2. Run targeted tests for every changed behavior.
3. If UI/gesture/layout/RTL/notifications/sharing/migrations are touched, run the emulator proof from
   the `emulator-testing` skill and `docs/EMULATOR.md`. If you cannot view screenshots, say so and use
   `dump`/`texts`/`sides`/`compare`.
4. Run the **full gate exactly once at the end** and quote its real output. If it could not run, state
   that in one line.
5. Inspect `git diff`/`git status` for unintended edits and leaked private data.
6. Report in Arabic using `references/report-template.md`: status first, then files, evidence, deviations,
   risks, and open decisions. Put any broken data or unexpected change in the first line.

## 7) Stop conditions

Stop and report instead of forcing a fix when:
- the request is plan-only or audit-only;
- a destructive/product/privacy/contract decision needs the owner;
- the fix requires a cross-module rewrite beyond ~5 unrelated files (report the coupling);
- you cannot run the required verification (say exactly what is missing);
- another agent owns conflicting dirty files or the same module (report overlap, do not fight it);
- the task would require a forbidden action from `AGENTS.md` (push, release, secrets, physical device…).

## References

- `references/audit-checklist.md` — high-yield TVT-app defect and hardening checklist.
- `references/report-template.md` — concise Arabic final-report format.
