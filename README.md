<p align="center">
  <img src="docs/readme/app-icon.png" width="112" height="112" alt="Lístkomat app icon">
</p>

<h1 align="center">Lístkomat: SMS transit tickets</h1>

<p align="center">
  Buy a public-transport ticket in 10 Czech cities with one text message. Native Android app in Kotlin and Jetpack Compose.
</p>

<p align="center">
  <a href="https://play.google.com/store/apps/details?id=cz.flipcom.listkomat&amp;hl=en"><img src="docs/readme/google-play.png" height="44" alt="Get it on Google Play"></a>
  &nbsp;
  <a href="https://apps.apple.com/app/l%C3%ADstkomat/id6780662652"><img src="docs/readme/app-store.svg" height="44" alt="Download on the App Store"></a>
</p>

<p align="center">
  <a href="https://bugsbunny338.github.io/listkomat-web/en/">Website (English)</a>
  ·
  <a href="https://bugsbunny338.github.io/listkomat-web/">Web (česky)</a>
  ·
  <a href="https://github.com/BugsBunny338/listkomat-ios">iPhone app</a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&amp;logoColor=white" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&amp;logoColor=white" alt="Kotlin, Jetpack Compose">
</p>

<p align="center">
  <img src="docs/readme/01-praha-list.jpg" width="190" alt="Ticket list for Prague: transit ticket in one text">
  <img src="docs/readme/02-cities.jpg" width="190" alt="City picker: 10 Czech cities, one app">
  <img src="docs/readme/03-notification.jpg" width="190" alt="Ticket countdown in the notifications">
  <img src="docs/readme/04-map.jpg" width="190" alt="Live transit map of Prague">
</p>

## What it does

Czech cities sell transit tickets by premium SMS: you text a code to a short number and the
ticket comes back as a reply, billed by your mobile carrier. Lístkomat remembers the numbers and
codes for you. Pick a city and a ticket, the app pre-fills the SMS, you press Send.

- **10 cities:** Prague, Brno, Ostrava, Plzeň, Liberec, Olomouc, Ústí nad Labem, Hradec Králové,
  České Budějovice, Pardubice. The nearest one is picked from your location, on the device.
- **Ticket countdown** in an ongoing notification, and a notification when the ticket expires.
- **Live vehicle map** for Prague and Brno: trams, metro, buses, trolleybuses and trains.
- **No account, no top-up, no data needed** to buy a ticket. Czech and English.

A Czech SIM card is needed to buy tickets; anyone can look around.

## How it's built

Same product decisions as the [iOS app](https://github.com/BugsBunny338/listkomat-ios), which is
the reference for every feature:

- **SMS handoff, not automation.** Buying launches the user's SMS app via an
  `smsto:` intent with the ticket code prefilled; the user presses send
  themselves. No SMS permission, no Play policy exposure. Don't "upgrade" this
  to `SmsManager`.
- **Catalog-driven.** Cities/tickets come from
  [listkomat-catalog](https://github.com/BugsBunny338/listkomat-catalog)'s
  `tickets.json`: remote (freshest) → disk cache (last good) → bundled asset
  (offline fallback). Ticket fixes need no app release. The schema is a
  two-client contract with iOS: additive changes only.
- **Validity is anchored to confirmation, not send.** The operator's
  confirmation SMS arrives ~2 min after send, so the countdown starts pending
  ("waiting for confirmation") and the user can re-anchor with *Confirm now*:
  the same `TicketTimeline` math as iOS, 120 s buffer.
- **Live maps from open data.** Prague vehicle positions come through a small
  Cloudflare Worker (in [listkomat-ios/proxy](https://github.com/BugsBunny338/listkomat-ios/tree/main/proxy))
  that holds the Golemio (PID) API key and serves one cached, trimmed copy to
  every user; Brno streams straight from the city's open GIS feed. The map is
  MapLibre with OpenFreeMap tiles, not the Google Maps SDK, so the app keeps
  "No data collected" on Play.
- **Privacy first.** No analytics, no ads, no tracking or third-party SaaS
  SDKs. Location only picks the nearest city and never leaves the phone.
  Crash data comes from Play vitals.
- **Native on each platform.** Shared brand and catalog with iOS; components,
  UX and maps are Android-native (Material 3).

Czech-first UI (`values/`), English localization (`values-en/`); catalog
`i18n.en` overrides apply at render time.

Lístkomat is a personal project by Jiří Zajíc. Most of the code is written by
AI coding agents that he directs and reviews.

## Development

```sh
# toolchain (macOS): brew install openjdk@17 android-commandlinetools
# then: sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
./gradlew assembleDebug   # app/build/outputs/apk/debug/app-debug.apk
./gradlew test            # JVM unit tests (timeline math, catalog contract)
./gradlew lintDebug       # a gate: NewApi must stay at 0 errors (minSdk 26)
```

`local.properties` (gitignored) must point `sdk.dir` at the Android SDK.

- Package `cz.flipcom.listkomat`, minSdk 26, target/compile SDK 36.
- The premium-SMS purchase itself can't be exercised on an emulator (no SIM);
  that step needs a real device with a Czech SIM.
- Releases: `scripts/play_release.py`; store texts in `play/listing/`, release
  notes in `play/release-notes/`, screenshots in `play/screenshots/`. Never
  edited in the Play Console. Details: [docs/play-launch.md](docs/play-launch.md).
- Working notes for contributors and agents: [CLAUDE.md](CLAUDE.md).

## History

Built because friends asked for an Android version
([listkomat-ios#5](https://github.com/BugsBunny338/listkomat-ios/issues/5)),
started in August 2026. Version 1.0 went live on Google Play on 19 November 2026.

## Licence

[MIT](LICENSE). The Alte Haas Grotesk font in `app/src/main/res/font/` is freeware by Yann
Le Coroller under its own terms ([AlteHaasGrotesk-LICENSE.txt](AlteHaasGrotesk-LICENSE.txt)).

The MIT licence covers the source code. The Lístkomat name, app icon and store artwork are not
licensed for reuse: if you publish your own build, please give it a different name and icon.
