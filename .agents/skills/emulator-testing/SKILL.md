---
name: emulator-testing
description: Exercise TVT-app on the headless Android emulator (AVD tvt35, com.alfifi.tvtracker.debug) before claiming a UI/gesture/RTL/notification card is done. Use for any change touching Compose UI, gestures, layout, RTL, notifications, or Room migrations, and whenever you need quoted on-device evidence (dump/texts line, screenshot, NotificationRecord).
---

# Emulator testing for TVT-app

`AGENTS.md` requires on-device proof for UI, gesture, layout, RTL and notification changes: unit tests
have missed Compose gesture defects here (swipe-to-read loop, dead undo). This skill is the routing
layer; the full playbook, ever-recipe and limits live in `docs/EMULATOR.md`. Read it before inventing
a new `adb` incantation.

## Non-negotiables

- One entry point: `scripts/emu.sh` (never raw `adb` in a shell loop; never a physical device).
- Never run Gradle in the background and never `--offline`. Build first
  (`:app:assembleDebug` or the full gate), then `scripts/emu.sh install` — boot keeps the data
  partition by default, so the installed APK can be older than the tree. `emu.sh install` warns when it is.
- Quote real output in the report: a `dump`/`texts`/`check` line, a `build/emu/*.png` path, or a
  `NotificationRecord(...)` line. "It looks fine" is not evidence, and this harness is headless.
- Report to the user in Arabic.

## Order of operations

```bash
scripts/emu.sh boot                     # persistent data partition, no snapshot by default
scripts/emu.sh install                  # after the build
scripts/emu.sh smoke                    # launch + skip onboarding + prove the home tab
# ... your flow ...
scripts/emu.sh check "استكشف" "مكتبتي" --clear-crash   # labels + process alive + no FATAL/ANR
```

Deep links skip navigation: `launch "tvt://settings"`, `"tvt://notifications"`,
`"tvt://details?type=tv&id=1399"`, `"https://shownow.pages.dev/browse.html?type=movie"`.

## Tools that exist so you do not improvise

| Need | Command |
|---|---|
| Arabic text into a field | `tap "<field>"` then `type --clear --enter "الفيل الأزرق"` (ADBKeyboard, installed on first use) |
| RTL mirroring, numerically | `sides "الملف الشخصي=L" "استكشف=R"` — exits 1 when the assertion fails |
| Notification really posted | `notify` — prints the new `NotificationRecord` and channel, exits 0 only then |
| Gesture moved something | `record start g` → gesture → `record stop` → `frames build/emu/g.mp4 --motion` |
| Reversible visual change | `shot a` → tap → `shot b` → `compare a.png b.png --ignore-top 128 --ignore-bottom 63` (exit 0 = changed, 1 = identical) |
| Transient snackbar tap | `xy=$(wait --point "تراجع" 5)` then `tap "@$xy"` — no `dump`/`shot` in between, it lasts ~4s |
| Room schema/migration work | `androidtest core:database` (34 files, ~90s; not part of the gate) |
| Failure triage | `status`, `focus`, `log 300`, `crash` |

## Traps that already cost time here

- Default `boot` keeps app data across boots (`EMU_SNAPSHOT` is unset); use `boot --wipe` / `reset-app` for a clean app, and `boot --cold` only when you do not want a snapshot.
- `set -o pipefail` + `adb … | grep -q` = false failure (SIGPIPE 141). Capture into a variable first.
- `adb shell input text` silently drops non-ASCII; use `type`, which routes through the IME.
- A text field keeps its old text: `type --clear` first, or the query becomes a concatenation.
- `type` with no focused field is now a hard error, not a no-op: tap the field first.
- The emulator stays alive between commands (`setsid`); stop it with `scripts/emu.sh stop` when done.
- Without `--ignore-top/--ignore-bottom`, `compare` reports IDENTICAL for a correct undo (status bar clock).
