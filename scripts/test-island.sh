#!/usr/bin/env bash
set -euo pipefail

adb install -r app/build/outputs/apk/debug/app-debug.apk

# Grant permissions for accessibility & notification listener
adb shell settings put secure enabled_accessibility_services com.pickle.dynamicisland/com.pickle.dynamicisland.island.IslandAccessibilityService
adb shell settings put secure accessibility_enabled 1
adb shell cmd notification allow_listener com.pickle.dynamicisland/com.pickle.dynamicisland.island.IslandNotificationListener || true

# Launch app and capture initial state
adb shell am start -n com.pickle.dynamicisland/.MainActivity
sleep 4
adb exec-out screencap -p > shot-01-app-idle.png

# Home screen idle
adb shell input keyevent KEYCODE_HOME
sleep 3
adb exec-out screencap -p > shot-02-home-idle.png

# Tap pill in portrait (top center)
W=$(adb shell wm size | awk '{print $3}' | cut -dx -f1)
adb shell input tap $((W / 2)) 60
sleep 2
adb exec-out screencap -p > shot-03-portrait-tap.png

# Collapse back
adb shell input tap $((W / 2)) 60
sleep 2

# Battery charge simulation (5s expand then return)
adb shell dumpsys battery set level 55
adb shell dumpsys battery unplug
sleep 1
adb shell dumpsys battery set ac 1
sleep 2
adb exec-out screencap -p > shot-04-charge-alert.png
sleep 5
adb exec-out screencap -p > shot-05-charge-after5s.png

# Landscape rotation test
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
sleep 3
adb exec-out screencap -p > shot-06-landscape-idle.png

# Tap pill in landscape (top center of landscape screen)
LW=$(adb shell wm size | awk '{print $3}' | cut -dx -f2)
# In landscape, width becomes the larger dimension (e.g. 2400)
adb shell input tap $((LW / 2)) 60
sleep 2
adb exec-out screencap -p > shot-07-landscape-tap.png

# Restore portrait
adb shell settings put system user_rotation 0
sleep 2
