# Release Process

SvagaTV is released by its maintainer through GitHub Releases on
[`NekitTOP4IK/svagatv`](https://github.com/NekitTOP4IK/svagatv). Pushing an annotated tag
`v<versionName>` runs `.github/workflows/release.yml`, which tests, signs, verifies and
publishes the release. There is no separate candidate or approval stage.

Where the APK goes:

- The GitHub Release gets `SvagaTV-<version>.apk`, its `.sha256` and `SvagaTV.apk`.
- `SvagaTV.apk` keeps the same name in every release, so
  `https://github.com/NekitTOP4IK/svagatv/releases/latest/download/SvagaTV.apk` always
  downloads the newest build. The Svaga+ site links to it.
- The in-app updater reads `https://api.github.com/repos/NekitTOP4IK/svagatv/releases/latest`
  (`UpdateUtils.DEFAULT_RELEASE_API_URL`).
- Every release is a full release, never a prerelease, because `releases/latest` skips
  prereleases.
- The APK is one universal build (all ABIs). An arm64-only build would save about 5 MB,
  since most native size is ML Kit's arm64 translator. The cost is a second file and a
  "which one?" question for users.

## One-time setup: the signing key

Android installs an update only over an APK signed with the same key, so this key is for
the app's whole life. If you lose it, users must uninstall to update. Never commit it or
share it.

1. Create the keystore outside the repository. `keytool` comes with the JDK:

   ```powershell
   & "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot\bin\keytool.exe" -genkeypair -v -keystore "$HOME\Documents\svagatv-release.jks" -alias svagatv -keyalg RSA -keysize 4096 -validity 10000
   ```

2. Back up the `.jks` file and both passwords: a password manager, plus a copy off this computer.
3. Add four repository secrets (Settings > Secrets and variables > Actions):
   - `KEYSTORE_BASE64`: the file as base64, from
     `[Convert]::ToBase64String([IO.File]::ReadAllBytes("$HOME\Documents\svagatv-release.jks")) | Set-Clipboard`
   - `KEYSTORE_PASSWORD`
   - `KEY_ALIAS`: `svagatv`
   - `KEY_PASSWORD`
4. Put the certificate's SHA-256 into `scripts/release/official-signing-certificate.sha256`
   and commit it. This is public and not a secret. Get the `SHA256:` line from:

   ```powershell
   & "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot\bin\keytool.exe" -list -v -keystore "$HOME\Documents\svagatv-release.jks" -alias svagatv
   ```

   Colons and case are ignored. The workflow refuses an APK signed with any other key.

Local `assembleRelease` stays unsigned unless `app/release-keystore.jks` and every credential
(`KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) are present. Gradle never falls back to the
debug key.

## Versions

- `versionName` in `app/build.gradle.kts` must be plain `X.Y.Z`. The release tooling rejects
  suffixes, and the updater compares the numbers only.
- `versionCode` must be higher than in every published release.
- The tag is `v` + `versionName`, for example `v1.0.0`.

## Releasing

1. On `main`, bump `versionName` and `versionCode`. Then write
   `docs/release-notes/<versionName>.md` (Markdown; the updater shows it) and update
   `CHANGELOG.md`.
2. Check locally:

   ```powershell
   .\gradlew.bat test lintDebug assembleRelease --no-daemon --console=plain
   node --test docs/site.test.js .github/workflows/release.test.mjs scripts/release/*.test.mjs
   ```

3. Do the manual QA in `docs/MANUAL_QA.md` on a phone, then commit and push.
4. Tag the release commit and push the tag:

   ```powershell
   git tag -a v1.0.0 -m "SvagaTV 1.0.0"
   git push origin v1.0.0
   ```

5. Watch the Release workflow. It stops before publishing if any check fails:
   - the tag is not `v<versionName>`, or the release notes are missing;
   - a secret is missing;
   - tests or lint fail;
   - the package is not `com.olesha.entertainment.svagatv`;
   - the version differs, or the signing certificate differs.

## After publishing

- Check that the release page has the three assets.
- Check that the stable link downloads the new version.
- Install over the previous release on a phone.
- If a release is broken, publish a new version with a higher `versionCode`. Do not move or
  reuse a tag, because the updater and users already saw it.
