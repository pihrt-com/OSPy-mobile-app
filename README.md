# OSPy Project
Open Sprinkler Python [Git-Hub source](https://github.com/martinpihrt/OSPy)

# OSPy Mobile APP

[![Stable release](https://img.shields.io/github/v/release/pihrt-com/OSPy-mobile-app?display_name=tag&sort=semver&label=stable)](https://github.com/pihrt-com/OSPy-mobile-app/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/pihrt-com/OSPy-mobile-app/total?label=downloads&logo=github)](https://github.com/pihrt-com/OSPy-mobile-app/releases)
[![Android build](https://img.shields.io/github/actions/workflow/status/pihrt-com/OSPy-mobile-app/android.yml?branch=main&event=push&label=build&logo=githubactions)](https://github.com/pihrt-com/OSPy-mobile-app/actions/workflows/android.yml?query=branch%3Amain)
[![Google Play](https://img.shields.io/badge/Google_Play-available-3DDC84?logo=googleplay&logoColor=white)](https://play.google.com/store/apps/details?id=com.pihrt.ospy.mobile)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](https://github.com/pihrt-com/OSPy-mobile-app#build)

Android client for the OSPy `/api/v1`. App on [Google store](https://play.google.com/store/apps/details?id=com.pihrt.ospy.mobile)
<a href="https://play.google.com/store/apps/details?id=com.pihrt.ospy.mobile">
  <img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" alt="Get it on Google Play" width="220">
</a>

Current source version: **0.3.37** (`versionCode 45`, release date `2026-10-31`).

## Screenshots

### English

<p><a href="docs/screenshots/en/overview.png"><img src="docs/screenshots/en/overview.png" width="23%" alt="English overview"></a> <a href="docs/screenshots/en/stations.png"><img src="docs/screenshots/en/stations.png" width="23%" alt="English stations"></a> <a href="docs/screenshots/en/programs.png"><img src="docs/screenshots/en/programs.png" width="23%" alt="English programs"></a> <a href="docs/screenshots/en/sensors.png"><img src="docs/screenshots/en/sensors.png" width="23%" alt="English sensors"></a></p>

### Čeština

<p><a href="docs/screenshots/cs/overview.png"><img src="docs/screenshots/cs/overview.png" width="23%" alt="Český přehled"></a> <a href="docs/screenshots/cs/stations.png"><img src="docs/screenshots/cs/stations.png" width="23%" alt="České stanice"></a> <a href="docs/screenshots/cs/programs.png"><img src="docs/screenshots/cs/programs.png" width="23%" alt="České programy"></a> <a href="docs/screenshots/cs/sensors.png"><img src="docs/screenshots/cs/sensors.png" width="23%" alt="České snímače"></a></p>

## Localization

The app uses native Android string resources and includes English, Czech, German, Polish and Slovak. Android 13 and newer can select a language specifically for OSPy Mobile. See [TRANSLATIONS.md](TRANSLATIONS.md) for the POEditor, Weblate and Android Studio workflow and automated validation.

## Build

Install Android Studio with Android SDK 37 and JDK 17. Open this directory, allow Gradle to synchronize and run or build the `app` configuration. GitHub Actions also builds a debug APK on every push and pull request using JDK 17 and the Gradle version pinned by the repository wrapper. The workflow retains the debug APK and complete HTML, text and SARIF Lint reports for diagnosis.

The repository intentionally does not contain `local.properties`, SDK files, signing keys or built APK files. The checked-in `app/google-services.json` contains the public Firebase project and application identifiers required by the Android build; it is not a service-account credential and cannot authorize server-side FCM sending.

Release signing normally reads `%USERPROFILE%/android-keys/ospy-mobile-signing.properties`. When the protected key directory is elsewhere, set `OSPY_MOBILE_SIGNING_PROPERTIES` to the absolute properties-file path for that build. If its historical `storeFile` path no longer exists after moving to another computer, the build looks for a keystore with the same filename next to the selected properties file; neither file belongs in this repository.

The complete server-side contract is documented in the [OSPy Mobile API v1 reference](https://github.com/martinpihrt/OSPy/blob/master/api/docs/Mobile_API_v1.md) and exposed by every installation at `/api/v1/openapi.json`.
