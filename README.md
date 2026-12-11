# Aura Browser 3

A full rewrite of Aura Browser for Android: a browser built on Android System WebView with a Safari-style
interface (iOS style on phones, macOS style on tablets, foldables and desktop mode).

Package `com.gr4nt.aurabrowser`, Android 8.0+ (API 26), target SDK 36. Signed with the same key
as 1.x/2.x so it installs over older versions.

## Status

The rewrite is built in phases. Each phase is pushed to `rewrite/3.0` and CI builds signed APKs.

| Phase | Scope | State |
|---|---|---|
| 1 | GeckoView engine behind `EngineSession`, phone UI shell (3 tab-bar layouts, glass bars, tab overview with groups and private tabs, start page, page menu, uploads with camera/files/photo picker, settings) | built |
| 2 | Bundled uBlock Origin, pop-up blocker, shields, element picker, HTTPS-only, cookie and fingerprinting protection | built |
| 3 | Multi-connection download manager | built |
| 4 | Media detection (video, audio, HLS, DASH, blob: and data: URLs), stream saving with lossless MP4 remux via MediaMuxer. DRM-protected and encrypted streams are refused; YouTube is excluded | built |
| 5 | Tablet, foldable and desktop layout: chosen by WindowSizeClass (medium and expanded widths) or forced in Settings; toolbar with centred address field, tab strip, sidebar with tab groups, bookmarks, Reading List and history; hardware-keyboard shortcuts | built |
| 5b | Engine switched from GeckoView to Android System WebView (APK about 100 MB smaller); uBlock Origin replaced by Aura Shields, a built-in filter engine using the same lists | built |
| 6 | Polish, remaining features, UI tests, performance | next |

## Stack

Kotlin, Jetpack Compose (custom UI, Material 3 only for basics), Android System WebView with AndroidX WebKit, Hilt, Room, DataStore,
Coroutines/Flow, OkHttp, Haze (backdrop blur). Typeface: Inter (SIL Open Font License, see
`licenses/`). Icons are original vector drawings in `ui/icons/AuraIcons.kt`.

Content blocking is Aura Shields (`blocking/FilterEngine.kt`): network filters (`||host^`,
wildcards, exceptions, third-party/type/domain options) are checked in `shouldInterceptRequest`,
and element hiding (`##`) is applied by `assets/web/aura.js`. Regex filters, scriptlets and
procedural cosmetic filters are not supported. The lists (EasyList, EasyPrivacy, Peter Lowe's
list, uBlock filters) are taken at build time from the pinned
[uBlock Origin](https://github.com/gorhill/uBlock) release by the `prepareFilters` Gradle task
(SHA-256 checked). Pop-up and redirect rules live in `blocking/PopupRules.kt`.

The engine is only reached through `engine/EngineSession.kt` (`engine/web/` is the WebView
implementation). The last GeckoView version is commit 8df73e0 on this branch.

## Glass

Bars are frosted glass: on Android 12+ they blur what is behind them, below that they use a tinted
translucent fill. It can be turned off in
Settings > Appearance.

## Build

CI (`.github/workflows/android-build.yml`) runs unit tests, then builds and signs one APK (no native code, so one APK fits every device) and an AAB, using the keystore in Actions secrets
(`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`). Most phones need the
arm64-v8a APK.

Locally: JDK 21, Android SDK 36, Gradle 8.14, then `gradle :app:assembleRelease`.
