#!/bin/bash
# Package locally only. The APK exposes all fields of this asset to its recipient.
set -euo pipefail
umask 077
here=$(cd "$(dirname "$0")" && pwd)
dir=$(mktemp -d)
trap 'rm -rf -- "$dir"' EXIT
cp "${1:?unsigned APK}" "$dir/app.apk"
python3 - "$dir/app.apk" "${2:?private catalog}" <<'PY'
import json, sys, re, zipfile
from pathlib import Path
catalog=json.loads(Path(sys.argv[2]).read_text())
if set(catalog)!={'folder','manifestId','manifest','index'}:
    raise ValueError("Unexpected source fields")
for key in ('folder','manifestId'):
    if not re.fullmatch('[A-Za-z0-9_-]{10,160}',catalog[key]):
        raise ValueError("Invalid source")
for month in catalog['manifest']['months']:
    if month['sha256'] not in catalog['index']:
        raise ValueError('Missing channel index')
with zipfile.ZipFile(sys.argv[1],'a',zipfile.ZIP_DEFLATED) as apk:
    name='assets/mini-source.json'
    if name in apk.namelist():
        raise ValueError('Already personalized')
    apk.writestr(name,json.dumps(catalog,ensure_ascii=False).encode())
PY
"$here/sign.sh" "$dir/app.apk" "${3:?private output}" "${4:-arm64-v8a}"
