#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Set ANDROID_HOME for Android SDK 36}"
out=$(mktemp -d)
tools="$ANDROID_HOME/build-tools/36.0.0"
api="$ANDROID_HOME/platforms/android-36/android.jar"
mkdir -p "$out/classes" .build dist
gson=.build/gson-2.10.1.jar
if ! test -f "$gson"; then
    curl -fsSL https://repo.maven.apache.org/maven2/com/google/code/gson/gson/2.10.1/gson-2.10.1.jar -o "$gson"
fi
echo "4241c14a7727c34feea6507ec801318a3d4a90f070e4525681079fb94ee4c593  $gson" | sha256sum -c -
"$tools/aapt2" compile --dir native/res -o "$out/res.zip"
cp -R native/assets "$out/assets"
if [[ -n "${MINIGRAM_SOURCE:-}" ]]; then
  [[ "$MINIGRAM_SOURCE" =~ ^[a-zA-Z0-9_-]{10,160}$ ]] || exit 2
  printf "%s" "$MINIGRAM_SOURCE" >"$out/assets/source.txt"
fi
"$tools/aapt2" link -I "$api"  -A "$out/assets" --manifest native/AndroidManifest.xml -o "$out/base.apk" "$out/res.zip"
javac -encoding UTF-8 --release 8 -cp "$api:$gson" -d "$out/classes" src/Archive.java src/Months.java native/*.java
jar cf "$out/classes.jar" -C "$out/classes" .
"$tools/d8" --min-api 26 --lib "$api" --output "$out" "$out/classes.jar" "$gson"
(cd "$out" && zip -q base.apk classes.dex)
"$tools/zipalign" -f 4 "$out/base.apk" "$out/aligned.apk"
# This preview uses an ephemeral build key. Never distribute the keystore.
umask 077
export SIGN_PASS=$(openssl rand -hex 24)
keytool -genkeypair -keystore "$out/preview.p12" -storepass:env SIGN_PASS -alias preview -dname 'CN=Mini Gram Preview' -keyalg RSA -keysize 3072 -validity 3650
apk=dist/Mini-Gram.apk
"$tools/apksigner" sign --ks "$out/preview.p12" --ks-pass env:SIGN_PASS --out "$apk" "$out/aligned.apk"
"$tools/apksigner" verify -v "$apk"
"$tools/zipalign" -c 4 "$apk"
"$tools/aapt2" dump badging "$apk" | grep -E '^(package|application-label:|launchable-activity|sdkVersion|targetSdkVersion)'
"$tools/aapt" dump permissions "$apk" | grep android.permission.INTERNET
sha256sum "$apk"
