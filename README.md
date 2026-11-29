# Workflow Radar for Android

Workflow Radar is a native Android monitor for GitHub Actions. It discovers repositories accessible to a fine-grained personal access token, loads recent workflow runs, shows active/failed/passed counts, and filters the run list. Tap a run to open it on GitHub.

## PAT permissions

Create a fine-grained token and grant **Actions: Read-only** and **Metadata: Read-only** on the repositories to monitor. The app stores the token encrypted with Android Keystore in app-private storage. Public repositories can also be entered manually without a token.

## Get the APK

Run `scripts/setup-workflow-radar-signing.ps1` once from an authenticated Windows GitHub CLI. It creates a persistent signing key locally, stores the key and passwords as GitHub Actions secrets, enables signed releases, and starts a release build. The workflow skips APK builds until this setup is complete.

After setup, pushes to `main` build a release APK, update the `latest` GitHub Release, and keep a 30-day workflow artifact. `versionCode` increments with each Actions run. The key is reused so later APKs install as updates. Because the currently published APK used a temporary key, uninstall that copy once before installing the first persistent-key build; later updates will install over it without uninstalling.

## Build locally

Install JDK 17, Android SDK Platform 35, and Gradle 8.13, then run:

```sh
gradle -p android assembleRelease
```

The root `index.html` remains the earlier browser prototype. The Android application source is in `android/`.

