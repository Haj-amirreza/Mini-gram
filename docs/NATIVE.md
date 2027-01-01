# Mini Gram Native engineering build

This is a separate Android build target. Keep the existing Mini Gram Lite application and its archive intact. Never uninstall it as a prerequisite for testing Native. The upstream standalone flavor appends .web to the application ID, so the probe checks org.minigram.nativeapp.web. The .web suffix is an upstream Android convention. The target is an ARM64 Android application.

## Reproduce

Use the [exact workflow](../.github/workflows/native-probe.yml) on a clean Linux runner with JDK 21 and an authorized Android SDK. It pins SDK 36, build tools 36.0.0, NDK 27.2.12479018, CMake 3.22.1 and the official repository commit including gitlinks. A GitHub source archive by itself lacks the native libraries. Use an empty disposable tg directory under the project root. From the root run

    git init tg
    git -C tg fetch --depth=1 https://github.com/DrKLO/Telegram.git 6121048fa20114a8a44534ffad0758a5587be63d
    git -C tg checkout --detach FETCH_HEAD
    python3 upstream/prepare.py tg
    git -C tg submodule update --init --recursive --depth=1 --jobs=6
    cd tg
    export ANDROID_HOME=/path/to/authorized/sdk
    bash gradlew :TMessagesProj:compileDebugJavaWithJavac :TMessagesProj_AppStandalone:processAfatDebugMainManifest --max-workers=2 -PAPP_PACKAGE=org.minigram.nativeapp -Pandroid.injected.build.abi=arm64-v8a
    bash gradlew :TMessagesProj_AppStandalone:assembleAfatDebug --max-workers=2 -PAPP_PACKAGE=org.minigram.nativeapp -Pandroid.injected.build.abi=arm64-v8a

Run the preparation script once. It verifies the pinned LaunchActivity file, then changes source and manifests in that checkout. Keep the checkout out of project commits. The android.sh entry point automates this build in .build/Native. Set TELEGRAM_DIR to a fresh disposable path whenever the overlay changes.

## Boundaries

- Source comes from [DrKLO/Telegram](https://github.com/DrKLO/Telegram/tree/6121048fa20114a8a44534ffad0758a5587be63d) under GPL-2.0-or-later. Preserve upstream notices, gitlinks, third-party licenses, tool versions, the patch script and corresponding source with any redistribution. The probe publishes no APK, signing material or data.
- LaunchActivity uses its real fragment stack. The inactive-account entry point returns OfflineArchiveFragment. This viewer uses the upstream BaseFragment, ActionBar, TextSettingsCell and TextBlockCell with the local Archive and Months database. SAF supports installed cloud providers without an OAuth secret inside the app. The offline overlay removes the optional Google sign-in code from the fragment.
- ApplicationLoader skips the account network receiver, push startup, contact checks, automatic downloads, billing startup and widget prewarm in postInitApplication. The ConnectionsManager constructor skips MTProto initialization. Calls requesting Telegram API credentials throw if reached. The overlay removes both credential declarations instead of assigning substitutes. Remaining code still references native state, especially on activity resume. A successful compile would not prove that those paths are safe without an account.
- The final manifest must omit INTERNET. The probe removes the Google Services plugins, disables automatic backup and uses a Mini Gram icon. It strips upstream signing configuration from the selected app module. Upstream includes unrelated exported services, handlers, native code and SDKs. Audit the merged manifest, disable external entry points except the launcher and scoped viewer, remove unused service registrations and check all bundled assets before considering distribution. The probe does not use an upstream signing key.
- DialogsActivity and ChatActivity consume account state, controllers and message objects. To reuse their full presentation safely, isolate row binding from account lifecycle. Feed DialogCell and ChatMessageCell from a read-only local adapter mapping the composite archive IDs and dates to presentation objects. Resolve media only to verified local paths. Disable send, join, account switching and online pagination. Do not write artificial users or account flags into UserConfig. Check each cell's observer registrations and network fallbacks before enabling it. The implemented viewer is an intermediate integration.
- Release gates include a clean install with a distinct Native certificate, cold launch and restart offline, SAF import of one synthetic monthly ZIP, local search, deduplication, revoked file grants, opening local attachments and an inventory of permissions and exported components. Check a real ARM64 device or compatible emulator. An x86 emulator cannot validate this ARM64 binary by itself.
