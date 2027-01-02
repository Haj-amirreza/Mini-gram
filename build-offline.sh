#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Set ANDROID_HOME for Android SDK 36}"
umask 077
out=$(mktemp -d)
trap 'rm -rf -- "$out"' EXIT
case "${1:-}" in
  --preview)
    apk=dist/Mini-Gram.apk
    store="$out/preview.p12"
    password="$out/password"
    openssl rand -hex 32 >"$password"
    keytool -genkeypair -keystore "$store" -storepass:file "$password" -alias preview -dname 'CN=Mini Gram Preview' -keyalg RSA -keysize 3072 -validity 3650
    ;;
  ""|--stable)
    apk=dist/Mini-Gram-stable.apk
    dir=${MINIGRAM_SIGNING_DIR:-/workspace/.minigram-signing}
    store="$dir/lite.p12"
    password="$dir/password"
    [[ -r "$store" && -r "$password" ]] || { echo 'Stable signing material unavailable. Use --preview only for local tests.' >&2; exit 1; }
    actual=$(keytool -exportcert -keystore "$store" -storepass:file "$password" -alias lite | sha256sum | cut -d' ' -f1)
    [[ "$actual" == "$(cat lite-cert.sha256)" ]] || { echo 'Wrong signing certificate' >&2; exit 1; }
    ;;
  *) exit 2 ;;
esac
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
javac -encoding UTF-8 --release 8 -cp "$api:$gson" -d "$out/classes" src/Solar.java src/Archive.java src/Months.java native/*.java
jar cf "$out/classes.jar" -C "$out/classes" .
"$tools/d8" --min-api 26 --lib "$api" --output "$out" "$out/classes.jar" "$gson"
(cd "$out" && zip -q base.apk classes.dex)
"$tools/zipalign" -f 4 "$out/base.apk" "$out/aligned.apk"
"$tools/apksigner" sign --ks "$store" --ks-pass "file:$password" --out "$out/signed.apk" "$out/aligned.apk"
"$tools/apksigner" verify --print-certs -v "$out/signed.apk" >"$out/check"
cat "$out/check"
if [[ "${1:-}" != --preview ]]; then
    grep -Fx "Signer #1 certificate SHA-256 digest: $actual" "$out/check"
fi
cp "$out/signed.apk" "$apk"
"$tools/zipalign" -c 4 "$apk"
"$tools/aapt2" dump badging "$apk" | grep -E '^(package|application-label:|launchable-activity|sdkVersion|targetSdkVersion)'
"$tools/aapt" dump permissions "$apk" | grep android.permission.INTERNET
sha256sum "$apk"
