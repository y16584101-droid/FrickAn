#!/usr/bin/env bash
# Pickle Island (v2.4.2) emulator smoke test.
#
# Produces shot-01..shot-09 PNGs, shot-demo.mp4 (a screen recording of the whole run) and
# shot-logcat.txt / shot-window.txt (diagnostics) in the repository root; the workflow uploads
# everything matching shot-* as the island-screenshots artifact.
#
# Notes learned from the previous runs:
#  * The island sits just under the status bar: its content top is statusBar + offsetY (≈28dp), so
#    the pill occupies roughly y=75..164px on 1080x2400 @ 420dpi. Taps must land at y≈120 inside
#    that band; y=60 fell in the transparent shadow margin and did nothing, y=140 only just worked.
#  * `wm set-user-rotation` does not exist on API 34 ("Unknown command: set-user-rotation") and
#    `settings put system user_rotation 1` alone does not turn the launcher. `adb emu rotate` does,
#    and mRotation=ROTATION_90/270 is the proof it happened.
#  * Charging is simulated with both `set ac 1` and `set status 2`, so the battery reports
#    BATTERY_STATUS_CHARGING and the 5s charge card is what gets tested.
set -uo pipefail

TAP_Y=120
TAG="PickleIsland"

say() { echo "=== $*"; }

shot() {
  adb exec-out screencap -p > "$1"
  echo "captured $1 ($(wc -c < "$1") bytes)"
}

rotation_now() {
  adb shell dumpsys window 2>/dev/null | grep -m1 -o 'mRotation=ROTATION_[0-9]*' |
    tr -dc '0-9' || true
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
PORTRAIT_W=${SIZE%x*}
PORTRAIT_H=${SIZE#*x}
echo "physical size ${PORTRAIT_W}x${PORTRAIT_H}"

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
adb shell screenrecord --size 720x1600 --bit-rate 5000000 --time-limit 170 /sdcard/shot-demo.mp4 &
REC_STARTED=$!
sleep 2

# ---- portrait: tap the pill open, then closed ---------------------------------------------
say "portrait tap (y=${TAP_Y}) -> expanded card"
adb shell input tap $((PORTRAIT_W / 2)) "$TAP_Y"
sleep 3
shot shot-03-portrait-tap.png

say "portrait tap again -> collapse"
adb shell input tap $((PORTRAIT_W / 2)) "$TAP_Y"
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
adb shell input tap $((PORTRAIT_W / 2)) "$TAP_Y"
sleep 2
adb shell input tap $((PORTRAIT_W / 2)) "$TAP_Y"
sleep 3
shot shot-07-compact-charge-pill.png

# ---- landscape: actually turn the display ------------------------------------------------
say "rotate to landscape"
LAND_OK=0
for attempt in 1 2 3 4; do
  adb emu rotate >/dev/null 2>&1 || true
  sleep 3
  ROT=$(rotation_now)
  echo "rotate attempt ${attempt}: mRotation=${ROT:-unknown}"
  if [ "$ROT" = "1" ] || [ "$ROT" = "3" ]; then LAND_OK=1; break; fi
done
if [ "$LAND_OK" != "1" ]; then
  say "adb emu rotate did not work - trying user_rotation"
  adb shell settings put system accelerometer_rotation 0 || true
  adb shell settings put system user_rotation 1 || true
  sleep 4
  echo "mRotation after user_rotation=$(rotation_now)"
fi
adb shell dumpsys window 2>/dev/null | grep -m3 -i 'mRotation\|mCurrentRotation' || true

say "back to the home screen in landscape"
adb shell input keyevent KEYCODE_HOME
sleep 4
shot shot-08-landscape-idle.png

say "landscape tap at (${PORTRAIT_H}/2, ${TAP_Y})"
adb shell input tap $((PORTRAIT_H / 2)) "$TAP_Y"
sleep 3
shot shot-09-landscape-tap.png

# ---- restore ------------------------------------------------------------------------------
say "restore portrait and battery"
adb shell settings put system accelerometer_rotation 1 || true
adb shell settings put system user_rotation 0 || true
adb shell dumpsys battery reset || true
sleep 2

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
adb shell dumpsys window windows 2>/dev/null |
  grep -A 12 'com.pickle.dynamicisland' > shot-window.txt || true
adb shell wm size > shot-wm-size.txt 2>/dev/null || true
echo "--- logcat ---"
cat shot-logcat.txt || true
echo "--- end logcat ---"

ls -la shot-* 2>/dev/null || true
wait "$REC_STARTED" 2>/dev/null || true
echo "done"
