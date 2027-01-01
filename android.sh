#!/bin/bash
set -eu
cd "$(dirname "$0")"
rev=6121048fa20114a8a44534ffad0758a5587be63d
dir=${TELEGRAM_DIR:-$PWD/.build/Telegram}
if [ ! -d "$dir" ]; then
  git clone --filter=blob:none --no-checkout https://github.com/DrKLO/Telegram.git "$dir"
fi
if [ -d "$dir/.git" ]; then
  git -C "$dir" checkout --detach "$rev"
  git -C "$dir" submodule update --init --recursive --depth=1
fi
base="$dir/TMessagesProj/src/main"
target="$base/java/org/telegram/ui"
python3 - "$target/LaunchActivity.java" "$base/res/xml/provider_paths.xml" <<'PY'
from pathlib import Path
import sys,hashlib
p=Path(sys.argv[1])
s=p.read_text()
if 'return new OfflineArchiveFragment();' not in s:
    assert hashlib.sha256(p.read_bytes()).hexdigest()=='0c4b466d12e473289aa86d8031d8a50424e89a3456838d63a7fc7c002fd90227'
    start=s.index('    private BaseFragment getClientNotActivatedFragment() {')
    end=s.index('\n    }',start)
    p.write_text(s[:s.index('\n',start)]+'\n        return new OfflineArchiveFragment();'+s[end:])
p=Path(sys.argv[2])
if 'archive_media' not in p.read_text():
    p.write_text(p.read_text().replace('</paths>','    <files-path name="archive_media" path="archive_media/"/>\n</paths>'))
PY
cp src/*.java "$target/"
cd "$dir"
./gradlew :TMessagesProj_AppStandalone:assembleAfatDebug --no-daemon -PAPP_PACKAGE=org.minigram.archive
