#!/usr/bin/env bash
# Pickle Island (v2.4.1) emulator smoke test.
#
# Produces shot-01..shot-10 PNGs, shot-demo.mp4 (a screen recording of the whole run) and
# shot-logcat.txt / shot-window.txt / shot-wm-size.txt (diagnostics); the workflow uploads
# everything matching shot-* as the island-screenshots artifact.
#
# Things this script learned the hard way:
#  * Never hardcode the pill's screen position: its content top is statusBar + offsetY, and the
#    status bar measured 63px on one emulator boot and 128px on another. The tap point is read from
#    the overlay window's own frame in dumpsys (frame top + 37dp = the centre of the 34dp pill).
#  * The first `input tap` after the overlay window is created or re-pinned is swallowed, so every
#    tap is repeated until the window's own height proves the state actually changed.
#  * `wm set-user-rotation` does not exist on API 34, and user_rotation is ignored while the
#    portrait-locked Pixel Launcher is in front. Opening Settings first makes the display turn for
#    real (mRotation=90); swapping the display size is kept as a fallback.
#  * The emulator starts on AC at 100% and `dumpsys battery unplug` leaves EXTRA_STATUS at CHARGING,
#    so both the status and the plug are set explicitly to create a real unplugged -> plugged edge.
set -uo pipefail

TAG="PickleIsland"
DUMP=island-window-dump.txt

say() { echo "=== $*"; }

shot() {
  adb exec-out screencap -p > "$1"
  echo "captured $1 ($(wc -c < "$1") bytes)"
}

rotation_now() {
  adb shell dumpsys window 2>/dev/null | grep -m1 -o 'mRotation=ROTATION_[0-9]*' |
    tr -dc '0-9' || true
}

# x1 y1 x2 y2 of the main island overlay window (the one without a component name).
win_frame() {
  adb shell dumpsys window windows > "$DUMP" 2>/dev/null || true
  python3 - "$DUMP" <<'PY' 2>/dev/null || true
import re, sys
try:
    txt = open(sys.argv[1], encoding='utf-8', errors='replace').read()
except OSError:
    sys.exit(0)
for m in re.finditer(r'Window\{[^}]*com\.pickle\.dynamicisland\}:(.*?)(?=\n  Window #|\Z)', txt, re.S):
    fr = re.search(r'frame=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', m.group(1))
    if fr:
        print(*fr.groups())
        break
PY
}

win_height() {
  set -- $(win_frame)
  if [ $# -eq 4 ]; then
    echo $(( $4 - $2 ))
  else
    echo 0
  fi
}

tap_pill() {
  set -- $(win_frame)
  if [ $# -ne 4 ]; then
    echo "  (no window frame found, skipping the tap)"
    return 1
  fi
  local x=$(( ($1 + $3) / 2 ))
  local h=$(( $4 - $2 ))
  local y
  if [ "$h" -gt 300 ]; then
    # The card is open: tap well inside it, not in the empty band above it.
    y=$(( $2 + h * 3 / 4 ))
  else
    y=$(( $2 + 96 ))
  fi
  echo "  tap island at (${x}, ${y}) [window $1,$2 - $3,$4]"
  adb shell input tap "$x" "$y"
}

is_open() {
  [ "$(win_height)" -gt 300 ]
}

# Polls until the card has grown, so a shot is never taken mid-animation.
wait_open() {
  local i
  for i in 1 2 3 4 5 6; do
    if is_open; then return 0; fi
    sleep 1
  done
  return 1
}

# Taps until the window really is tall (card open) or short (pill) again.
ensure_open() {
  local i
  for i in 1 2 3 4; do
    if is_open; then echo "  state: card open"; return 0; fi
    tap_pill
    sleep 2
  done
  echo "  state: card open = $(is_open)"
}

ensure_closed() {
  local i
  for i in 1 2 3 4; do
    if ! is_open; then echo "  state: pill"; return 0; fi
    tap_pill
    sleep 2
  done
  echo "  state: card open = $(is_open)"
}

say "install"
adb install -r app/build/outputs/apk/debug/app-debug.apk

say "grant accessibility + notification listener"
adb shell settings put secure enabled_accessibility_services com.pickle.dynamicisland/com.pickle.dynamicisland.island.IslandAccessibilityService
adb shell settings put secure accessibility_enabled 1
adb shell cmd notification allow_listener com.pickle.dynamicisland/com.pickle.dynamicisland.island.IslandNotificationListener || true

say "clean state: unplugged, auto-rotate on, portrait"
adb shell dumpsys battery reset || true
adb shell settings put system accelerometer_rotation 1 || true
adb logcat -c || true
sleep 1

SIZE=$(adb shell wm size | awk '{print $3}' | tr -d '\r')
SCREEN_W=${SIZE%x*}
SCREEN_H=${SIZE#*x}
echo "physical size ${SCREEN_W}x${SCREEN_H}"

say "launch app"
adb shell am start -n com.pickle.dynamicisland/.MainActivity
sleep 9
shot shot-01-app-idle.png

say "home"
adb shell input keyevent KEYCODE_HOME
sleep 4
shot shot-02-home-idle.png

# ---- screen recording, so the whole choreography is watchable afterwards -------------------
say "start screen recording"
adb shell rm -f /sdcard/shot-demo.mp4 || true
adb shell screenrecord --size 720x1600 --bit-rate 5000000 --time-limit 200 /sdcard/shot-demo.mp4 &
REC_STARTED=$!
sleep 2

# ---- portrait: tap the pill open, then closed ---------------------------------------------
say "portrait: tap the pill open"
ensure_open
wait_open
sleep 3
shot shot-03-portrait-tap.png

say "portrait: tap again to collapse"
ensure_closed
sleep 2
shot shot-04-collapsed-again.png

# ---- charging: the 5s card must close on its own -----------------------------------------
say "simulate an unplugged battery at 55%"
adb shell dumpsys battery unplug
adb shell dumpsys battery set status 3
adb shell dumpsys battery set level 55
sleep 3
shot shot-05-battery-unplugged.png

say "plug the cable in -> 5s charge card"
adb shell dumpsys battery set ac 1
adb shell dumpsys battery set status 2
wait_open
sleep 2
shot shot-06-charge-alert.png

say "wait out the 5s card (+9s margin) - it must be gone"
sleep 9
shot shot-07-charge-after5s.png

say "while charging: open + collapse -> compact pill with the charge chip"
ensure_open
sleep 2
ensure_closed
sleep 3
shot shot-08-compact-charge-pill.png

# ---- landscape ---------------------------------------------------------------------------
say "rotate to landscape"
adb shell am start -n com.android.settings/.Settings >/dev/null 2>&1 || true
sleep 2
adb shell settings put system accelerometer_rotation 0 || true
ROTATED=0
for attempt in 1 2; do
  adb shell settings put system user_rotation "$attempt"
  sleep 3
  ROT=$(rotation_now)
  echo "user_rotation ${attempt} -> mRotation=${ROT:-unknown}"
  if [ "$ROT" != "0" ] && [ -n "${ROT:-}" ]; then ROTATED=1; break; fi
done
if [ "$ROTATED" != "1" ]; then
  say "the display refuses to turn - swapping the display size instead (same width>height path)"
  adb shell wm size 2400x1080
  sleep 5
  echo "wm size now: $(adb shell wm size | tr -d '\r')"
else
  say "display rotated for real"
fi

say "landscape idle"
sleep 3
shot shot-09-landscape-idle.png

say "landscape tap -> wide card"
ensure_open
wait_open
sleep 3
shot shot-10-landscape-tap.png

# ---- restore ------------------------------------------------------------------------------
say "restore portrait, size and battery"
adb shell wm size reset || true
adb shell settings put system accelerometer_rotation 1 || true
adb shell settings put system user_rotation 0 || true
adb shell dumpsys battery reset || true
sleep 3

say "stop screen recording"
REC_PID=$(adb shell pidof screenrecord | tr -d '\r')
if [ -n "${REC_PID:-}" ]; then
  adb shell kill -INT "$REC_PID" || true
else
  adb shell pkill -INT screenrecord || true
fi
sleep 4
adb pull /sdcard/shot-demo.mp4 shot-demo.mp4 || echo "WARNING: screen recording was not pulled"

# ---- diagnostics, uploaded alongside the screenshots --------------------------------------
say "collect diagnostics"
adb logcat -d -s "${TAG}:I" > shot-logcat.txt 2>/dev/null || true
adb shell dumpsys window windows 2>/dev/null > shot-window.txt || true
adb shell wm size > shot-wm-size.txt 2>/dev/null || true
echo "--- alert / battery summary ---"
grep -E "alert start|alert end|battery" shot-logcat.txt || true
echo "--- geometry summary ---"
grep -E "geometry" shot-logcat.txt || true
echo "--- end diagnostics ---"

ls -la shot-* 2>/dev/null || true
wait "$REC_STARTED" 2>/dev/null || true
echo "done"
