# VietNav Companion

Android app relays Waze Mod navigation data to the VietNav quickapp on Xiaomi Smart Band 10 over Xiaomi interconnect.

RPK (band app): https://github.com/phucdt1234/Vietnav

Full architecture, Waze Mod data API notes and build instructions: see [CLAUDE.md](CLAUDE.md).

## Highlights

- Binds Waze Mod internal data API (route, turns, ETA, speed limit, speed cameras)
- Exclusive speed source: Waze data API XOR phone GPS (never both)
- Bidirectional settings sync with the band app (`__cfg__`)
- Notification-listener fallback for other navigation apps (Google Maps, HERE, VietMap)

## Setup

1. Install Waze Mod (com.waze) on the phone.
2. Install the matching VietNav RPK on the band, then this APK on the phone paired via Mi Fitness.
3. Open the app, grant permissions, tap "Enable Waze Mod source" and approve the consent screen inside Waze Mod.
4. Start navigating in Waze.
