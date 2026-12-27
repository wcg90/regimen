# Regimen

Offline-first Android medication and habit tracker with Health Connect sync, built with Kotlin, Jetpack Compose, and Material 3.

## Features
- Flexible medication schedules, time blocks, PRN logging, reminders, and adherence history.
- Habit tracking with streaks, collapsible time-block groups, and optional **Health Connect** auto-completion.
- Per-habit Health Connect source filtering prevents echoed or stale records from secondary apps from triggering false completions.
- Daily auto-backup and JSON import/export via Android's Storage Access Framework (including source preferences).
- Built-in **Feedback & Support** in Settings with sanitized local crash logs (stack traces only—never exception messages or personal data).

## Privacy
- **100% offline** — no accounts, no analytics, no ad SDKs, and no `INTERNET` permission.
- Privacy Policy: https://wcg90.github.io/privacy/regimen.html

## Downloads & Releases
Signed APK and AAB builds are published via GitHub Actions on the [Releases](https://github.com/wcg90/regimen/releases) page.

## Feedback & Support
- Bug reports & feature requests: [GitHub Issues](https://github.com/wcg90/regimen/issues/new/choose)
- Email: `gentry.will+apps@gmail.com`

## Building & Testing
```bash
./gradlew testDebugUnitTest
```

## License
Licensed under the [GNU General Public License v3.0](LICENSE).
