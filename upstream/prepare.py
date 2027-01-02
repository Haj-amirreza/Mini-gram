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
replace(root/'gradle.properties','APP_VERSION_CODE=7494','APP_VERSION_CODE=7499')
replace(root/'gradle.properties','APP_VERSION_NAME=13.5.0','APP_VERSION_NAME=13.5.5')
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
# The archive client uses platform HTTPS. Trust system roots only for the
# public Google download host. MTProto startup remains disabled separately.
replace(lib/'src/main/AndroidManifest.xml','android:usesCleartextTraffic="true"',
        'android:usesCleartextTraffic="false" android:networkSecurityConfig="@xml/mini_network"')
(lib/'src/main/res/xml/mini_network.xml').write_text("""<network-security-config>
    <base-config cleartextTrafficPermitted="false"><trust-anchors/></base-config>
    <domain-config cleartextTrafficPermitted="false">
        <domain includeSubdomains="false">drive.usercontent.google.com</domain>
        <trust-anchors><certificates src="system"/></trust-anchors>
    </domain-config>
</network-security-config>""")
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
# The offline viewer never requests map, safety or external authentication services.
import re
clean,n = re.subn(r'<meta-data\s+android:name="com.google.android.maps.v2.API_KEY"[^>]*/>', '', manifest.read_text())
assert n==1
manifest.write_text(clean)
for field in ('SAFETYNET_KEY','GOOGLE_AUTH_CLIENT_ID','HUAWEI_APP_ID'):
    section(buildvars, '    public static String '+field+' ', '\n', '    public static String '+field+';')
replace(gradle,'debuggable true','debuggable false')
replace(gradle,'jniDebuggable true','jniDebuggable false')
# Keep only the launcher externally reachable among Telegram's own entry points.
from xml.etree import ElementTree as ET
android='http://schemas.android.com/apk/res/android'
tools='http://schemas.android.com/tools'
ET.register_namespace('android',android)
ET.register_namespace('tools',tools)
a='{'+android+'}'
remove=set()
for file in (lib/'src/main/AndroidManifest.xml',app/'src/main/AndroidManifest.xml',manifest):
    tree=ET.parse(file)
    rootNode=tree.getroot()
    for item in list(rootNode.findall('uses-permission')):
        name=item.get(a+'name','')
        if re.search(r'\.(?:CALL_PHONE|REQUEST_INSTALL_PACKAGES|GET_ACCOUNTS|AUTHENTICATE_ACCOUNTS|MANAGE_ACCOUNTS|CAMERA|RECORD_AUDIO|READ_MEDIA_\w+|(?:READ|WRITE)_(?:CONTACTS|EXTERNAL_STORAGE|CALL_LOG|PHONE_NUMBERS|PHONE_STATE)|ACCESS_(?:COARSE|FINE|MEDIA)_LOCATION|BLUETOOTH_CONNECT|POST_NOTIFICATIONS|RECEIVE_BOOT_COMPLETED)$',name):
            remove.add(name)
            rootNode.remove(item)
    for component in rootNode.find('application'):
        name=component.get(a+'name','')
        if name=='org.telegram.ui.LaunchActivity' and component.tag=='activity':
            for f in component.findall('intent-filter'):
                component.remove(f)
        elif name!='org.telegram.messenger.DefaultIcon' and component.get(a+'exported')=='true':
            component.set(a+'exported','false')
    if file==manifest:
        for name in sorted(remove):
            ET.SubElement(rootNode,'uses-permission',{a+'name':name,'{'+tools+'}node':'remove'})
    tree.write(file,encoding='utf-8',xml_declaration=True)
# Constrain CMake without emulating an Android Studio deployment. The injected
# ABI property marks an otherwise valid standalone APK android:testOnly.
replace(lib/'build.gradle','    defaultConfig {\n        minSdk 23', '    defaultConfig {\n        ndk { abiFilters "'+abi+'" }\n        minSdk 23')
# Render local dates and private, offline profile thumbnails in Telegram's preview path.
cell=target/'Cells/DialogCell.java'
replace(cell,'public static class CustomDialog {','''public static class CustomDialog {
        public String localDate;
        public android.graphics.Bitmap localAvatar;''')
replace(cell,'timeString = LocaleController.stringForMessageListDate(customDialog.date);','timeString = customDialog.localDate != null ? customDialog.localDate : LocaleController.stringForMessageListDate(customDialog.date);')
replace(cell,'avatarDrawable.setInfo(customDialog.id, customDialog.name, null);\n            if (isShareToStoryCell)', '''avatarDrawable.setInfo(customDialog.id, customDialog.name, null);
            if (customDialog.localAvatar != null) {
                avatarImage.setImageBitmap(customDialog.localAvatar);
            } else if (isShareToStoryCell)''')
replace(cell,'super.onInitializeAccessibilityNodeInfo(info);','''super.onInitializeAccessibilityNodeInfo(info);
        if (customDialog != null && customDialog.localDate != null) info.setContentDescription(customDialog.name + " " + customDialog.message);''')
replace(manifest,'</application>','''<service android:name="org.telegram.ui.ArchiveJob" android:permission="android.permission.BIND_JOB_SERVICE" android:exported="true" /></application>''')

# Install the read-only profile without shared-media toolbar actions.
from archive_profile import integrate
integrate(target,connection,replace,section)
