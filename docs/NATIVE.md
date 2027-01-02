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
    bash gradlew :TMessagesProj:compileDebugJavaWithJavac :TMessagesProj_AppStandalone:processAfatDebugMainManifest --max-workers=2 -PAPP_PACKAGE=org.minigram.nativeapp
    bash gradlew :TMessagesProj_AppStandalone:assembleAfatDebug --max-workers=2 -PAPP_PACKAGE=org.minigram.nativeapp

Run the preparation script once. It verifies the pinned LaunchActivity file, then changes source and manifests in that checkout. Keep the checkout out of project commits. The android.sh entry point automates this build in .build/Native. Set TELEGRAM_DIR to a fresh disposable path whenever the overlay changes.

## Boundaries

- Source comes from [DrKLO/Telegram](https://github.com/DrKLO/Telegram/tree/6121048fa20114a8a44534ffad0758a5587be63d) under GPL-2.0-or-later. Preserve upstream notices, gitlinks, third-party licenses, tool versions, the patch script and corresponding source with any redistribution. CI retains an unsigned APK per ABI for three days and synthetic emulator evidence. No production signing material or real archives enter CI.
- LaunchActivity uses its real fragment stack. The inactive-account entry point returns OfflineArchiveFragment. This viewer uses the upstream BaseFragment, ActionBar, TextSettingsCell and TextBlockCell with the local Archive and Months database. SAF supports installed cloud providers without an OAuth secret inside the app. The offline overlay removes the optional Google sign-in code from the fragment.
- ApplicationLoader skips the account network receiver, push startup, contact checks, automatic downloads, billing startup and widget prewarm in postInitApplication. The ConnectionsManager constructor skips MTProto initialization. Calls requesting Telegram API credentials throw if reached. The overlay removes both credential declarations instead of assigning substitutes. Remaining code still references native state, especially on activity resume. A successful compile would not prove that those paths are safe without an account.
- Starting with Native 13.5.2, INTERNET is required for explicit archive downloads. Android network security configuration rejects cleartext and limits platform TLS trust to system roots for the exact Google download host. This is not a firewall for raw sockets or independent native TLS stacks. The separate MTProto and account startup patches remain necessary. The probe removes the Google Services plugins, disables automatic backup and uses a Mini Gram icon. It strips upstream signing configuration from the selected app module. Upstream includes unrelated exported services, handlers, native code and SDKs. Audit the merged manifest, disable external entry points except the launcher and scoped viewer, remove unused service registrations and check all bundled assets before considering distribution. The probe does not use an upstream signing key.
- DialogsActivity and ChatActivity consume account state, controllers and message objects. To reuse their full presentation safely, isolate row binding from account lifecycle. Feed DialogCell and ChatMessageCell from a read-only local adapter mapping the composite archive IDs and dates to presentation objects. Resolve media only to verified local paths. Disable send, join, account switching and online pagination. Do not write artificial users or account flags into UserConfig. Check each cell's observer registrations and network fallbacks before enabling it. The implemented viewer is an intermediate integration.
- Release gates include a clean install with a distinct Native certificate, cold launch and restart offline, SAF import of one synthetic monthly ZIP, local search, deduplication, revoked file grants, opening local attachments and an inventory of permissions and exported components. Check a real ARM64 device or compatible emulator. An x86 emulator cannot validate this ARM64 binary by itself.

## Output and local signing

The standalone plugin sets the name to app.apk. In [the diagnostic ARM64 build](https://github.com/Haj-amirreza/Mini-gram/actions/runs/53203673417), android.injected.build.abi selected IDE packaging in TMessagesProj_AppStandalone/build/intermediates/apk/afat/debug/app.apk. Its manifest had android:testOnly=true, preventing a normal install. The installable workflow sets the ABI in the NDK configuration of both modules and omits the IDE property. upstream/collect.py reads AGP output-metadata.json, checks applicationId, variant, ABI, testOnly and the absence of INTERNET. Avoid hard-coding the output directory.

The default NATIVE_ABI is arm64-v8a. For a separate emulator checkout use x86_64. Collect the result from the Mini Gram root with

    python3 upstream/collect.py tg/TMessagesProj_AppStandalone/build dist/Mini-Gram-Native-unsigned.apk

For locally controlled signing, upstream/sign.sh accepts the unsigned APK, a new output filename and optionally the ABI. It checks the package, app label, selected permissions, non-debuggable flag, certificate fingerprint, alignment and APK signature. The owner-only NATIVE_KEY_DIR contains native.p12 and password. Keep it outside the source checkout. The project's certificate fingerprint is public. A different distributor should use its own independent identity and certificate. Do not use the keys in upstream source. Android updates must preserve the signing identity. No remote key backup was created.

## Offline workflow

In the action bar open settings and select مدیریت آرشیو. Choose months, then optionally search and check channels. An empty channel selection means all channels. The displayed transfer estimate counts full monthly ZIPs minus locally cached bytes. A partial import retains a private cache entry until Android evicts it or the full month is imported. Removing a month clears its database coverage. A verified copy can be imported again from cache.

In a personalized 13.5.2 build select months, optionally select channels, then tap دریافت مستقیم از Drive. This uses the currently saved catalog. Tap به‌روزرسانی فهرست Drive to fetch the current public manifest explicitly and return to the private default source, releasing any previous SAF tree grant on success. A long press opens fallback links. No sign-in, background schedule or network request is required to open the archive.

PublicDrive uses a fixed HTTPS Google Drive download endpoint with no OAuth credentials, redirects or confirmation parameters. This is a public file download link, not an authenticated Drive API integration. Google may impose quota, require sign-in, or return a confirmation page. Use SAF in that case. The app saves partial ZIPs by expected SHA-256. Resume checks the starting byte of a partial response and skips the existing prefix on a full response. Reported remaining bytes exclude cached prefixes, but a server ignoring Range may transfer the entire file. Tapping the progress row requests cooperative cancellation. A blocking read can take until the socket timeout. A digest checks integrity relative to the manifest, not publisher authenticity.

Use the system picker for ZIPs or manifest.json and preserve the exact original file names. A user-granted SAF directory can supply matching files on demand. Long press the directory row to release access. If Drive does not offer folder grants, select individual documents or open the month link externally, then choose the downloaded ZIP. In this fallback, the provider or browser handles authentication. There is no unattended sync. Refresh by selecting an updated manifest.json. Channel previews are tied to indexed ZIP hashes. New hashes need a new index for complete channel previews. Uncatalogued imports have no manifest integrity guarantee.

### Private distribution

CI produces generic unsigned builds. Keep every private input and output outside the repository. Review a local JSON object containing folder and manifestId (Drive IDs), manifest (v1), and index (ZIP SHA-256 to a map from Archive.channelId to channel title for that ZIP). Verify each digest before indexing. Exclude credentials, message bodies and attachments. The asset is extractable by anyone with the private APK. Never publish the personalized binary.

    upstream/private-build.sh /private/native.apk /private/catalog.json /private/output.apk arm64-v8a

This checks the pinned local certificate, aligns, signs and verifies the output. The prior Native application ID and signer are retained. Lite is separate.

A long press on a channel edits its folder. Tap a channel to open a second fragment. Its title opens a local profile with archive counts. Search uses the keyboard action. Filters for file types use path extensions. The local theme selector applies the upstream Blue, Day, Night and Dark Blue themes. It recreates the activity. No subscription state is modified.

## Verification

The previous Native source snapshot is [e63295c](https://github.com/Haj-amirreza/Mini-gram/tree/e63295c). The upstream checkout and recursive gitlinks are pinned by upstream/prepare.py and android.sh. See [the linked upstream revision](https://github.com/DrKLO/Telegram/tree/6121048fa20114a8a44534ffad0758a5587be63d) for unmodified files and all dependency revisions. Only the patch, locally authored files, exact build scripts and notices are in the Mini Gram source ZIP. Reproduce the complete source tree by following the commands above.

- ARM64 unsigned SHA-256 acbe864157650aba1c5fd285555a2e036d2dcef88e54e8874e575023439651c3
- ARM64 signed SHA-256 e8b7e24c7ab27d5e524e07004452be6c9829eb19731e7c8324caf1ddf777dbe2
- Emulator unsigned SHA-256 53acce386d804acfa7cca255b502b410402e062903a446eee11c1a5baaa8963b
- Emulator local signed SHA-256 8deab757a67d2bfc1f83a5ab02805cd735cdfc159a395ea5aa823799274ab457

The emulator and phone artifacts share the source revision and their compiled Android manifests compare byte-for-byte equal. They target different CPU architectures. The workflow tests the x86_64 build with a disposable CI signature. Use the emulator retest workflow with the workflow run ID and exact unsigned digest only while that artifact is retained. The production key stays local. See STATUS.md for the tested paths and the limitations.
