"""Patch a disposable checkout only. Never copy Telegram's signing identity."""
import os, hashlib, pathlib, shutil, subprocess, sys
root = pathlib.Path(sys.argv[1]).resolve()
rev = '6121048fa20114a8a44534ffad0758a5587be63d'
if (root/'.git').exists():
    assert subprocess.check_output(['git','rev-parse','HEAD'],cwd=root,text=True).strip()==rev
lib = root/'TMessagesProj'
app = root/'TMessagesProj_AppStandalone'
target = lib/'src/main/java/org/telegram/ui'
def replace(path, old, new):
    s=path.read_text()
    assert old in s,(path,old)
    path.write_text(s.replace(old,new))
def section(path, start, end, new=''):
    s=path.read_text()
    a=s.index(start)
    path.write_text(s[:a]+new+s[s.index(end,a):])

launch=target/'LaunchActivity.java'
assert hashlib.sha256(launch.read_bytes()).hexdigest()=='0c4b466d12e473289aa86d8031d8a50424e89a3456838d63a7fc7c002fd90227'
signature='    private BaseFragment getClientNotActivatedFragment() {'
section(launch,signature,'\n    }',signature+'\n        return new OfflineArchiveFragment();')
replace(lib/'src/main/res/xml/provider_paths.xml','</paths>','<files-path name="archive_media" path="archive_media/"/>\n</paths>')
for f in pathlib.Path('src').glob('*.java'):
    shutil.copy(f,target)
fragment=target/'OfflineArchiveFragment.java'
section(fragment,'import com.google.android.gms','import android.content')
section(fragment,'    static final String SCOPE','    void refresh()')
section(fragment,'        cell(rows,"Drive','        cell(rows,label(archive.filterMonth)')
section(fragment,'        if(request==8272)','        if(request!=8271')
replace(target.parent/'messenger/ApplicationLoader.java','AndroidUtilities.runOnUIThread(ApplicationLoader::startPushService);','// Local archive does not start push.')
for module in (lib,app):
    replace(module/'build.gradle',"apply plugin: 'com.google.gms.google-services'",'// No Firebase registration for this diagnostic build.')
gradle=app/'build.gradle'
section(gradle,'    signingConfigs {','    packaging {')
for kind in ['debug','release']:
    replace(gradle,'signingConfig signingConfigs.'+kind,'signingConfig = null')
abi=os.environ.get('NATIVE_ABI','arm64-v8a')
assert abi in ('arm64-v8a','x86_64')
replace(gradle,'abiFilters "armeabi-v7a", "arm64-v8a", "x86", "x86_64"',f'abiFilters "{abi}"')
replace(gradle,'minSdk 23','minSdk 26')
manifest=lib/'config/release/AndroidManifest_standalone.xml'
replace(manifest,'@string/AppName','Mini Gram Native')
replace(manifest,'@mipmap/ic_launcher_sa','@drawable/minigram_native_icon')
res=app/'src/main/res/drawable'
res.mkdir(exist_ok=True)
shutil.copy('native/res/drawable/icon.xml',res/'minigram_native_icon.xml')
replace(manifest,'    <application','''    <uses-permission android:name="android.permission.INTERNET" tools:node="remove"/>
    <application''')
replace(lib/'src/main/AndroidManifest.xml','android:allowBackup="true"','android:allowBackup="false"')
# No account activation in this build. Do not initialize MTProto with a demo ID.
loader = target.parent/'messenger/ApplicationLoader.java'
section(loader, '        try {\n            connectivityManager =', '        try {\n            final IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_ON)')
section(loader, '            MessagesController.getInstance(a);\n            if (a == 0)', '\n    }\n\n    public ApplicationLoader()', '        }\n        // No contacts, push, billing, downloads or widget prewarming.')
connection = target.parent/'tgnet/ConnectionsManager.java'
section(connection,'        connectionState = native_getConnectionState(currentAccount);\n        String deviceModel;', '\n    }\n\n    private String getRegId()', '        // Archive mode does not initialize an MTProto session.')
buildvars = target.parent/'messenger/BuildVars.java'
section(buildvars, '    public static int APP_ID ', '\n', '''    public static int unavailableAppId() {
        throw new UnsupportedOperationException("Account access disabled in Mini Gram Native");
    }''')
section(buildvars, '    public static String APP_HASH ', '\n', '''    public static String unavailableAppHash() {
        throw new UnsupportedOperationException("Account access disabled in Mini Gram Native");
    }''')
for name in ('messenger/FirebasePhoneNumberVerificationHelper.java','messenger/PasskeysController.java','ui/LoginActivity.java'):
    p=target.parent/name
    p.write_text(p.read_text().replace('BuildVars.APP_ID','BuildVars.unavailableAppId()').replace('BuildVars.APP_HASH','BuildVars.unavailableAppHash()'))
