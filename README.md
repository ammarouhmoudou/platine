# platine

A from-scratch launcher for the **Innioasis Y1** music player: click wheel, 480x360 screen, Android 4.2.2.

**Status: v0.1.** Verified in the desktop emulator, not yet tested on a real Y1.

No frameworks, no Android widgets: every screen is drawn by hand on one canvas, in two looks.
**Noir** (black) and **Blanc** (white) share every size and rule and differ only in four colours.

![Platine in Noir (top) and Blanc (bottom): main menu and Now Playing](docs/screenshots/hero.png)

The screenshots use the built-in demo library: example album titles with abstract shapes for covers.
On a real player the covers come from your own music files.

## What it does

- **Music**: Album Flow (a sliding row of covers), Artists, Albums, Songs, Genres, Composers, Audiobooks,
  an On-The-Go playlist (hold the centre button on a song), Search with a letter strip.
- **Now Playing**: wheel = volume, centre then wheel = scrub, play / pause / next / previous on the ring.
- **Shuffle Songs**, shuffle by songs or albums, repeat one / all, volume limit.
- **Radio**: tuner and a station list where you hide the stations you don't want (example data: see Status).
- **Extras**: stopwatch, screen lock, and *Orbit*, a small original game played with the wheel.
- **Settings**: Noir / Blanc, show or hide main-menu and music-menu rows, backlight, brightness, clicker, reset.
- No clock anywhere, on purpose: setting the time on the Y1 is a chore, so it would mostly be wrong.

| | Noir | Blanc |
|---|---|---|
| Boot | ![](docs/screenshots/noir-boot.png) | ![](docs/screenshots/blanc-boot.png) |
| Album Flow | ![](docs/screenshots/noir-album-flow.png) | ![](docs/screenshots/blanc-album-flow.png) |
| Radio | ![](docs/screenshots/noir-radio-tuner.png) | ![](docs/screenshots/blanc-radio-tuner.png) |
| Stations | ![](docs/screenshots/noir-stations.png) | ![](docs/screenshots/blanc-stations.png) |
| Settings | ![](docs/screenshots/noir-settings.png) | ![](docs/screenshots/blanc-settings.png) |

## Run it on a PC (no player needed)

The same Java code runs on the desktop against small stand-ins for Android's drawing classes (`preview/shim`).

```powershell
.\emulator.ps1      # then open http://127.0.0.1:8794/
```

A browser page shows the player with a click wheel you can drag (or use the mouse wheel / arrow keys,
Enter = centre, Esc = Menu, Space = play). Songs play for real: it reads the MP3s in
`%USERPROFILE%\Music\Y1-backup\Music` (or the folder in `CLASSIC_MUSIC`, or `.\emulator.ps1 -Music <folder>`).
With no MP3s it shows the demo library, which is silent.

```powershell
.\preview.ps1       # renders every screen in both looks to design\preview\
```

## Build the APK

Windows + PowerShell, no Gradle. `build.ps1` expects the tools next to this folder:

```
..\tools\jdk17\<jdk folder>\          JDK 17
..\tools\android-sdk\platforms\android-34\
..\tools\android-sdk\build-tools\34.0.0\
```

```powershell
.\build.ps1         # aapt2 -> javac -> d8 (--min-api 17) -> zipalign -> apksigner  =>  build\Classic.apk
```

It signs with a debug key it creates on first run. `check.ps1 -Out <folder>` only compiles, for both targets.

## Install on a Y1

> **Untested on hardware so far.** Read all of this first.

Stock Y1 firmware (3.0.x and 3.1.x) has ADB switched off, so you cannot install an app on an untouched player.
You need a community firmware based on **3.1.x** that turns ADB on (for example Better-Y or InniClassic).

> **Never downgrade.** Players made from about March 2026 onwards stop booting if you flash anything older than 3.0.7.
> Do **not** use the old "ADB-2.1.9" image. Back up your music first.

Then:

```powershell
adb install build\Classic.apk
```

and choose Platine as the home app when the player asks. The package is `app.classic`.

## How it's made

- `src/app/classic`: the app. `ClassicView` is the frame (screen stack, buttons, slide animation, title bar,
  drawing kit); each screen is a small class (`Screen`, `ListScreen`, `MenuScreen`...), wired together in `Menus.java`.
  `Theme.java` holds the two looks. `Playback` is the queue, behind a `Player` interface:
  `AndroidPlayer` (MediaPlayer) on the device, the browser's audio element in the emulator.
- Built for the Y1's TN panel: flat colours only, no gradients, no blur, no thin grey-on-grey.
- Android 4.2 / API 17 only. The compiler targets a newer SDK, so the dex was checked against the API level of every
  framework call it makes.
- `preview/src/app/classic/NavCrawl.java` presses every row of every menu, in both looks, with the demo library,
  a real library and an empty one, and fails on any crash or row that does nothing.

## Status

Verified on a PC:
- the emulator: real playback, every menu row, both looks;
- the APK builds (about 80 KB).

**Not verified on a real Y1 yet**: playback through Android's MediaPlayer, the music index and covers, the
centre-button long press, media buttons with the screen off, and how the TN screen renders the two looks.

Not built: video, photos, podcasts, notes (they show a polite, slightly judgemental empty screen).
The radio uses example stations: driving the Y1's FM chip from an app is not done.

## History

- **12 Nov 2026**: started as "Y1 Classic", a custom launcher for the Y1, with the no-Gradle build.
- **15 Nov 2026**: plan revised after finding out that stock firmware has ADB switched off and that old images must not be flashed on newer players.
- **2-3 Dec 2026**: art direction settled on two looks, Noir and Blanc, built into the app; desktop previews and the browser emulator.
- **3 Dec 2026**: real playback in the emulator, every menu row reachable, clock removed, renamed **Platine** with its own ring logo and spinning boot.
- **9 Dec 2026**: v0.1 published.

## License

[MIT](LICENSE) © 2026 Ammar Ouhmoudou.
Not affiliated with Innioasis or with any other brand. Album titles in the demo library are only example data.
