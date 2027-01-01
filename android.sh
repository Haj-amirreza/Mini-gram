#!/bin/bash
# Unsigned, offline-only Telegram Android integration probe.
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Set ANDROID_HOME to a licensed SDK with the components in docs/NATIVE.md}"
rev=6121048fa20114a8a44534ffad0758a5587be63d
dir=${TELEGRAM_DIR:-$PWD/.build/Native}
if [[ ! -e "$dir" ]]; then
  git init "$dir"
  git -C "$dir" fetch --depth=1 https://github.com/DrKLO/Telegram.git "$rev"
  git -C "$dir" checkout --detach FETCH_HEAD
fi
[[ "$(git -C "$dir" rev-parse HEAD)" == "$rev" ]] || exit 1
if [[ ! -f "$dir/.git/mini-gram-prepared" ]]; then
  test -z "$(git -C "$dir" status --porcelain)" || { echo "Use a clean disposable checkout" >&2; exit 1; }
  python3 upstream/prepare.py "$dir"
  sha256sum upstream/prepare.py src/*.java native/res/drawable/icon.xml >"$dir/.git/mini-gram-prepared"
fi
sha256sum -c "$dir/.git/mini-gram-prepared"
cd "$dir"
git submodule update --init --recursive --depth=1 --jobs=6
args=(--max-workers=2 -PAPP_PACKAGE=org.minigram.nativeapp -Pandroid.injected.build.abi=arm64-v8a)
bash gradlew :TMessagesProj:compileDebugJavaWithJavac :TMessagesProj_AppStandalone:processAfatDebugMainManifest "${args[@]}"
bash gradlew :TMessagesProj_AppStandalone:assembleAfatDebug "${args[@]}"
python3 "$OLDPWD/upstream/collect.py" TMessagesProj_AppStandalone/build "$OLDPWD/dist/Mini-Gram-Native-unsigned.apk"
