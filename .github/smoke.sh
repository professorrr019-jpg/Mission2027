#!/usr/bin/env bash
# Real run on an Android 14 emulator: install, launch, use the home screen, try floating (freeform) windows, then collect crashes.
L=smoke.log
: > $L
APK=proj/app/build/outputs/apk/debug/app-debug.apk
adb install -r -g $APK >> $L 2>&1 && echo "install ok" >> $L
adb shell pm grant com.mission.launcher android.permission.POST_NOTIFICATIONS 2>/dev/null
adb logcat -c
adb shell cmd package set-home-activity com.mission.launcher/.MainActivity >> $L 2>&1
adb shell am start -W -n com.mission.launcher/.MainActivity | grep -E "Status|TotalTime" >> $L
sleep 25
echo "pid after launch: $(adb shell pidof com.mission.launcher)" >> $L
for i in 1 2 3; do adb shell input swipe 900 800 200 800 300; sleep 3; done
adb shell input swipe 200 800 900 800 300; sleep 3
echo "pid after swipes: $(adb shell pidof com.mission.launcher)" >> $L
# floating windows next to Mission
adb shell settings put global enable_freeform_support 1
adb shell settings put global force_resizable_activities 1
adb shell am start --windowingMode 5 -a android.settings.SETTINGS >> /dev/null 2>&1
sleep 5
adb shell am start --windowingMode 5 -n com.android.calculator2/.Calculator >> /dev/null 2>&1
sleep 5
adb shell input keyevent KEYCODE_HOME; sleep 4
adb shell am start -n com.mission.launcher/.MainActivity >> /dev/null 2>&1; sleep 10
echo "pid after floating+home: $(adb shell pidof com.mission.launcher)" >> $L
echo "windows:" >> $L
adb shell dumpsys activity activities | grep -E "windowingMode=|mResumedActivity" | head -6 >> $L
echo "---- crashes ----" >> $L
adb logcat -d -b crash >> $L
adb logcat -d -s AndroidRuntime:E "Mission*:E" ActivityManager:W | grep -iE "mission|FATAL|ANR|died|Killing" | head -20 >> $L
echo "---- exit reasons ----" >> $L
adb shell dumpsys activity exit-info com.mission.launcher | head -12 >> $L
echo done >> $L
cat $L
