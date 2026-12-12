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

Current source version: **0.3.39** (`versionCode 47`, version date `2026-12-12`).

## Home-screen widgets

Open the Android launcher’s Widgets picker and select OSPy. Add Stations, Temperature and humidity (Air Temp Humi), Tank level (Current Loop Tanks Monitor), OSPy status, or Irrigation mode. Select a saved installation for each widget and, where applicable, select a sensor or tank. If a widget needs local network access on Android 17, open its installation in OSPy first and grant the permission there.

The refresh icon requests an immediate update. Android schedules background updates according to device conditions. The widget shows the server’s measurement time or the time it checked irrigation status, and marks retained readings as out of date after a failed refresh. Tap the widget to open its installation in OSPy. Widgets display monitoring data only and hide it when application authentication is enabled.

To resize a widget, touch and hold it on the home screen and drag the resize handles provided by your launcher. Compact widgets show the main values. Larger sizes add the installation or source name, more station rows and the tank level bar.

## Communication log

Open Communication log in App settings or Installations to diagnose sign-in and session renewal. The local log keeps the latest 200 events and can be copied or cleared. It records the request source, times, refresh outcome, HTTP status, safe diagnostic codes, request ID and whether the replacement token was saved. It excludes credentials, addresses and request or response bodies. Compare the time with the server’s Communication log to see why OSPy accepted or rejected the refresh.

## Screenshots

### English

<p><a href="docs/screenshots/en/overview.png"><img src="docs/screenshots/en/overview.png" width="23%" alt="English overview"></a> <a href="docs/screenshots/en/stations.png"><img src="docs/screenshots/en/stations.png" width="23%" alt="English stations"></a> <a href="docs/screenshots/en/programs.png"><img src="docs/screenshots/en/programs.png" width="23%" alt="English programs"></a> <a href="docs/screenshots/en/sensors.png"><img src="docs/screenshots/en/sensors.png" width="23%" alt="English sensors"></a></p>

### Čeština

<p><a href="docs/screenshots/cs/overview.png"><img src="docs/screenshots/cs/overview.png" width="23%" alt="Český přehled"></a> <a href="docs/screenshots/cs/stations.png"><img src="docs/screenshots/cs/stations.png" width="23%" alt="České stanice"></a> <a href="docs/screenshots/cs/programs.png"><img src="docs/screenshots/cs/programs.png" width="23%" alt="České programy"></a> <a href="docs/screenshots/cs/sensors.png"><img src="docs/screenshots/cs/sensors.png" width="23%" alt="České snímače"></a></p>

## Localization

The app uses native Android string resources and includes English, Czech, German, Polish and Slovak. Android 13 and newer can select a language specifically for OSPy Mobile. See [TRANSLATIONS.md](TRANSLATIONS.md) for the POEditor, Weblate and Android Studio workflow and automated validation.

## Build

Install Android Studio with Android SDK 37 and JDK 17.
The complete server-side is documented in the [OSPy Mobile API v1 reference](https://github.com/martinpihrt/OSPy/blob/master/api/docs/Mobile_API_v1.md) and exposed by every installation at `/api/v1/openapi.json`.
