# LiteBox

Turn any website into a lightweight Android app (Hermit-style).

## Features
- Add any website as an app, with favicon icon
- Home-screen shortcuts, each opens as its own entry in Recents
- Per-app settings: desktop site, force dark, data saver, fullscreen, keep screen on, JavaScript
- Pull-to-refresh, progress bar, offline error page with Retry
- File upload, file download, fullscreen video, tel:/mailto:/intent: links
- Material 3 UI with dynamic colors and dark mode

## Build
Push to `main`. GitHub Actions builds the APK and publishes it under **Releases**.

## Own signing key (optional, recommended)
1. `keytool -genkeypair -v -keystore release.jks -alias litebox -keyalg RSA -keysize 2048 -validity 10000`
2. `base64 -w0 release.jks` -> save as repo secret `KEYSTORE_BASE64`
3. Add secrets: `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`

Without these, the APK is signed with a throw-away debug key (installs fine, but updates over an older build may need uninstall first).
