#!/bin/bash
set -eu
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/build-tools/36.0.0:$PATH"
export ANDROID_AVD_HOME="$RUNNER_TEMP/avds"
pkg=org.minigram.nativeapp.web
sdkmanager 'platform-tools' 'emulator' 'system-images;android-30;default;x86_64'
mkdir -p "$ANDROID_AVD_HOME/Mini.avd"
printf 'path=%s/Mini.avd\ntarget=android-30\n' "$ANDROID_AVD_HOME" >"$ANDROID_AVD_HOME/Mini.ini"
printf '%s\n' abi.type=x86_64 hw.cpu.arch=x86_64 image.sysdir.1=system-images/android-30/default/x86_64/ hw.lcd.width=1084 hw.lcd.height=2392 hw.lcd.density=420 hw.ramSize=3072 hw.keyboard=yes tag.id=default >"$ANDROID_AVD_HOME/Mini.avd/config.ini"
sudo chgrp "$(id -gn)" /dev/kvm
sudo chmod g+rw /dev/kvm
emulator -avd Mini -no-window -gpu swiftshader -no-snapshot -no-audio -no-boot-anim -no-metrics > "$RUNNER_TEMP/emulator.log" 2>&1 &
pid=$!
trap 'adb logcat -b crash -d |tail -80; kill "$pid" || true' EXIT
timeout 120 adb wait-for-device
until adb shell getprop sys.boot_completed | grep -q 1; do kill -0 "$pid"; sleep 3; done
adb shell input keyevent 82
adb shell svc wifi disable
adb shell svc data disable
export SIGN_PASS=$(openssl rand -hex 24)
keytool -genkeypair -keystore "$RUNNER_TEMP/test.p12" -storepass:env SIGN_PASS -alias test -dname 'CN=CI Test' -keyalg RSA -validity 1
apksigner sign --ks "$RUNNER_TEMP/test.p12" --ks-pass env:SIGN_PASS --out "$RUNNER_TEMP/test.apk" out/native.apk
adb install --no-streaming "$RUNNER_TEMP/test.apk"
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n "$pkg/org.telegram.messenger.DefaultIcon"
sleep 8
adb shell pidof "$pkg"
adb shell dumpsys meminfo "$pkg"|grep TOTAL
mkdir -p evidence
adb exec-out screencap -p >evidence/start.png
adb shell uiautomator dump /sdcard/window.xml
adb exec-out cat /sdcard/window.xml >evidence/window.xml
grep -q 'آرشیو\|انتخاب فایل' evidence/window.xml
python3 - <<'PY'
import xml.etree.ElementTree as E, re, subprocess
node=next(n for n in E.parse('evidence/window.xml').iter('node') if 'تنظیمات' in n.get('content-desc',''))
x,y,r,b=map(int,re.findall(r'\d+',node.attrib['bounds']))
subprocess.run(['adb','shell','input','tap',str((x+r)//2),str((y+b)//2)],check=True)
PY
sleep 2
adb exec-out screencap -p >evidence/settings.png
adb shell uiautomator dump /sdcard/window.xml
adb exec-out cat /sdcard/window.xml |grep -q 'وارد کردن بکاپ'
cat >"$RUNNER_TEMP/NativeTest.json" <<'JSON'
{"id":45,"name":"Mini Sample","messages":[{"id":4,"date":"2026-04-01T10:00:00+03:30","text":"سلام آزمایشی"}]}
JSON
adb push "$RUNNER_TEMP/NativeTest.json" /sdcard/Download/
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/NativeTest.json
python3 - <<'PY'
import xml.etree.ElementTree as ET,subprocess,time,re
def screen(name):
    time.sleep(2)
    subprocess.run(['adb','shell','uiautomator','dump','/sdcard/window.xml'],check=True)
    xml=subprocess.check_output(['adb','exec-out','cat','/sdcard/window.xml'])
    open('evidence/'+name+'.xml','wb').write(xml)
    open('evidence/'+name+'.png','wb').write(subprocess.check_output(['adb','exec-out','screencap','-p']))
    return list(ET.fromstring(xml).iter('node'))
def match(nodes,label):
    return next((n for n in nodes if label in n.get('text','') or label in n.get('content-desc','')),None)
def tap(n):
    x,y,r,b=map(int,re.findall(r'\d+',n.attrib['bounds']))
    subprocess.run(['adb','shell','input','tap',str((x+r)//2),str((y+b)//2)],check=True)
tap(match(screen('menu'),'وارد کردن بکاپ'))
tap(match(screen('manager'),'منبع بکاپ'))
tap(match(screen('sources'),'ZIP، JSON'))
docs=screen('picker')
if match(docs,'NativeTest') is None:
    subprocess.run(['adb','shell','input','tap','68','135'],check=True)
    tap(match(screen('drawer'),'Downloads'))
    docs=screen('downloads')
# DocumentsUI can ignore a tap on the text child of a grid cell.
# This dedicated emulator contains exactly one synthetic import file.
assert match(docs,'NativeTest') is not None
subprocess.run(['adb','shell','input','keyevent','20','20','20','20','20','66'],check=True)
channels=screen('channels')
if match(channels,'NativeTest') is not None:
    subprocess.run(['adb','shell','input','keyevent','61','20','20','20','66'],check=True)
    channels=screen('retry')
tap(match(channels,'فروردین'))
tap(match(screen('preview'),'ورود انتخاب‌ها'))
assert match(screen('imported'),'۱ تغییر') is not None
subprocess.run(['adb','shell','input','keyevent','4'],check=True)
channels=screen('home')
assert match(channels,'Mini Sample') is not None
tap(match(channels,'Mini Sample'))
conversation=screen('message')
assert match(conversation,'نمایهٔ کانال') is not None and match(conversation,'Mini Gram Native') is None
assert match(conversation,'آزمایشی') is not None and match(conversation,'فروردین') is not None
tap(next(n for n in conversation if n.get('content-desc')=='نمایهٔ کانال'))
profile=screen('profile')
assert match(profile,'پست ذخیره‌شده') is not None
assert match(profile,'Mini Sample') is not None and match(profile,'بازگشت') is None
assert match(profile,'توضیحات در دسترس نیست') is not None
assert not any(n.get('content-desc')=='More options' for n in profile)
tap(next(n for n in profile if n.get('content-desc')=='Go back'))
assert match(screen('returned'),'آزمایشی') is not None
PY
