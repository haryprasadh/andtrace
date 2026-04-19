# AndTrace

Android app that tracks app usage and accessibility events, storing them locally with configurable retention.

## Features

- App usage event tracking via `UsageStatsManager`
- Deep event capture via Accessibility Service
- Notification listener integration
- Local SQLite storage with Room
- Background sync via WorkManager
- Compose UI with Material3

## Requirements

- Android 8.0+ (API 26)
- Permissions: `PACKAGE_USAGE_STATS`, `BIND_ACCESSIBILITY_SERVICE`, `BIND_NOTIFICATION_LISTENER_SERVICE`

## Build

```bash
./gradlew assembleDebug
```

## Tech Stack

- Kotlin + Jetpack Compose
- Room (local DB)
- WorkManager (background tasks)
- ViewModel + LiveData
