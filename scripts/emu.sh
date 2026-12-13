#!/usr/bin/env bash
# Emulator harness for tvt-app (AVD tvt35, debug package com.alfifi.tvtracker.debug).
#
# One entry point for everything an agent needs to exercise the app on the emulator:
# boot it headlessly, install the debug APK, launch screens and deep links, read the
# UI (uiautomator dump), tap/type/swipe by Arabic label, take screenshots, record
# gestures and extract frames.
#
#   scripts/emu.sh boot                 # start tvt35 (headless), wait until usable
#   scripts/emu.sh smoke                # boot + install + launch + prove the home tab
#   scripts/emu.sh dump                 # readable UI tree of the current screen
#   scripts/emu.sh tap "مكتبتي"          # tap by Arabic text or content-desc
#   scripts/emu.sh type --clear "الكلمة"  # type Arabic (installs + selects ADBKeyboard once)
#   scripts/emu.sh notify               # send the test notification and prove it posted
#   scripts/emu.sh androidtest          # run the module androidTest suites on this emulator
#   scripts/emu.sh shot                 # screenshot -> build/emu/<name>.png
#
# Artifacts (screenshots, ui.xml, recordings, emulator.log) land in build/emu/.
# Full playbook: docs/EMULATOR.md. All failures are loud, in one line on stderr.
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export ANDROID_HOME
ADB="$ANDROID_HOME/platform-tools/adb"
EMULATOR_HOME="$ANDROID_HOME/emulator/emulator"
AVD="${EMU_AVD:-tvt35}"
PKG="${EMU_PKG:-com.alfifi.tvtracker.debug}"
ACTIVITY="${EMU_ACTIVITY:-main.MainActivity}"          # relative to the app's namespace
NAMESPACE="${EMU_NAMESPACE:-com.alfifi.tvtracker}"
OUT="${EMU_OUT:-$ROOT/build/emu}"
SERIAL="${EMU_SERIAL:-}"
UI_XML="$OUT/ui.xml"
# Latin text goes through `input text`; anything else needs an IME that accepts broadcasts.
IME_ID="${EMU_IME:-com.android.adbkeyboard/.AdbIME}"
IME_PKG="${IME_ID%%/*}"
IME_URL="${EMU_IME_URL:-https://github.com/senzhk/ADBKeyBoard/raw/master/ADBKeyboard.apk}"
IME_APK="$OUT/tools/ADBKeyboard.apk"
# Optional pin for the IME download: set EMU_IME_SHA256 to the digest of the APK you trust and the
# script refuses anything else. Unset means "no pin" (a warning is printed on each download).
IME_SHA256="${EMU_IME_SHA256:-}"

mkdir -p "$OUT"

say()  { printf '%s\n' "$*"; }
warn() { printf 'emu: %s\n' "$*" >&2; }
die()  { printf 'emu: error: %s\n' "$*" >&2; exit 1; }

adb_s() { "$ADB" -s "$SERIAL" "$@"; }

# ---------------------------------------------------------------- device state

find_serial() {
    # Emulator only: AGENTS.md forbids touching physical devices.
    "$ADB" devices 2>/dev/null | awk 'NR > 1 && $2 == "device" && $1 ~ /^emulator-/ { print $1; exit }'
}

physical_devices() {
    "$ADB" devices 2>/dev/null | awk 'NR > 1 && $2 == "device" && $1 !~ /^emulator-/ { print $1 }'
}

booted() {
    [[ -n "${SERIAL:-}" ]] || return 1
    local value
    value="$(adb_s shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" || return 1
    [[ "$value" == "1" ]]
}

require_device() {
    if [[ -z "${SERIAL:-}" ]]; then
        SERIAL="$(find_serial)"
    fi
    [[ -n "${SERIAL:-}" ]] || die "no emulator attached (run: scripts/emu.sh boot)"
    [[ "$SERIAL" == emulator-* ]] || die "refusing to use non-emulator device '$SERIAL' (policy: emulator only)"
    local physical
    physical="$(physical_devices)"
    [[ -z "$physical" ]] || warn "ignoring physical device(s): $(tr '\n' ' ' <<<"$physical")"
    local state
    state="$("$ADB" devices | awk -v s="$SERIAL" '$1 == s { print $2 }')"
    [[ "$state" == "device" ]] || die "device $SERIAL is '${state:-gone}' (run: scripts/emu.sh boot --restart)"
    booted || die "device $SERIAL has not finished booting (retry in a few seconds, or: scripts/emu.sh boot)"
}

setup_device() {
    # Deterministic input: animations delay taps/swipes and break uiautomator idle waits.
    adb_s shell settings put global window_animation_scale 0 >/dev/null 2>&1 || true
    adb_s shell settings put global transition_animation_scale 0 >/dev/null 2>&1 || true
    adb_s shell settings put global animator_duration_scale 0 >/dev/null 2>&1 || true
    adb_s shell svc power stayon true >/dev/null 2>&1 || true
    adb_s shell wm dismiss-keyguard >/dev/null 2>&1 || true
    adb_s shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
}

screen_size() {
    adb_s shell wm size 2>/dev/null | tr -d '\r' | awk -F': ' '/Physical size/ { print $2; exit }'
}

# ---------------------------------------------------------------- commands

cmd_doctor() {
    local ok=1
    for tool in "$ADB" "$EMULATOR_HOME" python3 ffmpeg; do
        if [[ -x "$tool" || "$tool" == python3 || "$tool" == ffmpeg ]]; then
            say "ok   $tool"
        else
            warn "missing $tool"
            ok=0
        fi
    done
    if "$EMULATOR_HOME" -list-avds 2>/dev/null | grep -qx "$AVD"; then
        say "ok   AVD $AVD"
    else
        warn "AVD $AVD not found (emulator -list-avds)"
        ok=0
    fi
    if python3 -c 'import PIL' 2>/dev/null; then
        say "ok   python3 + Pillow (compare)"
    else
        warn "Pillow missing (python3 -c 'import PIL'); compare will not work"
        ok=0
    fi
    [[ -r /dev/kvm ]] && say "ok   /dev/kvm" || { warn "no /dev/kvm (emulator will be unusably slow)"; ok=0; }
    # AGENTS.md trap: the gate must run on the repo's JDK 21, never the system java.
    local jdk="${JAVA_HOME:-$HOME/.local/share/jdk/current}"
    if [[ -x "$jdk/bin/java" ]]; then
        say "ok   JDK $("$jdk/bin/java" -version 2>&1 | head -1) [$jdk]"
        [[ "$jdk" == "$HOME/.local/share/jdk/current" ]] \
            || warn "JAVA_HOME=$jdk is not ~/.local/share/jdk/current (AGENTS.md gate expectation)"
    else
        warn "no JDK at $jdk (AGENTS.md: JAVA_HOME=~/.local/share/jdk/current)"
        ok=0
    fi
    say "info adb: $("$ADB" version 2>/dev/null | head -1)"
    say "info emulator: $("$EMULATOR_HOME" -version 2>/dev/null | head -1)"
    (( ok )) || return 1
}

cmd_boot() {
    local cold=0 wipe=0 restart=0
    while (($#)); do
        case "$1" in
            --cold) cold=1 ;;
            --wipe) wipe=1; cold=1 ;;
            --restart) restart=1 ;;
            -h|--help) die "usage: emu.sh boot [--cold|--wipe] [--restart]" ;;
            *) die "boot: unknown option $1" ;;
        esac
        shift
    done
    [[ -x "$EMULATOR_HOME" ]] || die "emulator binary not found at $EMULATOR_HOME"
    [[ -r /dev/kvm ]] || warn "/dev/kvm is missing; boot will be very slow"

    if [[ -n "${SERIAL:-}" && "$SERIAL" != emulator-* ]]; then
        die "EMU_SERIAL=$SERIAL is not an emulator (policy: emulator only)"
    fi
    if [[ -z "${SERIAL:-}" ]]; then SERIAL="$(find_serial)"; fi
    if (( restart )); then cmd_stop >/dev/null 2>&1 || true; SERIAL=""; fi
    if [[ -n "${SERIAL:-}" ]] && booted; then
        say "already booted: $SERIAL"
        setup_device
        cmd_status
        return 0
    fi

    # Host GPU (radeonsi/RADV) is verified faster than SwiftShader on this machine:
    # measured 251 vs 104 frames, 7% vs 75% jank, p90 34ms vs 89ms.
    local args=(-avd "$AVD" -no-window -no-audio -no-boot-anim
                -gpu "${EMU_GPU:-host}" -no-metrics
                -cores "${EMU_CORES:-4}" -memory "${EMU_MEMORY:-4096}")
    local snapshot="${EMU_SNAPSHOT:-none}"
    if (( cold )); then
        # Cold boot: real data partition, so app data/local override survive a stop/boot cycle.
        args+=(-no-snapshot)
        (( wipe )) && args+=(-wipe-data)
        snapshot=none
    elif [[ "$snapshot" != "none" && -d "$HOME/.android/avd/$AVD.avd/snapshots/$snapshot" ]]; then
        # Quick boot from a known-clean snapshot; -no-snapshot-save keeps that baseline intact,
        # so each boot of this kind starts fresh (reinstall + onboarding; `smoke` does both).
        args+=(-snapshot "$snapshot" -no-snapshot-save)
    fi

    say "booting AVD $AVD (headless, snapshot=${snapshot})..."
    # setsid: detach from this tool's process group so the emulator survives the
    # call that started it (the harness reaps leftover children at call end).
    if command -v setsid >/dev/null; then
        setsid nohup "$EMULATOR_HOME" "${args[@]}" >"$OUT/emulator.log" 2>&1 &
    else
        nohup "$EMULATOR_HOME" "${args[@]}" >"$OUT/emulator.log" 2>&1 &
    fi
    echo $! >"$OUT/emulator.pid"
    sleep 2
    if ! kill -0 "$(cat "$OUT/emulator.pid")" 2>/dev/null; then
        tail -n 30 "$OUT/emulator.log" >&2 || true
        die "emulator exited during startup (log: $OUT/emulator.log)"
    fi

    local deadline=$((SECONDS + ${EMU_BOOT_TIMEOUT:-240}))
    while (( SECONDS < deadline )); do
        if ! kill -0 "$(cat "$OUT/emulator.pid")" 2>/dev/null; then
            tail -n 30 "$OUT/emulator.log" >&2 || true
            die "emulator died while booting (log: $OUT/emulator.log)"
        fi
        [[ -n "${SERIAL:-}" ]] || SERIAL="$(find_serial)"
        if [[ -n "${SERIAL:-}" ]] && booted; then
            setup_device
            say "READY $SERIAL ($(screen_size), $(adb_s shell getprop ro.build.version.release | tr -d '\r'))"
            return 0
        fi
        sleep 2
    done
    tail -n 15 "$OUT/emulator.log" >&2 || true
    die "boot timed out after ${EMU_BOOT_TIMEOUT:-240}s (log: $OUT/emulator.log)"
}

cmd_stop() {
    if [[ -n "${SERIAL:-}" && "$SERIAL" != emulator-* ]]; then SERIAL=""; fi
    [[ -n "${SERIAL:-}" ]] || SERIAL="$(find_serial)"
    if [[ -z "${SERIAL:-}" ]]; then
        say "no emulator running"
        return 0
    fi
    say "stopping $SERIAL..."
    adb_s emu kill >/dev/null 2>&1 || true
    local deadline=$((SECONDS + 20))
    while (( SECONDS < deadline )); do
        if [[ -z "$(find_serial)" ]]; then
            if [[ -f "$OUT/emulator.pid" ]]; then kill "$(cat "$OUT/emulator.pid")" 2>/dev/null || true; fi
            say "stopped"
            return 0
        fi
        sleep 1
    done
    warn "emulator still listed after 20s; killing qemu by pid file"
    [[ -f "$OUT/emulator.pid" ]] && kill -9 "$(cat "$OUT/emulator.pid")" 2>/dev/null || true
}

cmd_status() {
    SERIAL="${SERIAL:-$(find_serial)}"
    if [[ -z "${SERIAL:-}" ]]; then
        say "emulator: stopped"
        return 0
    fi
    say "serial:     $SERIAL"
    say "booted:     $(booted && echo yes || echo no)"
    say "android:    $(adb_s shell getprop ro.build.version.release 2>/dev/null | tr -d '\r') (sdk $(adb_s shell getprop ro.build.version.sdk 2>/dev/null | tr -d '\r'))"
    say "screen:     $(screen_size) @ $(adb_s shell wm density 2>/dev/null | tr -d '\r' | awk -F': ' '{print $2}')dpi"
    say "focus:      $(adb_s shell dumpsys window 2>/dev/null | tr -d '\r' | awk -F= '/mCurrentFocus/ {print $2; exit}')"
    local pid
    pid="$(adb_s shell pidof "$PKG" 2>/dev/null | tr -d '\r')"
    say "app pid:    ${pid:-<not running>}"
    if [[ -n "$pid" ]]; then
        say "app since:  $(adb_s shell ps -o STIME= -p "$pid" 2>/dev/null | tr -d '\r' | xargs)"
    fi
}

cmd_install() {
    local apk="$ROOT/app/build/outputs/apk/debug/app-debug.apk" grant=0
    while (($#)); do
        case "$1" in
            --grant) grant=1 ;;
            -h|--help) die "usage: emu.sh install [APK] [--grant]" ;;
            *) apk="$1" ;;
        esac
        shift
    done
    require_device
    [[ -f "$apk" ]] || die "APK not found: $apk (build with: ./gradlew :app:assembleDebug)"
    say "installing $(basename "$apk") ($(stat -c %y "$apk" | cut -d. -f1))..."
    local output
    output="$(adb_s install -r -d "$apk" 2>&1)" || { say "$output"; die "install failed"; }
    [[ "$output" == *Success* ]] || { say "$output"; die "install failed"; }
    if (( grant )); then
        adb_s shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 \
            && say "granted POST_NOTIFICATIONS" || warn "could not grant POST_NOTIFICATIONS"
    fi
    local version
    version="$(adb_s shell dumpsys package "$PKG" 2>/dev/null | tr -d '\r' | awk -F= '/versionName=/ {print $2; exit}')"
    say "installed $PKG ${version:-<unknown version>}"
    # AGENTS.md honesty: never verify UI against a stale build without saying so.
    local newer
    newer="$(find "$ROOT/app" "$ROOT/core" "$ROOT/feature" -path '*/build' -prune -o -name '*.kt' -newer "$apk" -print 2>/dev/null | head -n 1)"
    if [[ -n "$newer" ]]; then
        warn "APK is older than ${newer#"$ROOT"/}; rebuild (:app:assembleDebug) before trusting UI results"
    fi
}

# Quote one argument for the device shell. Without it `adb shell` joins the words and the
# device's own shell eats the `&` of a query string: `tvt://details?type=tv&id=1399` would
# arrive as `tvt://details?type=tv`, silently opening Explore instead of the title.
_remote_squote() { local s="${1//\'/\'\\\'\'}"; printf "'%s'" "$s"; }

cmd_launch() {
    require_device
    local uri="" output
    while (($#)); do
        case "$1" in
            -h|--help) die "usage: emu.sh launch [URI   e.g. tvt://notifications or https://...]" ;;
            *) uri="$1" ;;
        esac
        shift
    done
    if [[ -n "$uri" ]]; then
        output="$(adb_s shell "am start -W -a android.intent.action.VIEW -d $(_remote_squote "$uri") $(_remote_squote "$PKG")" 2>&1)"
    else
        output="$(adb_s shell am start -W -n "$PKG/$NAMESPACE.$ACTIVITY" 2>&1)"
    fi
    say "$output" | tr -d '\r'
    grep -qE 'Status: ok|Activity: ' <<<"$output" || die "launch failed: ${uri:-$ACTIVITY}"
    # am start -W can return before the window is frontmost (and deep links may land on a
    # permission dialog), so wait briefly for the app to take focus before the next dump.
    local deadline=$((SECONDS + 10)) focus=""
    while (( SECONDS < deadline )); do
        focus="$(adb_s shell dumpsys window 2>/dev/null | tr -d '\r' | awk -F= '/mCurrentFocus/ {print $2; exit}')"
        [[ "$focus" == *"$PKG"* || "$focus" == *permissioncontroller* ]] && return 0
        sleep 0.5
    done
    warn "app did not take focus within 10s (focus: ${focus:-unknown})"
}

cmd_restart() {
    require_device
    adb_s shell am force-stop "$PKG" >/dev/null 2>&1 || true
    sleep 0.5
    cmd_launch "$@"
}

cmd_stop_app() {
    require_device
    adb_s shell am force-stop "$PKG" >/dev/null 2>&1 || true
    say "stopped $PKG"
}

cmd_reset_app() {
    require_device
    local output
    output="$(adb_s shell pm clear "$PKG" 2>&1 | tr -d '\r')"
    [[ "$output" == *Success* ]] || die "pm clear failed: $output"
    say "cleared app data for $PKG (next launch shows onboarding)"
}

cmd_grant() {
    require_device
    local permission="${1:-android.permission.POST_NOTIFICATIONS}"
    adb_s shell pm grant "$PKG" "$permission" >/dev/null 2>&1 || die "grant failed: $permission"
    say "granted $permission"
}

cmd_locale() {
    require_device
    local lang="${1:-}"
    case "$lang" in
        ar|en) ;;
        *) die "usage: emu.sh locale <ar|en>" ;;
    esac
    local output
    output="$(adb_s shell cmd locale set-app-locales "$PKG" --locales "$lang" 2>&1 | tr -d '\r')"
    [[ -z "$output" ]] || say "$output"
    say "locale set to $lang for $PKG; restarting app"
    cmd_restart >/dev/null || exit 1
    say "done (verify with: scripts/emu.sh texts)"
}

# ---------------------------------------------------------------- text input

has_non_ascii() { LC_ALL=C grep -qP '[^\x00-\x7F]' <<<"$1"; }

# Capture, then match. `adb ... | grep -q` ends the pipeline early, SIGPIPE kills adb, and
# `set -o pipefail` turns "the pattern matched" into exit 141.
ime_installed() {
    local list
    list="$(adb_s shell pm list packages 2>/dev/null | tr -d '\r')"
    grep -qx "package:$IME_PKG" <<<"$list"
}

ime_enabled() {
    local list
    list="$(adb_s shell ime list -s 2>/dev/null | tr -d '\r')"
    grep -qx "$IME_ID" <<<"$list"
}

ime_selected() {
    [[ "$(adb_s shell settings get secure default_input_method 2>/dev/null | tr -d '\r')" == "$IME_ID" ]]
}

ime_send() { # <text> -> sets the focused field's text through the ADBKeyboard broadcast
    local payload output
    payload="$(printf '%s' "$1" | base64 -w0)"
    output="$(adb_s shell am broadcast -a ADB_INPUT_B64 --es msg "$payload" 2>&1 | tr -d '\r')"
    [[ "$output" == *"Broadcast completed"* ]] || die "IME broadcast failed: ${output:-no output}"
}

# Install, enable and select as needed. `ime disable` resets the device to the system keyboard,
# so a later `type` has to enable the IME again, not only select it.
ensure_ime() {
    if ! ime_installed; then
        say "ADBKeyboard not installed; installing it for Arabic/Unicode input"
        cmd_ime install >/dev/null || exit 1
        return 0
    fi
    ime_selected && return 0
    adb_s shell ime enable "$IME_ID" >/dev/null 2>&1 || true
    adb_s shell ime set "$IME_ID" >/dev/null 2>&1 || die "could not select $IME_ID (try: scripts/emu.sh ime install)"
}

# Refuses an IME APK that does not match the pinned digest (when one is configured).
verify_ime_apk() {
    local actual
    actual="$(sha256sum "$IME_APK" | awk '{print $1}')"
    if [[ -z "$IME_SHA256" ]]; then
        say "warning: ADBKeyboard is not pinned; set EMU_IME_SHA256=$actual to pin it"
        return 0
    fi
    [[ "$actual" == "$IME_SHA256" ]] || die "ADBKeyboard digest mismatch: got $actual, expected $IME_SHA256"
}

cmd_ime() {
    require_device
    local action="${1:-status}"
    case "$action" in
        install)
            if ! ime_installed; then
                if [[ ! -f "$IME_APK" ]]; then
                    mkdir -p "$(dirname "$IME_APK")"
                    command -v curl >/dev/null || die "curl is required to fetch ADBKeyboard"
                    say "downloading ADBKeyboard -> $IME_APK"
                    curl -fsSL -o "$IME_APK" "$IME_URL" || die "download failed: $IME_URL"
                    verify_ime_apk
                fi
                local output
                output="$(adb_s install -r -t "$IME_APK" 2>&1)"
                [[ "$output" == *Success* ]] || { say "$output"; die "ADBKeyboard install failed"; }
            fi
            # `ime enable` can race the package scan right after install, so retry briefly;
            # "already enabled" is success too (the snapshot may already carry the IME).
            local deadline=$((SECONDS + 10)) output
            until output="$(adb_s shell ime enable "$IME_ID" 2>&1)" &&
                [[ "$output" == *"enabled for user"* ]]; do
                (( SECONDS < deadline )) || die "could not enable $IME_ID: $output"
                sleep 1
            done
            adb_s shell ime set "$IME_ID" >/dev/null 2>&1 || die "could not select $IME_ID"
            say "ADBKeyboard installed and selected ($IME_ID)"
            ;;
        enable)
            ime_installed || die "ADBKeyboard not installed (run: scripts/emu.sh ime install)"
            adb_s shell ime enable "$IME_ID" >/dev/null 2>&1 || true
            adb_s shell ime set "$IME_ID" >/dev/null 2>&1 || die "could not select $IME_ID"
            say "selected $IME_ID"
            ;;
        disable)
            ime_installed || { say "ADBKeyboard not installed"; return 0; }
            # Leave the device as a fresh boot would: the system keyboard takes over again.
            adb_s shell ime reset >/dev/null 2>&1 || true
            say "reset to the system keyboard ($(adb_s shell settings get secure default_input_method | tr -d '\r'))"
            ;;
        status)
            say "package:  $IME_PKG $(ime_installed && echo installed || echo 'NOT installed')"
            say "enabled:  $(ime_enabled && echo yes || echo no)"
            say "selected: $(ime_selected && echo yes || echo "no ($(adb_s shell settings get secure default_input_method | tr -d '\r'))")"
            say "apk:      $([[ -f "$IME_APK" ]] && echo "$IME_APK" || echo '<not downloaded>')"
            ;;
        *)
            die "usage: emu.sh ime <install|enable|disable|status>"
            ;;
    esac
}

# ---------------------------------------------------------------- observation

cmd_shot() {
    require_device
    local name="${1:-}"
    if [[ -z "$name" ]]; then name="shot-$(date +%H%M%S)"; fi
    local file="$OUT/$name.png"
    adb_s exec-out screencap -p >"$file" 2>/dev/null
    [[ -s "$file" ]] || die "screencap failed"
    say "$file"
}

_dump_xml() {
    local attempt
    for attempt in 1 2 3; do
        if adb_s shell uiautomator dump --compressed /sdcard/emu_ui.xml >/dev/null 2>&1 \
            && adb_s pull /sdcard/emu_ui.xml "$UI_XML" >/dev/null 2>&1 \
            && [[ -s "$UI_XML" ]]; then
            return 0
        fi
        sleep 1
    done
    die "uiautomator dump failed (is the screen animating or locked? try: emu.sh status)"
}

cmd_dump() {
    require_device
    if [[ "${1:-}" == "--raw" ]]; then
        _dump_xml
        say "$UI_XML"
        return 0
    fi
    _dump_xml
    python3 "$ROOT/scripts/emu_ui.py" list "$UI_XML"
    warn "xml: $UI_XML"
}

# RTL proof without seeing the picture: every label's side of the screen centre, plus
# assertions that fail loudly (`sides "الملف الشخصي=L" "استكشف=R"`).
cmd_sides() {
    require_device
    _dump_xml
    local args=() label
    for label in "$@"; do args+=(--assert-side "$label"); done
    python3 "$ROOT/scripts/emu_ui.py" sides "$UI_XML" "${args[@]}"
}

cmd_texts() {
    require_device
    _dump_xml
    python3 "$ROOT/scripts/emu_ui.py" list --texts "$UI_XML"
}

cmd_wait_gone() {
    require_device
    local target="${1:-}" timeout="${2:-20}" started=$SECONDS
    [[ -n "$target" ]] || die "usage: emu.sh wait-gone <text|id:SUFFIX> [timeout-seconds]"
    while (( SECONDS - started < timeout )); do
        if ! _visible "$target"; then
            say "gone '${target}' after $((SECONDS - started))s"
            return 0
        fi
        sleep 1
    done
    die "still visible after ${timeout}s: $target"
}

cmd_evidence() {
    require_device
    local name="${1:-evidence-$(date +%H%M%S)}" shot xml
    shot="$(cmd_shot "$name")" || exit 1
    _dump_xml
    xml="$OUT/$name.xml"
    cp "$UI_XML" "$xml"
    say "screenshot: $shot"
    say "ui-xml:     $xml"
    say "focus:      $(adb_s shell dumpsys window 2>/dev/null | tr -d '\r' | awk -F= '/mCurrentFocus/ {print $2; exit}')"
    say "labels:"
    python3 "$ROOT/scripts/emu_ui.py" list --texts "$xml" | head -n 25 | sed 's/^/  /'
}

cmd_compare() {
    local a="" b="" extra=()
    while (($#)); do
        case "$1" in
            --threshold|--ignore-top|--ignore-bottom|--ignore-left|--ignore-right)
                extra+=("$1" "${2:-0}"); shift ;;
            --threshold=*|--ignore-top=*|--ignore-bottom=*|--ignore-left=*|--ignore-right=*)
                extra+=("$1") ;;
            *) if [[ -z "$a" ]]; then a="$1"; elif [[ -z "$b" ]]; then b="$1"; fi ;;
        esac
        shift
    done
    [[ -n "$a" && -n "$b" ]] || die "usage: emu.sh compare A.png B.png [--threshold N] [--ignore-top N] [--ignore-bottom N]"
    [[ -f "$a" ]] || die "missing file: $a"
    [[ -f "$b" ]] || die "missing file: $b"
    local out="$OUT/diff-$(basename "${a%.*}")-$(basename "${b%.*}").png"
    python3 "$ROOT/scripts/emu_img.py" compare "$a" "$b" "${extra[@]}" --out "$out"
}

cmd_focus() {
    require_device
    adb_s shell dumpsys window 2>/dev/null | tr -d '\r' | grep -E 'mCurrentFocus|mFocusedApp' || true
    adb_s shell dumpsys input_method 2>/dev/null | tr -d '\r' | grep -E 'mInputShown|mIsInputViewShown' | head -2 || true
}

cmd_log() {
    require_device
    local lines="${1:-200}" pid
    pid="$(adb_s shell pidof "$PKG" 2>/dev/null | tr -d '\r')"
    if [[ -n "$pid" ]]; then
        adb_s logcat -d -v brief --pid="$pid" 2>/dev/null | tail -n "$lines"
    else
        warn "$PKG is not running; showing app-related log lines"
        adb_s logcat -d -v brief 2>/dev/null | grep -E "tvtracker|AndroidRuntime" | tail -n "$lines"
    fi
}

cmd_crash() {
    require_device
    say "--- crash buffer"
    adb_s logcat -d -b crash -v brief 2>/dev/null | tail -n 80
    say "--- exit info"
    adb_s shell dumpsys activity exit-info "$PKG" 2>/dev/null | tr -d '\r' | head -n 40
}

# One exit code for "is this screen healthy?": every label present, the process alive, and no
# fatal exception / ANR from this package since the crash buffer was last cleared. AGENTS.md
# asks for UI proof before "done"; this makes the proof a command instead of a reading exercise.
cmd_check() {
    require_device
    local labels=() timeout=20 clear=0
    while (($#)); do
        case "$1" in
            --timeout) shift; timeout="${1:-20}" ;;
            --clear-crash) clear=1 ;;
            -h|--help) die "usage: emu.sh check <label>... [--timeout S] [--clear-crash]" ;;
            *) labels+=("$1") ;;
        esac
        shift
    done
    (( clear )) && adb_s logcat -b crash -c >/dev/null 2>&1
    local failed=0 label point pid
    for label in "${labels[@]}"; do
        if point="$(_wait_any "$timeout" "$label")"; then
            say "ok   $label @ ${point// /,}"
        else
            say "FAIL $label (not on screen after ${timeout}s)"
            failed=1
        fi
    done
    pid="$(adb_s shell pidof "$PKG" 2>/dev/null | tr -d '\r')"
    if [[ -n "$pid" ]]; then
        say "ok   process alive (pid $pid)"
    else
        say "FAIL $PKG is not running"
        failed=1
    fi
    local crash anr
    crash="$(adb_s logcat -d -b crash -v brief 2>/dev/null | grep -m3 -E "FATAL EXCEPTION|ANR in")"
    if [[ -z "$crash" ]]; then
        say "ok   no fatal exception / ANR in the crash buffer"
    else
        say "FAIL crash buffer contains:"
        printf '%s\n' "$crash" | sed 's/^/  /'
        failed=1
    fi
    (( failed )) && die "check failed (details above; screenshots: scripts/emu.sh shot NAME)"
    say "check OK (${#labels[@]} labels, process alive, crash buffer clean)"
}

# ---------------------------------------------------------------- input

_locate() {
    _dump_xml
    python3 "$ROOT/scripts/emu_ui.py" locate "$UI_XML" "$@"
}

_parse_point() { # $1="x y" -> echoes "x y" after validation
    [[ "$1" =~ ^[0-9]+[[:space:]][0-9]+$ ]] || return 1
    printf '%s' "$1"
}

# Resolves <text|id:SUFFIX|@X,Y> to "x y"; extra args go to emu_ui.py locate.
_locate_target() {
    local target="$1"
    shift
    case "$target" in
        @*) printf '%s\n' "${target#@}" | tr ',' ' ' ;;
        id:*) _locate --id "${target#id:}" "$@" ;;
        *) _locate --text "$target" "$@" ;;
    esac
}

cmd_tap() {
    require_device
    local target="${1:-}"
    shift || true
    [[ -n "$target" ]] || die "usage: emu.sh tap <text|desc|id:SUFFIX|@X,Y> [--index N] [--exact]"
    local point
    point="$(_locate_target "$target" "$@")" || exit 1
    point="$(_parse_point "$point")" || die "could not resolve a tap point for: $target"
    local x="${point% *}" y="${point#* }"
    adb_s shell input tap "$x" "$y"
    say "tapped ${target} @ ${x},${y}"
}

cmd_longtap() {
    require_device
    local target="${1:-}"
    shift || true
    [[ -n "$target" ]] || die "usage: emu.sh longtap <text|id:SUFFIX|@X,Y> [--index N]"
    local point
    point="$(_locate_target "$target" "$@")" || exit 1
    point="$(_parse_point "$point")" || die "could not resolve a tap point for: $target"
    local x="${point% *}" y="${point#* }"
    adb_s shell input swipe "$x" "$y" "$x" "$y" "${EMU_LONGPRESS_MS:-800}"
    say "long-pressed ${target} @ ${x},${y}"
}

cmd_swipe() {
    require_device
    local dir="${1:-up}" fraction="${2:-0.5}" size w h cx cy dist x1 y1 x2 y2
    size="$(screen_size)"; [[ -n "$size" ]] || die "cannot read screen size"
    w="${size%x*}"; h="${size#*x}"
    cx=$((w / 2)); cy=$((h / 2))
    case "$dir" in
        up|down)
            dist=$(awk -v h="$h" -v f="$fraction" 'BEGIN { printf "%d", h * f }')
            y1=$((cy + dist / 2)); y2=$((cy - dist / 2))
            x1=$cx; x2=$cx
            [[ "$dir" == "down" ]] && { y1=$((cy - dist / 2)); y2=$((cy + dist / 2)); }
            ;;
        left|right)
            dist=$(awk -v w="$w" -v f="$fraction" 'BEGIN { printf "%d", w * f }')
            x1=$((cx + dist / 2)); x2=$((cx - dist / 2))
            y1=$cy; y2=$cy
            [[ "$dir" == "right" ]] && { x1=$((cx - dist / 2)); x2=$((cx + dist / 2)); }
            ;;
        --raw)
            [[ $# -ge 5 ]] || die "usage: emu.sh swipe --raw X1 Y1 X2 Y2 [MS]"
            x1="$2"; y1="$3"; x2="$4"; y2="$5"; EMU_SWIPE_MS="${6:-${EMU_SWIPE_MS:-300}}"
            ;;
        *)
            die "usage: emu.sh swipe <up|down|left|right> [fraction 0..1]  |  swipe --raw X1 Y1 X2 Y2 [MS]"
            ;;
    esac
    adb_s shell input swipe "$x1" "$y1" "$x2" "$y2" "${EMU_SWIPE_MS:-300}"
    say "swiped ${dir} (${x1},${y1}) -> (${x2},${y2})"
}

cmd_key() {
    require_device
    local key="${1:-}"
    [[ -n "$key" ]] || die "usage: emu.sh key KEYCODE (e.g. KEYCODE_BACK)"
    adb_s shell input keyevent "$key"
    say "key $key"
}

cmd_type() {
    require_device
    local enter=0 clear=0 text=""
    while (($#)); do
        case "$1" in
            --enter) enter=1 ;;
            --clear) clear=1 ;;
            -h|--help) die "usage: emu.sh type [--clear] [--enter] <text>" ;;
            *) text="$1" ;;
        esac
        shift
    done
    [[ -n "$text" ]] || die "usage: emu.sh type [--clear] [--enter] <text>"
    # Broadcast typing lands in the focused field or nowhere: fail loudly instead of silently.
    _dump_xml >/dev/null 2>&1 || die "could not read the UI tree to find a focused field"
    python3 "$ROOT/scripts/emu_ui.py" focus "$UI_XML" >/dev/null 2>&1 \
        || die "no focused text field; tap it first (scripts/emu.sh tap \"<field label>\")"
    # A field that already holds text appends, so every second run would search for a
    # concatenation. --clear wipes it through the IME first.
    (( clear )) && { adb_s shell am broadcast -a ADB_CLEAR_TEXT >/dev/null 2>&1; sleep 0.3; }
    if has_non_ascii "$text"; then
        # `input text` drops everything above U+007F, so Arabic has to take the IME route.
        ensure_ime
        ime_send "$text"
        if (( enter )); then adb_s shell input keyevent KEYCODE_ENTER; fi
        say "typed ${#text} chars via IME$( (( enter )) && echo ' and pressed Enter')"
        return 0
    fi
    local payload="${text// /%s}"
    adb_s shell "input text $(_remote_squote "$payload")"
    if (( enter )); then adb_s shell input keyevent KEYCODE_ENTER; fi
    say "typed ${#text} chars$( (( enter )) && echo ' and pressed Enter')"
}

cmd_paste() {
    require_device
    local text="${1:-}"
    [[ -n "$text" ]] || die "usage: emu.sh paste <text>  (types it through the ADBKeyboard IME)"
    _dump_xml >/dev/null 2>&1 || die "could not read the UI tree to find a focused field"
    python3 "$ROOT/scripts/emu_ui.py" focus "$UI_XML" >/dev/null 2>&1 \
        || die "no focused text field; tap it first (scripts/emu.sh tap \"<field label>\")"
    # This API 35 image has no `cmd clipboard`, so the clipboard route never worked; the IME
    # broadcast does, and it is the same path as `type` with non-ASCII text.
    ensure_ime
    ime_send "$text"
    say "pasted ${#text} chars"
}

_visible() { # <target>; no output, just the exit status
    _locate_target "$1" >/dev/null 2>&1
}

_wait_any() { # <timeout> <target>... -> "x y"
    local timeout="$1" end=$((SECONDS + ${1:-0})) target point
    shift
    while (( SECONDS < end )); do
        for target in "$@"; do
            if point="$(_locate_target "$target" 2>/dev/null)"; then
                printf '%s\n' "$point"
                return 0
            fi
        done
        sleep 1
    done
    return 1
}

cmd_wait() {
    require_device
    local target="" timeout=20 point_only=0 found started=$SECONDS
    while (($#)); do
        case "$1" in
            --point) point_only=1 ;;
            --timeout) shift; timeout="${1:-20}" ;;
            *) if [[ -z "$target" ]]; then target="$1"; elif [[ "$1" =~ ^[0-9]+$ ]]; then timeout="$1"; fi ;;
        esac
        shift
    done
    [[ -n "$target" ]] || die "usage: emu.sh wait <text|id:SUFFIX> [timeout-seconds] [--point]"
    if found="$(_wait_any "$timeout" "$target")"; then
        if (( point_only )); then
            # Coordinates only: lets the caller tap a short-lived snackbar without another dump.
            say "${found// /,}"
        else
            say "found '${target}' after $((SECONDS - started))s at $(tr ' ' ',' <<<"$found")"
        fi
        return 0
    fi
    die "timed out after ${timeout}s waiting for: $target"
}

# ---------------------------------------------------------------- recording

cmd_record() {
    require_device
    local action="${1:-}" name="${2:-rec-$(date +%H%M%S)}"
    case "$action" in
        start)
            adb_s shell "screenrecord --bit-rate ${EMU_BITRATE:-4000000} --time-limit 180 /sdcard/${name}.mp4" \
                >/dev/null 2>&1 &
            echo "$name" >"$OUT/record.name"
            echo $! >"$OUT/record.pid"
            sleep 1
            say "recording -> $OUT/${name}.mp4 (stop with: scripts/emu.sh record stop)"
            ;;
        stop)
            if [[ -f "$OUT/record.name" ]]; then name="$(cat "$OUT/record.name")"; fi
            adb_s shell pkill -INT screenrecord >/dev/null 2>&1 || true
            local deadline=$((SECONDS + 10))
            while (( SECONDS < deadline )); do
                adb_s shell ls "/sdcard/${name}.mp4" >/dev/null 2>&1 && break
                sleep 1
            done
            sleep 1
            adb_s pull "/sdcard/${name}.mp4" "$OUT/${name}.mp4" >/dev/null 2>&1 \
                || die "recording file not found on device"
            adb_s shell rm -f "/sdcard/${name}.mp4" >/dev/null 2>&1 || true
            [[ -f "$OUT/record.pid" ]] && kill "$(cat "$OUT/record.pid")" 2>/dev/null || true
            rm -f "$OUT/record.pid" "$OUT/record.name"
            say "$OUT/${name}.mp4"
            ;;
        *)
            die "usage: emu.sh record start [NAME] | record stop"
            ;;
    esac
}

cmd_frames() {
    local file="" count=8 motion=0
    while (($#)); do
        case "$1" in
            --motion) motion=1 ;;
            --motion=*) motion=1; EMU_SCENE="${1#*=}" ;;
            -h|--help) die "usage: emu.sh frames <video.mp4> [count] [--motion[=threshold]]" ;;
            *) if [[ -z "$file" ]]; then file="$1"; elif [[ "$1" =~ ^[0-9]+$ ]]; then count="$1"; fi ;;
        esac
        shift
    done
    [[ -f "$file" ]] || die "usage: emu.sh frames <video.mp4> [count] [--motion]"
    command -v ffmpeg >/dev/null || die "ffmpeg is required"
    local dir="$OUT/frames"
    rm -rf "$dir"; mkdir -p "$dir"
    local base; base="$(basename "${file%.*}")"
    if (( motion )); then
        # Keep only the frames where the picture actually changed: ideal for proof that a
        # swipe/pager/undo moved something, without 200 frames of an idle screen.
        ffmpeg -y -v error -i "$file" \
            -vf "select='gt(scene,${EMU_SCENE:-0.02})',setpts=N/FRAME_RATE/TB" -vsync vfr \
            "$dir/${base}-%02d.png" || die "ffmpeg failed"
    else
        local duration fps
        duration="$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$file")"
        [[ -n "$duration" && "$duration" != "N/A" ]] || die "cannot read video duration"
        fps="$(awk -v c="$count" -v d="$duration" 'BEGIN { if (d <= 0) d = 1; printf "%.6f", c / d }')"
        ffmpeg -y -v error -i "$file" -vf "fps=$fps" "$dir/${base}-%02d.png" || die "ffmpeg failed"
    fi
    local frames
    frames="$(find "$dir" -name '*.png' | sort)"
    [[ -n "$frames" ]] || die "no frames extracted (nothing moved?)"
    say "frames in $dir:"
    printf '%s\n' "$frames"
}

# ---------------------------------------------------------------- smoke

# Dismisses the first-run tour and the notification-permission dialog if either is up.
# Called by every flow that needs the app's own screens, so it never guesses blindly.
_clear_first_run() {
    if _visible id:permission_allow_button; then
        say "permission dialog: allowing"
        cmd_tap id:permission_allow_button >/dev/null
    fi
    # The tour keeps its "skip" label in both locales.
    local label
    for label in "تخطَّ" "تخطّي" "Skip"; do
        if _visible "$label"; then
            say "onboarding detected, skipping"
            cmd_tap "$label" >/dev/null
            sleep 1
            return 0
        fi
    done
    return 1
}

cmd_smoke() {
    local install=1
    while (($#)); do
        case "$1" in
            --no-install) install=0 ;;
            *) die "usage: emu.sh smoke [--no-install]" ;;
        esac
        shift
    done
    cmd_boot
    if (( install )); then
        cmd_install --grant
    fi
    # Force-stop first: a pending screen from an earlier session would hide the home tab.
    cmd_restart >/dev/null
    _clear_first_run || true
    local found
    if ! found="$(_wait_any 20 "استكشف" "Explore")"; then
        cmd_shot smoke-fail >/dev/null 2>&1 || true
        die "home tab did not appear; see $OUT/smoke-fail.png"
    fi
    say "home at ${found// /,}"
    local shot labels
    shot="$(cmd_shot smoke)" || exit 1
    labels="$(cmd_texts)" || die "could not read the UI tree after launch"
    say "visible labels:"
    printf '%s\n' "$labels" | head -n 20 | sed 's/^/  /'
    say "smoke OK ($shot)"
}

# ---------------------------------------------------------------- notification proof

# The posted notifications for our package, one per line (id + channel), from the system service.
notif_records() {
    adb_s shell dumpsys notification --noredact 2>/dev/null | tr -d '\r' \
        | grep -oE "NotificationRecord\(0x[0-9a-f]+: pkg=$PKG .*channel=[^ ]+" | sed 's/NotificationRecord(0x[0-9a-f]*: //'
}

_ensure_visible() { # <text|id:..> [max-swipes] -> 0 when on screen, scrolling up as needed
    local target="$1" tries="${2:-6}" i
    _visible "$target" && return 0
    for ((i = 0; i < tries; i++)); do
        cmd_swipe up 0.5 >/dev/null 2>&1 || return 1
        sleep 1
        _visible "$target" && return 0
    done
    return 1
}

# Sends the app's own test notification and proves the system posted it. The UI is only a
# trigger; the evidence is the NotificationRecord in dumpsys, which is what a user's device shows.
cmd_notify() {
    require_device
    local timeout=20
    while (($#)); do
        case "$1" in
            --timeout) shift; timeout="${1:-20}" ;;
            -h|--help) die "usage: emu.sh notify [--timeout SECONDS]" ;;
            *) die "notify: unknown argument $1" ;;
        esac
        shift
    done
    adb_s shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
    local before after
    before="$(notif_records)"
    cmd_launch "tvt://notifications" >/dev/null || exit 1
    # A first-run tour (or the permission dialog) can sit on top of the deep link.
    _clear_first_run || true
    local point
    # The notifications tab *is* the settings screen (Trakt's shape): one switch, one delivery
    # time, and the test button. A fresh install can land on another tab after the tour, so fall
    # back to tapping the bottom tab before giving up on the screen.
    if ! _wait_any 6 "الإشعارات" "Notifications" >/dev/null; then
        point="$(_wait_any 10 "الإشعارات" "Notifications")" \
            || die "notification tab not found (screen did not open?)"
        adb_s shell input tap $(_parse_point "$point") >/dev/null
    fi
    _wait_any 10 "وقت الإشعار" "Notification Time" >/dev/null \
        || die "notification settings screen did not open"
    if ! _wait_any 15 "إرسال" "Send" >/dev/null; then
        adb_s shell input swipe 540 1800 540 600 400 >/dev/null
        point="$(_wait_any 6 "إرسال" "Send")" \
            || die "could not scroll to the test-notification button"
    fi
    point="$(_wait_any 5 "إرسال" "Send")" || die "test button disappeared"
    adb_s shell input tap $(_parse_point "$point") >/dev/null
    local deadline=$((SECONDS + timeout))
    while (( SECONDS < deadline )); do
        after="$(notif_records)"
        if [[ -n "$(comm -13 <(sort <<<"$before") <(sort <<<"$after"))" ]]; then
            say "posted:"
            comm -13 <(sort <<<"$before") <(sort <<<"$after") | sed 's/^/  /'
            say "channel seen: $(adb_s shell dumpsys notification --noredact 2>/dev/null | tr -d '\r' | grep -oE 'tvt_[a-z_]+_v[0-9]+' | sort -u | tr '\n' ' ')"
            say "notification OK (1 new record for $PKG)"
            return 0
        fi
        sleep 1
    done
    cmd_shot notify-fail >/dev/null 2>&1 || true
    adb_s shell dumpsys notification --noredact 2>/dev/null | tr -d '\r' | grep -m3 "$PKG" >&2 || true
    die "no notification appeared within ${timeout}s (see $OUT/notify-fail.png)"
}

# ---------------------------------------------------------------- instrumented tests

# The androidTest suites only run on a device; this points Gradle at the emulator and keeps the
# AGENTS.md gate environment (LC_ALL in particular) so KSP is not tempted to localise numbers.
cmd_androidtest() {
    require_device
    local modules=() arg
    for arg in "$@"; do
        case "$arg" in
            -h|--help) die "usage: emu.sh androidtest [module...]  (default: all modules with androidTest)" ;;
            *) modules+=("${arg#:}") ;;
        esac
    done
    if [[ ${#modules[@]} -eq 0 ]]; then
        # Every module that actually has instrumented sources, so a new suite is picked up
        # without editing the script.
        while IFS= read -r dir; do
            modules+=("$(realpath --relative-to="$ROOT" "$(dirname "$(dirname "$dir")")" | tr '/' ':')")
        done < <(find "$ROOT" -path '*/build' -prune -o -type d -name androidTest -print 2>/dev/null | sort)
    fi
    [[ ${#modules[@]} -gt 0 ]] || die "no module has androidTest sources"
    local tasks=() module
    for module in "${modules[@]}"; do
        tasks+=(":${module}:connectedDebugAndroidTest")
    done
    say "running on $SERIAL: ${tasks[*]}"
    local gradle="$ROOT/gradlew"
    # Keep the app installed: Gradle uninstalls it after the run by default, which wipes the very
    # data a verification pass needs (lists, marks, ratings) and silently changes the next check.
    ANDROID_SERIAL="$SERIAL" LC_ALL=C.UTF-8 \
        JAVA_HOME="${JAVA_HOME:-$HOME/.local/share/jdk/current}" ANDROID_HOME="$ANDROID_HOME" \
        "$gradle" "${tasks[@]}" --console=plain \
        -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true \
        || die "instrumented tests failed (reports: */build/reports/androidTests/)"
    say "instrumented tests passed"
}

# ---------------------------------------------------------------- dispatch

usage() {
    cat <<'EOF'
usage: scripts/emu.sh COMMAND [ARGS]

Device lifecycle
  doctor                    check SDK/AVD/KVM/tools
  boot [--cold|--wipe] [--restart]
                            start tvt35 headless with host GPU, 4 cores, 4GB RAM;
                            (default: persistent data partition, no snapshot;
                             --cold: same; --wipe: erase data)
  stop                      shut the emulator down
  status                    serial, boot state, screen, focused window, app pid
  install [APK] [--grant]   install the debug APK (default app/build/.../app-debug.apk)
  launch [URI]              launch the app, or open a deep link (tvt://..., https://...)
  restart [URI]             force-stop then launch
  stop-app | reset-app      force-stop app | wipe app data (back to onboarding)
  grant [PERMISSION]        grant a runtime permission (default POST_NOTIFICATIONS)
  locale <ar|en>            set the app locale and restart the app
  ime <install|enable|disable|status>
                            Arabic/Unicode input (ADBKeyboard; `type` installs it on demand)

Observation
  shot [NAME]               screenshot -> build/emu/NAME.png (prints the path)
  dump [--raw]              readable uiautomator tree (or the raw xml path)
  texts                     just the visible labels, one per line
  sides [LABEL=L|R]...      which side of the centre each label sits on (RTL evidence);
                            each assertion either passes or exits 1
  wait <text|id:SUFFIX> [s] [--point]
                            wait until a label appears (default 20s); --point prints x,y
  wait-gone <text|id:SUFFIX> [s]
                            wait until a label disappears (default 20s)
  evidence [NAME]            screenshot + ui xml + focus + labels in one go
  compare A.png B.png [--threshold N] [--ignore-top N] [--ignore-bottom N]
                            pixel diff + diff image; exit 0 changed, 1 identical
  focus                     focused window and keyboard state
  log [LINES]               recent logcat for the app process
  crash                     crash buffer + last exit info
  check <label>... [--timeout S] [--clear-crash]
                            exit 0 only if every label is visible, the process is alive and
                            the crash buffer has no FATAL/ANR (--clear-crash resets it first)

Input
  tap <text|id:SUFFIX|@X,Y> [--index N] [--exact]
  longtap <text|id:SUFFIX|@X,Y>
  swipe <up|down|left|right> [fraction]   |   swipe --raw X1 Y1 X2 Y2 [MS]
  key <KEYCODE>             e.g. KEYCODE_BACK, KEYCODE_ENTER
  type [--clear] [--enter] <text>
                            type text into the focused field (ASCII via `input text`;
                            Arabic/Unicode through the ADBKeyboard IME); --clear empties it first
  paste <text>              same IME route, kept for scripts that already call it

Evidence
  record start [NAME] | stop    screen recording (mp4 in build/emu/)
  frames <video.mp4> [count]    extract evenly spaced PNG frames
  smoke [--no-install]          boot + install + launch + prove the home tab
  notify [--timeout S]          send the app's test notification and read it back from
                                dumpsys (proof it truly posted), exit 0 only then
  androidtest [module...]       run connectedDebugAndroidTest on this emulator
                                (default: every module with androidTest sources)

Examples
  scripts/emu.sh smoke
  scripts/emu.sh tap "مكتبتي" && scripts/emu.sh shot library
  scripts/emu.sh tap "بحث" && scripts/emu.sh type --enter "الفيل الأزرق" && scripts/emu.sh texts
  scripts/emu.sh notify
  scripts/emu.sh androidtest core:database
  xy=$(scripts/emu.sh wait --point "تراجع" 5) && scripts/emu.sh tap "@$xy"
  scripts/emu.sh record start swipe && scripts/emu.sh swipe up && scripts/emu.sh record stop
EOF
}

command="${1:-help}"
shift || true
case "$command" in
    doctor) cmd_doctor "$@" ;;
    boot) cmd_boot "$@" ;;
    stop) cmd_stop "$@" ;;
    status) cmd_status "$@" ;;
    install) cmd_install "$@" ;;
    launch|open) cmd_launch "$@" ;;
    restart) cmd_restart "$@" ;;
    stop-app) cmd_stop_app "$@" ;;
    reset-app) cmd_reset_app "$@" ;;
    grant) cmd_grant "$@" ;;
    locale) cmd_locale "$@" ;;
    ime) cmd_ime "$@" ;;
    shot|screenshot) cmd_shot "$@" ;;
    dump) cmd_dump "$@" ;;
    texts) cmd_texts "$@" ;;
    sides) cmd_sides "$@" ;;
    evidence) cmd_evidence "$@" ;;
    compare) cmd_compare "$@" ;;
    focus) cmd_focus "$@" ;;
    log) cmd_log "$@" ;;
    crash) cmd_crash "$@" ;;
    check) cmd_check "$@" ;;
    tap) cmd_tap "$@" ;;
    longtap) cmd_longtap "$@" ;;
    swipe) cmd_swipe "$@" ;;
    key) cmd_key "$@" ;;
    type) cmd_type "$@" ;;
    paste) cmd_paste "$@" ;;
    wait) cmd_wait "$@" ;;
    wait-gone) cmd_wait_gone "$@" ;;
    record) cmd_record "$@" ;;
    frames) cmd_frames "$@" ;;
    smoke) cmd_smoke "$@" ;;
    notify) cmd_notify "$@" ;;
    androidtest|connectedtest) cmd_androidtest "$@" ;;
    help|-h|--help) usage ;;
    *) usage >&2; die "unknown command: $command" ;;
esac
