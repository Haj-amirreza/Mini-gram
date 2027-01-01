#!/bin/bash
set -eu
adb shell input keyevent 82
adb install --no-streaming -r dist/Mini-Gram.apk
adb shell am start -W -n org.minigram.archive/org.telegram.ui.ArchiveActivity
sleep 3
adb shell pidof org.minigram.archive
adb shell uiautomator dump /sdcard/mini-window.xml
adb exec-out cat /sdcard/mini-window.xml | grep -q 'Mini Gram'
adb shell am force-stop org.minigram.archive
adb shell am start -W -n org.minigram.archive/org.telegram.ui.ArchiveActivity
adb shell pidof org.minigram.archive
