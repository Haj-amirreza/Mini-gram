#!/bin/bash
set -eu
adb shell wm size 1084x2392
adb shell wm density 420
adb shell input keyevent 82
adb install --no-streaming -r dist/Mini-Gram.apk
adb shell am start -W -n org.minigram.archive/org.telegram.ui.ArchiveActivity
sleep 3
adb shell pidof org.minigram.archive
adb shell uiautomator dump /sdcard/mini-window.xml
adb exec-out cat /sdcard/mini-window.xml | grep -q 'Mini Gram'
adb shell dumpsys meminfo org.minigram.archive | grep TOTAL
adb exec-out screencap -p > "$RUNNER_TEMP/screen.png"
python3 -c 'import struct,sys; assert struct.unpack(">II",open(sys.argv[1],"rb").read(24)[16:24])==(1084,2392)' "$RUNNER_TEMP/screen.png"
adb shell am force-stop org.minigram.archive
adb shell am start -W -n org.minigram.archive/org.telegram.ui.ArchiveActivity
adb shell pidof org.minigram.archive
