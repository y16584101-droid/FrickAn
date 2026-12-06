#!/usr/bin/env bash
# Pickle Island (v2.4.1) emulator smoke test.
#
# Produces shot-01..shot-08 PNGs plus shot-demo.mp4 (a full screen recording of the run) in the
# repository root; the workflow uploads everything matching shot-* as the island-screenshots
# artifact.
#
# Notes learned from the v2.4.0 run:
#  * The pill's tap target is NOT y=60. With the island sitting just under the status bar the pill
#    occupies roughly y=73..162px (1080x2400 @ 420dpi), so y=140 is safely inside it in both the
#    old and the new window geometry. y=60 fell into the empty shadow margin and did nothing.
#  * `settings put system user_rotation 1` alone does not rotate the launcher. `wm
#    set-user-rotation lock 1` is what actually turns the display, and the Settings app is opened
#    as a fallback activity that is guaranteed to accept landscape.
#  * Charging is simulated with both `set ac 1` and `set status 2`, so the battery reports
#    BATTERY_STATUS_CHARGING instead of only "AC plugged", which is what the app reads.
set -uo pipefail

SHOT_TAP_Y=140

say() { echo "=== $*"; }

shot() {
  adb exec-out screencap -p > "$1"
  echo "captured $1 ($(wc -c < "$1") bytes)"
}

screen_size() {
  adb shell wm size | awk '{print $3}' | tr -d '\r'
}

rotation_now() {
  adb shell dumpsys input 2>/dev/null | grep -m1 -i 'SurfaceOrientation' | tr -dc '0-9'
}

say "install"
adb install -r app/build/outputs/apk/debug/app-debug.apk

say "grant accessibility + notification listener"
adb shell settings put secure enabled_accessibility_services com.pickle.dynamicisland/com.pickle.dynamicisland.island.IslandAccessibilityService
adb shell settings put secure accessibility_enabled 1
adb shell cmd notification allow_listener com.pickle.dynamicisland/com.pickle.dynamicisland.island.IslandNotificationListener || true

say "clean battery state (unplugged, discharging)"
adb shell dumpsys battery reset || true
adb shell settings put system accelerometer_rotation 1 || true
sleep 1

SIZE=$(screen_size)
PORTRAIT_W=${SIZE%x*}
PORTRAIT_H=${SIZE#*x}
echo "physical size ${PORTRAIT_W}x${PORTRAIT_H}"
# After a rotation to landscape the visible width is the taller physical edge.
LAND_W=$PORTRAIT_H
LAND_H=$PORTRAIT_W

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
say "portrait tap (y=${SHOT_TAP_Y}) -> expanded card"
adb shell input tap $((PORTRAIT_W / 2)) "$SHOT_TAP_Y"
sleep 2
shot shot-03-portrait-tap.png

say "portrait tap again -> collapse"
adb shell input tap $((PORTRAIT_W / 2)) "$SHOT_TAP_Y"
sleep 2

# ---- charging: the 5s alert, then the compact charge pill ----------------------------------
say "simulate charging at 55%"
adb shell dumpsys battery unplug
adb shell dumpsys battery set level 55
sleep 1
adb shell dumpsys battery set ac 1
adb shell dumpsys battery set status 2
sleep 2
shot shot-04-charge-alert.png

say "wait out the 5s alert (+2s margin)"
sleep 7
shot shot-05-charge-after6s.png

say "tap open + collapse while charging -> compact pill with the charge chip"
adb shell input tap $((PORTRAIT_W / 2)) "$SHOT_TAP_Y"
sleep 2
adb shell input tap $((PORTRAIT_W / 2)) "$SHOT_TAP_Y"
sleep 3
shot shot-06-compact-charge-pill.png

# ---- landscape: force the display round, then tap the pill --------------------------------
say "rotate to landscape"
adb shell am start -n com.android.settings/.Settings >/dev/null 2>&1 || true
sleep 2
adb shell settings put system accelerometer_rotation 0
adb shell wm set-user-rotation lock 1 || adb shell wm user-rotation lock 1 || true
adb shell settings put system user_rotation 1
sleep 3
ROT=$(rotation_now)
echo "rotation now: ${ROT:-unknown}"
if [ "$ROT" != "1" ]; then
  say "still not rotated - reopening Settings and retrying"
  adb shell am start -n com.android.settings/.Settings >/dev/null 2>&1 || true
  sleep 2
  adb shell wm set-user-rotation lock 1 || true
  sleep 3
  ROT=$(rotation_now)
  echo "rotation now: ${ROT:-unknown}"
fi
say "back to the home screen in landscape"
adb shell input keyevent KEYCODE_HOME
sleep 3
shot shot-07-landscape-idle.png

say "landscape tap at (${LAND_W}/2, ${SHOT_TAP_Y})"
adb shell input tap $((LAND_W / 2)) "$SHOT_TAP_Y"
sleep 3
shot shot-08-landscape-tap.png

# ---- restore ------------------------------------------------------------------------------
say "restore portrait and battery"
adb shell wm set-user-rotation lock 0 || true
adb shell settings put system user_rotation 0 || true
adb shell settings put system accelerometer_rotation 1 || true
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
ls -la shot-*.png shot-demo.mp4 2>/dev/null || true

wait "$REC_STARTED" 2>/dev/null || true
echo "done"
