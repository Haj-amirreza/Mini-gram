#!/bin/bash
# Run locally, after downloading the matching unsigned CI artifact.
set -euo pipefail
umask 077
here=$(cd "$(dirname "$0")" && pwd)
input=${1:?Specify an unsigned APK}
output=${2:?Specify a new signed APK path}
abi=${3:-arm64-v8a}
[[ "$abi" = arm64-v8a || "$abi" = x86_64 ]]
tools="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/36.0.0"
dir=${NATIVE_KEY_DIR:-/workspace/.minigram-native}
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
[[ ! -e "$output" ]]
"$tools/aapt2" dump badging "$input" >"$work/info"
grep -F "package: name='org.minigram.nativeapp.web'" "$work/info"
grep -F "application-label:'Mini Gram Native'" "$work/info"
grep -F "native-code:" "$work/info" | grep -F "'$abi'"
"$tools/aapt2" dump permissions "$input" >"$work/permissions"
if grep -E 'android.permission.(READ_CONTACTS|CAMERA|READ_PHONE_STATE|REQUEST_INSTALL_PACKAGES)' "$work/permissions"; then exit 1; fi
"$tools/aapt2" dump xmltree "$input" --file AndroidManifest.xml >"$work/manifest"
# AGP shortens compiled resource paths. Resolve the exact manifest reference.
"$tools/aapt2" dump resources "$input" >"$work/resources"
net_id=$(awk '$3=="xml/mini_network"{print $2}' "$work/resources")
[[ "$net_id" =~ ^0x[[:xdigit:]]+$ ]]
grep -F networkSecurityConfig "$work/manifest" | grep -F "=@$net_id"
net_path=$(awk '$3=="xml/mini_network"{getline; print $3}' "$work/resources")
[[ "$net_path" == res/*.xml ]]
"$tools/aapt2" dump xmltree "$input" --file "$net_path" >"$work/network"
grep -qF drive.usercontent.google.com "$work/network"
if grep -F "application-debuggable" "$work/info"; then exit 1; fi
cert=$(cat "$here/native-cert.sha256")
actual=$(keytool -exportcert -keystore "$dir/native.p12" -storepass:file "$dir/password" -alias native | sha256sum | cut -d' ' -f1)
[[ "$actual" == "$cert" ]]
"$tools/zipalign" -P 16 -f 4 "$input" "$work/aligned.apk"
"$tools/apksigner" sign --ks "$dir/native.p12" --ks-key-alias native --ks-pass "file:$dir/password" --out "$work/app.apk" "$work/aligned.apk"
"$tools/apksigner" verify -v --print-certs "$work/app.apk" >"$work/check"
grep -Fx "Signer #1 certificate SHA-256 digest: $cert" "$work/check"
grep -E 'Verified using v[23] scheme .*true' "$work/check"
"$tools/zipalign" -P 16 -c 4 "$work/app.apk"
cp "$work/app.apk" "$output"
sha256sum "$output"
