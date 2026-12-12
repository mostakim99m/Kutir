# Kutir

Turn any website into its own app on Android, each with a separate login, a home-screen icon and its own settings.

<!-- Add a screenshot at docs/screenshot.png, then uncomment the next line -->
<!-- ![Kutir](docs/screenshot.png) -->

## Features

- **Lite apps from any website.** Enter a URL and get a full-screen app with no address bar. The site's favicon becomes the app icon, and you can pin it to the home screen.
- **Separate sessions.** Every app has its own cookies and logins, so you can sign in to two accounts of the same site side by side (up to 10 apps).
- **Ad block.** Built-in list, import any hosts-format list, and add your own rules (`example.com`, `*tracker*`, `@@allowed.com`).
- **Per-app settings.** Dark mode, desktop site, block images, keep screen on, fullscreen, pull to refresh, and custom CSS.
- **Works like a real app.** Video fullscreen, file upload and download, camera, microphone and location for sites that ask, plus an offline page with pull-to-retry.
- Light and dark theme that follows the system.

## Install

1. Download the latest `Kutir.apk` from **[Releases](https://github.com/mostakim99m/Kutir/releases/latest)**.
2. Open it on your phone and allow *Install unknown apps* when asked. New versions install over the old one.

Requires Android 9 or newer.

## Building

Every push to `main` builds a signed release APK with GitHub Actions and publishes it under Releases (the last 5 are kept). To build manually: **Actions › Build APK › Run workflow**.

## Notes

- Changes to an app's settings apply the next time you open it.
- Ad block works by domain and URL rules, so it will not remove ads served from a site's own domain.

---

Developed by **Mostakim Alam**
