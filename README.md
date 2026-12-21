# AutoLedger — Android MVP

AutoLedger is a dark-theme, offline-first Android app for tracking vehicle expenses in RUB.

## Included in v1.0.0
- Expense entry with title, category, amount, odometer reading and note.
- Local Room database (no account or network required).
- Dashboard with monthly and lifetime totals and latest entries.
- Expense history with delete action.
- Category breakdown analytics.

## Build
Requirements: Android Studio Ladybug or newer, JDK 17, Android SDK Platform 35.

1. Open this folder in Android Studio.
2. Allow Gradle sync and install missing SDK components if prompted.
3. Select `app` > `assembleDebug` (Build > Build Bundle(s) / APK(s) > Build APK(s)).
4. APK output: `app/build/outputs/apk/debug/app-debug.apk`.

Package: `ru.autoledger.app`  
Version: `1.0.0` (versionCode 1)

## Notes
This is an initial MVP, not yet a Play Store release candidate. Before publication, add automated tests, privacy policy, data export/backup, vehicle profiles, accessibility review, and signed release configuration. No analytics, ads, or third-party network calls are included.
