# Mini Gram standalone Android preview

This build is a native offline archive reader. It uses the shared Archive and Months classes. The separate [full Telegram host integration](UPSTREAM.md) remains available as source. This APK uses selected Telegram Android code and assets. It does not contain the entire Telegram app or claim Telegram Premium entitlement.

## Building

Use Linux with JDK 21, Android platform 36, build-tools 36.0.0, curl, zip and OpenSSL. Set ANDROID_HOME to the SDK directory and put the JDK tools on PATH. The SDK components can be installed using sdkmanager on an authorized SDK installation.

    sdkmanager 'platforms;android-36' 'build-tools;36.0.0'
    ./run.sh
    ./build-offline.sh --preview

The output is dist/Mini-Gram.apk, package org.minigram.archive, min SDK 26. The standalone Java build does not require the NDK or Google services. The script uses aapt2, javac, D8, zipalign and apksigner. It generates a fresh local preview signing key in a temporary directory for each build. APKs from different builds cannot be installed over one another. Keep source archives backed up, since uninstalling removes local data. For the stable certificate use the separate instructions below. There is no signing key in the repo.

The Offline APK workflow runs equivalent checks. Its artifacts are preview builds signed independently of the locally delivered file. Use bash test/android-smoke.sh on a single test emulator free of prior builds. It installs the APK, launches the activity, inspects the UI and reopens it.

## Public source, version 0.2

This APK declares INTERNET and disables cleartext traffic. The public manifest action accepts a Drive sharing URL or Drive ID. Downloads go to the Google Drive user-content host over HTTPS. The app does not accept arbitrary network hosts. Select a listed month to download or choose its ZIP in the system picker. The app stores the validated manifest and the last installed revision, digest, size and coverage per month. No background polling. When Google does not permit public download, use the system picker.

For a personal build only, MINIGRAM_SOURCE may contain a public Drive manifest ID when running build-offline.sh or single-html.py. The ID will be visible to anyone with that artifact. Do not publish a personalized artifact or include credentials. The public default build uses an empty source field.

## Account and files

Open Add. Choose a ZIP or manifest.json in Android’s system document picker. Select the Drive provider and account in the picker, if available. The folder shortcut opens the user-specified folder externally. It grants Mini Gram no directory access. If Drive is not installed or the folder is not available in the picker, save the file in Downloads and select it there.

Pick the manifest before the ZIP or select both in the same batch. A validated catalog is saved locally. Select a month and then choose its exact Telegram-YYYY-MM.zip name. The system can also return multiple files. The app verifies size and SHA-256 against the catalog, retains partial transfers and skips verified months. Resume by reselecting the same file after a restart. A provider may have already downloaded or repeated bytes when serving the stream. This workflow does not guarantee HTTP Range at the Drive provider. No background synchronization, password capture, Drive token or Telegram login. No directory-wide read permission. Import an updated manifest manually to see revisions.

Without a catalog, raw JSON, JSONL and ZIP still use message IDs and content hashes. There is no independent expected hash or completeness guarantee. Use trusted archives. The SQLite database, media and catalog are in app-private storage without additional application-level encryption. External viewers explicitly selected for a document receive read access to that one content URI.

Long-press a channel to set a local folder. Leave the field empty to restore the source category. Filter by month, folder or Persian word prefix. Tap the palette to choose one of four Telegram Android themes. Tap an attached photo or voice to preview it. Voice controls include pause, seeking and speed. Availability of specific codecs and external PDF/document viewers depends on the device.

## Notices

Telegram Android 6121048fa20114a8a44534ffad0758a5587be63d, GPL v2 or later. The files under native/assets are the original day, night, arctic and darkblue theme files. The five xxhdpi icons are unmodified Telegram resources. TextBlockCell is adapted from the original Android cell to use framework layout and colors. CubicBezierInterpolator omits the unused AndroidX-only preset. ArchiveActivity, Documents and the launcher icon are new. See [source audit](SOURCES.md) and the included GPL license. Gson 2.10.1 is Apache 2.0 licensed. The Android source package includes its license. Keep the corresponding source available with the APK.

## Local controls in 0.3

Open the top-right menu on the channel list for themes and chat font size. Long-press a channel to change its folder, or a message to copy the text to the system clipboard. The folder tabs reflect both imported and manually assigned categories. Media tabs filter by filename extension within the current search, channel, folder and month. Back clears a media filter before leaving the conversation. The numeric label counts archived messages, with the preview taken from the highest message ID in the selection.

The device smoke test runs at 1084×2392 with 420 dpi as an assumed logical density. For standalone invocation use a disposable emulator and set RUNNER_TEMP to a writable temporary directory. The test changes emulator resolution and density.

## Stable Lite signing

The default invocation of ./build-offline.sh (or --stable) uses an existing owner-only MINIGRAM_SIGNING_DIR outside the repository. It requires lite.p12 (alias lite) and a password file named password in that directory. Do not store either file in the checkout, build artifacts, a shared folder or CI. The script checks the SHA-256 fingerprint of the DER certificate against lite-cert.sha256 before signing and verifies it again in the APK. Missing or incorrect material stops the build. Stable output is dist/Mini-Gram-stable.apk. Never distribute a CI preview as a stable update.

The first stable certificate differs from the original 0.3 preview. Back up the original archives before removing a preview. Android requires the same application ID, a compatible certificate and a non-decreasing version code for subsequent updates. Increase versionCode for each release. Local storage here is restricted to the workspace user. It cannot ensure recovery after workspace loss. A separately protected owner backup or managed signing service is needed for disaster recovery.
