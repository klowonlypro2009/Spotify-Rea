# Installation status

## Current release hold

Spotify REA is still under active development. **There is no current APK release for the latest source.**

The repository's existing public `preview` tag points to commit `1ddb2e4c7cf2cd413496c6c6fe7b83c247d10357`, while current `main` is at `e5f1ee0d62ac8777bd5540d3959eed4d08ac0f67`. The old preview APK therefore does not contain the current UI, playback, and catalog changes. Do not treat that file as the current build.

Normal GitHub Actions runs unit tests, assemble both debug and release variants, and upload temporary Actions artifacts: `spotify-rea-debug` for device installation and `spotify-rea-release-unsigned` for release-variant packaging validation. The unsigned artifact is not distributable. Gradle can sign a release build only when all four protected signing environment variables described in [the release process](RELEASE_PROCESS.md) are supplied. These CI runs do not replace the public preview release. Publishing a replacement requires a manual workflow dispatch with `publish_preview=true`; that step is being held until the project owner explicitly approves a release.

## Existing test installations

If an older test build is already installed and contains playlists or imported-library references you need, **do not uninstall it just to try another APK**. The app stores that data in app-private storage, which Android normally removes during uninstall.

Android permits an in-place update only when the installed app and the new APK are signed with the same signing certificate. Older CI builds may have been signed with different temporary runner keys, so an update can fail with **App not installed** or a signature-conflict message.

## Future installation

When a new preview is explicitly approved and published, this guide will be updated with the exact APK link and build commit. Until then, no APK download is recommended for verifying the current source.

## Common installation errors for existing test builds

- **“Problem parsing the package”** — confirm the device runs Android 8.0 or later, and that the downloaded file ends in `.apk` rather than `.zip`. Re-download if the file is incomplete.
- **“For your security, your phone is not allowed to install unknown apps from this source”** — enable installation permission for the browser/file manager that opened the APK, then retry.
- **“App not installed” while updating** — an existing package may have a different signing certificate. Do not uninstall until you have decided whether losing the app's private library and playlist data is acceptable.
- **“App not installed” on a first installation** — send the exact error text, Android version, and the origin of the file. The generic message alone is not enough to identify the cause.

## Preview-build limitations

Any future preview remains a debug-signed test build, not a production-signed release. The app currently focuses on local audio playback. Online streaming/provider integration and full physical-device validation are not yet complete.
