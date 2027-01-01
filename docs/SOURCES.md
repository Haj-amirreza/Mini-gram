# Source audit

GitHub metadata and source snapshots checked at the revisions below. The supplied channel pages at t.me/s/designers, t.me/s/Linuxor and t.me/s/RepoFA loaded. No rights to redistribute channel material were inferred and no posts were bundled.

| Repository and revision | License | Use |
|---|---|---|
| [DrKLO/Telegram](https://github.com/DrKLO/Telegram/tree/6121048fa20114a8a44534ffad0758a5587be63d) and [TelegramMessenger/Telegram-Android](https://github.com/TelegramMessenger/Telegram-Android) | GPL v2, relevant files v2 or later | Both resolved to 6121048fa201, Android 13.5.0. android.sh modifies the unactivated startup fragment and provider paths. Uses Telegram BaseFragment, ActionBar, TextSettingsCell and TextBlockCell. Upstream sources and submodules fetched at build time. |
| [tdesktop](https://github.com/telegramdesktop/tdesktop/tree/cde7daa989b4) | GPL v3 | C++ desktop. Format reference only, see [export schema](https://core.telegram.org/import-export). |
| [Web K](https://github.com/morethanwords/tweb/tree/1ae8c3d000d58329e23e92a64edfe5a7ca48c83e) | GPL v3 | web/pattern.svg and tgico.woff from public/assets/img and public/assets/fonts. Icon mapping from src/icons.ts and adapted peer colors from src/lib/appManagers/utils/peers/getPeerColorById.ts, Eduard Kuzmenko and contributors. The Solid/MTProto app is not bundled. |
| [botnick/telegram-media-downloader](https://github.com/botnick/telegram-media-downloader/tree/856c73dc0dc3) | MIT | Go downloader, excluded |
| [zsv555/telegram-media-downloader](https://github.com/zsv555/telegram-media-downloader/tree/f8d98e89fcb3) | MIT per LICENSE, API NOASSERTION | Python downloader, excluded |
| [Retro-Zero/telegram-export-md](https://github.com/Retro-Zero/telegram-export-md/tree/a15e60d263ee) | MIT | Python Markdown conversion, excluded |
| [hoelee/telegram-backup-downloader](https://github.com/hoelee/telegram-backup-downloader/tree/663e1892622c) | Apache 2.0 | Python downloader, excluded |
| [mozilla/pdf.js](https://github.com/mozilla/pdf.js/tree/c69d3953dcf1) | Apache 2.0 | JS PDF viewer excluded. Use local PDF handler. |
| [fflate 0.8.2](https://github.com/101arrowz/fflate/tree/v0.8.2) | MIT | Local UMD build in web/fflate.js, license included. |

Web code is GPL v3. Android additions are GPL v2 or later. Maintain source availability including matching upstream dependencies, notices and build scripts with distributions. Before distributing an APK configure independent application identity, icon, signing, API ID and Firebase configuration per the upstream README. Never commit secrets. No Telegram network or downloader is required for the archive parser. The upstream host still contains its own network services.

## Standalone Android preview

The APK built by build-offline.sh uses the native/ sources plus Archive and Months. Based on [Telegram Android 6121048](https://github.com/DrKLO/Telegram/tree/6121048fa20114a8a44534ffad0758a5587be63d/TMessagesProj/src/main), GPL v2 or later. The four .attheme files are from assets. ic_ab_back, msg_add, msg_folders, msg_search and msg_theme are from res/drawable-xxhdpi. TextBlockCell and CubicBezierInterpolator were adapted from java/org/telegram/ui/Cells and java/org/telegram/ui/Components. The standalone build does not include Telegram network services or the upstream client shell. Gson 2.10.1 is included under [Apache 2.0](licenses/GSON-LICENSE.txt).

### 0.3 Android
[DrKLO/Telegram at 6121048](https://github.com/DrKLO/Telegram/tree/6121048fa20114a8a44534ffad0758a5587be63d/TMessagesProj/src/main) (GPL-2.0-or-later). Under java/org/telegram/ui, ActionBar/MenuDrawable.java supplies the default 200 ms menu/back transition and geometry. The adaptation drops the update badge and action mode and injects density and color. ActionBar/ThemeColors.java supplies the seven avatar gradient pairs. The tiled PNG is a 720 px Inkscape rendering of res/raw/default_pattern.svg. The seven added msg_* WebP icons are from res/drawable-xxhdpi. TextBlockCell now accepts styled text and adjustable size. The drawer, filters, tabs, conversation layout and channel previews are local implementations. The launchable build does not include DialogCell or ChatActivity, Telegram accounts or subscription APIs.

### Native candidate review

The Native overlay continues to target the pinned GPL Telegram Android revision above. GitHub repository metadata and default branch revisions were checked for three alternatives. No code from the alternatives was copied into the application.

| Source and revision | License reported by GitHub | Integration decision |
| --- | --- | --- |
| [Sparklitt/oopz](https://github.com/Sparklitt/oopz/tree/e9884e191103177e8fd94588cf159e8891f77ac1) | AGPL-3.0 | Cross-messenger local history in Rust. A second storage engine and FFI would duplicate the current archive index. |
| [botnick/telegram-media-downloader](https://github.com/botnick/telegram-media-downloader/tree/856c73dc0dc333a963a554d1038ed969c9e7080c) | MIT | Go downloader and web dashboard. An authenticated backend is outside the offline mobile reader. |
| [Guneetgstar/TelegramMod](https://github.com/Guneetgstar/TelegramMod/tree/98c70374f88c88f3e07497724ce9dcf75bfa2f22) | GPL-2.0 | The README describes experimental account chat export. Mini Gram needs local import and avoids account activation. |
