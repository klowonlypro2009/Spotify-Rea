# Install Spotify REA preview

## Download

[**Download Spotify-REA-preview.apk**](https://github.com/klowonlypro2009/Spotify-Rea/releases/download/preview/Spotify-REA-preview.apk)

[Open the preview release page](https://github.com/klowonlypro2009/Spotify-Rea/releases/tag/preview) if you want to check the build notes first.

This link points directly to the APK file. It is not the ZIP file used by GitHub Actions. The preview is replaced only after the automated tests and APK build succeed on `main`.

## Requirements

- Android 8.0 (API 26) or later.
- Enough free device storage for the APK and app installation.
- Local audio files that Android can expose through its document picker.

## Install

1. Open the download link on your Android phone.
2. Download `Spotify-REA-preview.apk`.
3. Open the downloaded APK from the browser's Downloads list or your file manager.
4. If Android asks, enable **Allow from this source** for that browser or file manager.
5. Return to the APK and tap **Install**.

You do not need to extract the APK. If you downloaded a ZIP from the Actions page instead, extract that ZIP first and open the `app-debug.apk` inside it.

## Updating an earlier test build

Android permits an in-place update only when the installed app and the new APK are signed with the same signing certificate.

The preview workflow now retains one development signing key between CI builds. APKs created by older CI runs may have been signed with a different temporary runner key. Android can reject the first update from one of those older builds with **App not installed** or a signature-conflict message.

**Do not uninstall the old app unless you are willing to lose its app-private data.** Spotify REA stores its imported-library index, saved playlists, and playback snapshot inside app storage; uninstalling normally removes that data. If the old app contains anything you need, keep it installed and send the exact installation error before removing it.

## Common installation errors

- **“Problem parsing the package”** — confirm the device runs Android 8.0 or later, and that the downloaded file ends in `.apk` rather than `.zip`. Re-download if the file is incomplete.
- **“For your security, your phone is not allowed to install unknown apps from this source”** — enable installation permission for the browser/file manager that opened the APK, then retry.
- **“App not installed” while updating** — an existing package may have a different signing certificate. Do not uninstall until you have decided whether losing the app's private library and playlist data is acceptable.
- **“App not installed” on a first installation** — send the exact error text, Android version, and whether the file came from the direct preview link or an Actions ZIP. The generic message alone is not enough to identify the cause.

## Preview-build limitations

This is a debug-signed preview, not a production-signed release. The app currently focuses on local audio playback. Online streaming/provider integration and full physical-device validation are not yet complete.
