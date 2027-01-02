"""Resolve an AGP-built APK via its variant metadata, even for IDE injected ABI builds."""
import json, os, pathlib, shutil, subprocess, sys, zipfile
P=pathlib.Path
root=P(sys.argv[1]).resolve()
dest=P(sys.argv[2])
abi=os.getenv('NATIVE_ABI','arm64-v8a')
package='org.minigram.nativeapp.web'
tool=P(os.environ['ANDROID_HOME'])/'build-tools/36.0.0/aapt2'
def dump(key,apk):
    return subprocess.check_output([tool,'dump',key,apk],text=True)
candidates=[]
for meta in root.rglob('output-metadata.json'):
    d=json.loads(meta.read_text())
    if d.get('variantName')!='afatDebug' or d.get('applicationId')!=package: continue
    for element in d.get('elements',[]):
        apk=(meta.parent/element['outputFile']).resolve()
        if apk.suffix=='.apk' and apk.is_file() and root in apk.parents:
            print('AGP metadata:',meta,'APK:',apk)
            candidates.append(apk)
if not candidates:
    candidates=list(root.rglob('*.apk'))
for apk in candidates:
    print('Checking',apk,flush=True)
    if not dump('badging',apk).startswith("package: name='"+package+"'"):continue
    xml=subprocess.check_output([tool,"dump","xmltree",apk,"--file","AndroidManifest.xml"],text=True)
    if "android:testOnly(0x01010272)=true" in xml:raise SystemExit("IDE-only package")
    permissions=dump('permissions',apk)
    if 'android.permission.INTERNET' not in permissions or 'networkSecurityConfig' not in xml:raise SystemExit('Missing Drive networking configuration')
    with zipfile.ZipFile(apk) as z:
        if not any(n.startswith('lib/'+abi+'/libtmessages') for n in z.namelist()):continue
        if z.testzip():raise SystemExit('Corrupt ZIP')
    dest.parent.mkdir(exist_ok=True,parents=True)
    shutil.copyfile(apk,dest)
    print('Collected',apk, dest.stat().st_size)
    break
else:raise SystemExit('No matching offline APK')
