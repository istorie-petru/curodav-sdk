# Curodav for Android

Five native Android apps for [Curodav](https://github.com/istorie-petru/curodav), the self-hosted personal organiser. Every app needs your own Curodav server; the phone keeps only a cache.

| App | What it is for |
|---|---|
| Curodav Mini | Files, notes, tasks, calendar and habits, with reminders and home screen widgets |
| Curodav Plack | Books, films and series: a reader for EPUB, MOBI, AZW3, FB2, PDF and comics, tracking, and adding new titles |
| Curodav Sound | Music player with playlists, lyrics, equaliser, sleep timer and a widget |
| Curodav Pineart | Pictures with boards, links, keywords, a keyword graph and a mode for sensitive pictures |
| Curodav Purse | Money: add an expense in seconds, even offline, with accounts, scheduled payments, insights and widgets |

## Requirements

- Android 8.0 or newer.
- Curodav server 5.1.6 or newer, reachable over HTTPS. Purse and the dictionary in Plack need 5.3.0.

## Install

The easiest way is Droid-ify (or F-Droid, Neo Store): open https://istorie-petru.github.io/curodav-sdk/ on the phone and press "Add to Droid-ify", or add the repository by hand with the address and fingerprint shown there. Droid-ify then installs every Curodav app and keeps it up to date.

You can also download the APK of the app you want from the releases page of this repository, open it on the phone and allow the install when Android asks. Updates install over the old version, from either place.

All the apps are signed with the same key. Mixing builds signed with different keys stops them from sharing a pairing.

## Connect to your server

1. In the web app, open Settings, then Connections.
2. Next to All phone apps, press Connect all.
3. In any Curodav app, choose Scan QR code and point the phone at the code.

The app that reads the code gives every other installed Curodav app its own access. The code is shown once. Each app can also be connected, or removed, on its own.

The [wiki](https://github.com/istorie-petru/curodav/wiki/Android-Apps) has more about each app.

## Build

You need JDK 17 and the Android SDK (platform 35). Put the SDK path in `local.properties` as `sdk.dir=...`, then:

```bash
./gradlew :apps:mini:assembleDebug
```

Replace `mini` with `plack`, `sound`, `pineart` or `purse`. Finished APKs are also copied to `apk/`.

Debug builds allow plain HTTP for a test server. Release builds need HTTPS. A release build is signed with `keystore.properties` at the repository root (`tools/make-signing-key.sh` creates it). Without it the release APK is left unsigned and will not install.

Run the tests with:

```bash
./gradlew testDebugUnitTest
```

## Layout

| Folder | Holds |
|---|---|
| `apps/` | One installable app per folder |
| `core/sdk` | The server client and pairing |
| `design-system` | Shared theme and components |
| `brand` | Icons and colour schemes, with the scripts that draw them |

The notes editor in `apps/mini/src/main/assets/editor` is built from `tools/editor-bundle` in the web app repository. Do not edit those files by hand.

## Licence

GNU Affero General Public License v3.0, the same as the web app. See [LICENSE](LICENSE). Bundled and linked third-party software is listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
