# Release process and signing

## Current release gate

The project is not yet approved for public release. Android CI must pass both unit tests and debug/release APK assembly, then the signed release APK must be installed and exercised on physical Android hardware. See [device validation](testing/device-validation.md) for the manual test record.

Current CI artifacts have different purposes:

- `spotify-rea-debug`: installable development build for device testing; signed with the CI debug key.
- `spotify-rea-release-unsigned`: release-variant compilation/package validation only. It is unsigned and must not be distributed as a production APK.

No public preview or stable release should be published until the owner explicitly approves it.

## Production signing

Release signing is optional and is read from environment variables by `app/build.gradle.kts`. Keep the keystore outside the repository and back it up securely. The four values must all be present or all absent; a partial configuration fails the Gradle configuration rather than silently producing an unexpected artifact.

Required environment variables:

- `ANDROID_RELEASE_STORE_FILE`: absolute path to the release keystore.
- `ANDROID_RELEASE_STORE_PASSWORD`: keystore password.
- `ANDROID_RELEASE_KEY_ALIAS`: signing key alias.
- `ANDROID_RELEASE_KEY_PASSWORD`: key password.

With all four values set, run:

```bash
./gradlew :app:assembleRelease
```

The signed APK is normally written to `app/build/outputs/apk/release/app-release.apk`. Without those variables, Gradle creates `app-release-unsigned.apk` for CI validation.

Do not put passwords in source control, Gradle files, command-line arguments, issue comments, or chat. For CI signing, use protected repository secrets and a protected release workflow; do not expose signing secrets to untrusted pull-request jobs.

## Required pre-publication checks

1. **Resolve licensing and project identity.** The public repository currently has no root `LICENSE` file, so the owner must choose and add an appropriate license (or clearly document that the source is all-rights-reserved) before inviting public reuse. The current app/repository name includes “Spotify”; choose an original product name and remove confusing Spotify branding unless the owner has explicit authorization. A non-affiliation disclaimer alone does not grant trademark rights.
2. Confirm Android CI is green for the exact commit to be released.
2. Confirm the signed APK's package ID, version code/name, minimum SDK, and signing certificate.
3. Install the signed APK on a physical device and complete the device-validation checklist.
4. Test upgrade from the previous signed build, app data preservation, cold start, local file permissions, background playback, media controls, audio focus, Bluetooth routing, queue edits, lyrics, and error recovery.
5. Review privacy disclosures, permissions, app label/icon, release notes, and support/contact information.
6. Confirm no proprietary Spotify APK material, unauthorized provider integration, private credentials, or third-party assets are packaged.
7. Obtain explicit owner approval before publishing a release or updating a public preview.

A successful build is not a substitute for device validation or release approval.
