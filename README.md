# DERA3 – درع

DERA3 is a native Android application for encrypted local storage of trusted contacts, on-demand location retrieval, and user-confirmed location sharing.

## Build

Open this directory in Android Studio (Android Gradle Plugin 8.7.3, JDK 17, Android SDK 35), or run:

```sh
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## What works

- Arabic and English UI, RTL/LTR layout, light/dark appearance.
- Up to 10 manually entered or contact-picker-selected recipients, with duplicate-number checks.
- AES-GCM encrypted app data using an Android Keystore key: contacts, activity history, and last known location.
- Foreground-only location permission. A location is refreshed when requested; if that times out, only an explicitly labeled last-known fix may be shared.
- Google Maps links and WhatsApp `wa.me` handoff with a prefilled message. The user must review and send every message.
- A local activity log that never reports a WhatsApp handoff as sent or delivered.

## Android limitations

An ordinary third-party app cannot intercept/block the shutdown screen, inspect failed lock-screen authentication attempts, turn on mobile data, or silently send WhatsApp messages. DERA3 does not claim to implement these system-level functions. It does not request background location or read the complete contacts database.

WhatsApp does not expose a supported consumer-account API for silently sending messages to multiple people. Emergency sharing therefore opens each recipient conversation one at a time and requires the user to confirm; delivery cannot be verified by this app.
