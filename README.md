# Workflow Radar for Android

Workflow Radar is a native Android monitor for GitHub Actions. It discovers repositories accessible to a fine-grained personal access token, loads recent workflow runs, shows active/failed/passed counts, and filters the run list. Tap a run to open it on GitHub.

## PAT permissions

Create a fine-grained token and grant **Actions: Read-only** and **Metadata: Read-only** on the repositories to monitor. Enter it in the app. The token is held in app memory only; it is not written to preferences or files. Clearing the field or closing the app discards it. Public repositories can also be entered manually without a token.

## Get the APK

GitHub Actions builds a signed release APK whenever code is pushed to `main` and updates the `latest` GitHub Release with `Workflow-Radar.apk`. The Actions run also keeps the APK as a 30-day artifact.

The automated release uses a temporary signing key because this repository has no private signing secret configured. To install an APK from a later run over an earlier one, uninstall the earlier app first. This erases the app's local data; the PAT is not saved by the app.

## Build locally

Install JDK 17, Android SDK Platform 35, and Gradle 8.13, then run:

```sh
gradle -p android assembleRelease
```

The root `index.html` remains the earlier browser prototype. The Android application source is in `android/`.

