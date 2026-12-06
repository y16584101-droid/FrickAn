#!/usr/bin/env bash
# Pickle Island (v2.4.1) emulator smoke test.
#
# Produces shot-01..shot-10 PNGs, shot-demo.mp4 (a screen recording of the whole run) and
# shot-logcat.txt / shot-window*.txt / shot-wm-*.txt (diagnostics) in the repository root; the
# workflow uploads everything matching shot-* as the island-screenshots artifact.
#
# Things this script learned the hard way:
#  * Never guess the pill's screen position. Its content top is statusBar + offsetY (the status bar
#    was 63px on one emulator boot and 128px on another), so the tap point is read from the overlay
#    window's own frame in dumpsys instead.
#  * `wm set-user-rotation` does not exist on API 34, `adb emu rotate` and
#    `settings put system user_rotation` are ignored while the portrait-locked Pixel Launcher is in
#    front. Real rotation is attempted with Settings open; if the display still refuses, the
#    display size is swapped (2400x1080) which puts the window in the exact same landscape code
#    path the phone uses when it is turned sideways.
#  * Charging is simulated with both `set ac 1` and `set status 2`, so the battery reports
#    BATTERY_STATUS_CHARGING and the 5s charge card is what gets tested.
set -uo pipefail

TAG="PickleIsland"
FALLBACK_TAP_Y=180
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

# Taps the middle of the main island window: the pill sits 20dp (52px) below its top edge and is
# 34dp (89px) tall, so 37dp (96px) down from the window's top edge is dead centre.
pill_point() {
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
        x1, y1, x2, y2 = map(int, fr.groups())
        print((x1 + x2) // 2, y1 + 96)
        break
PY
}

tap_pill() {
  local point x y
  point=$(pill_point)
  x=$(echo "$point" | awk '{print $1}')
  y=$(echo "$point" | awk '{print $2}')
  if [ -z "${x:-}" ] || [ -z "${y:-}" ]; then
    x=$((SCREEN_W / 2))
    y=$FALLBACK_TAP_Y
    echo "  (no window frame found, falling back to ${x},${y})"
  fi
  echo "  tap the pill at (${x}, ${y})"
  adb shell input tap "$x" "$y"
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
sleep 4
shot shot-01-app-idle.png

say "home"
adb shell input keyevent KEYCODE_HOME
sleep 3
shot shot-02-home-idle.png

# ---- screen recording, so the whole choreography is watchable afterwards -------------------
say "start screen recording"
adb shell rm -f /sdcard/shot-demo.mp4 || true
adb shell screenrecord --size 720x1600 --bit-rate 5000000 --time-limit 200 /sdcard/shot-demo.mp4 &
REC_STARTED=$!
sleep 2

# ---- portrait: tap the pill open, then closed ---------------------------------------------
say "portrait tap -> expanded card"
tap_pill
sleep 3
shot shot-03-portrait-tap.png

say "portrait tap again -> collapse"
tap_pill
sleep 3
shot shot-04-collapsed-again.png

# ---- charging: the 5s card must close on its own -----------------------------------------
say "simulate charging at 55%"
adb shell dumpsys battery unplug
adb shell dumpsys battery set level 55
sleep 1
adb shell dumpsys battery set ac 1
adb shell dumpsys battery set status 2
sleep 2
shot shot-05-charge-alert.png

say "wait out the 5s card (+9s margin) - it must be gone"
sleep 9
shot shot-06-charge-after5s.png

say "tap open + collapse while charging -> compact pill with the charge chip"
tap_pill
sleep 2
tap_pill
sleep 3
shot shot-07-compact-charge-pill.png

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
  say "the display refuses to turn (portrait-locked launcher/Settings) - swapping the display size instead"
  adb shell wm size 2400x1080
  sleep 5
  echo "wm size now: $(adb shell wm size | tr -d '\r')"
else
  say "display rotated for real"
fi

say "landscape idle"
sleep 2
shot shot-08-landscape-idle.png

say "landscape tap -> wide card"
tap_pill
sleep 3
shot shot-09-landscape-tap.png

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
echo "--- logcat ---"
cat shot-logcat.txt || true
echo "--- end logcat ---"

ls -la shot-* 2>/dev/null || true
wait "$REC_STARTED" 2>/dev/null || true
echo "done"
