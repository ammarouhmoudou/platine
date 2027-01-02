<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/brand/banner-noir.svg">
  <img src="docs/brand/banner-blanc.svg" alt="platine: a click-wheel launcher for the Innioasis Y1" width="820">
</picture>

<br><br>

<img alt="version 0.1" src="https://img.shields.io/badge/version-0.1-0d0d0d?style=flat-square&labelColor=f2efe8">
<img alt="Android 4.2, API 17" src="https://img.shields.io/badge/android-4.2%20%C2%B7%20API%2017-0d0d0d?style=flat-square&labelColor=f2efe8">
<img alt="APK about 145 KB" src="https://img.shields.io/badge/apk-~145%20KB-0d0d0d?style=flat-square&labelColor=f2efe8">
<img alt="no Gradle, no frameworks" src="https://img.shields.io/badge/build-no%20Gradle-0d0d0d?style=flat-square&labelColor=f2efe8">
<a href="LICENSE"><img alt="MIT license" src="https://img.shields.io/badge/license-MIT-0d0d0d?style=flat-square&labelColor=f2efe8"></a>

<br>

[What it does](#what-it-does) · [Try it on a PC](#run-it-on-a-pc-no-player-needed) · [Build](#build-the-apk) · [Install](#install-on-a-y1) · [How it's made](#how-its-made) · [Status](#status)

</div>

<br>

**Platine** is a from-scratch launcher for the **Innioasis Y1** music player: click wheel, 480x360 screen, Android 4.2.2.

No frameworks, no Android widgets: every screen is drawn by hand on one canvas, in two looks.
**Noir** (black) and **Blanc** (white) share every size and rule and differ only in four colours.

> **Status: v0.1 released, 0.2 in progress on `main`** ([changelog](CHANGELOG.md)). Runs on a real Y1 since 28 Dec 2026, the radio since 2 Jan 2027; movies are not tried there yet.

<div align="center">

![Platine in Noir (top) and Blanc (bottom): main menu and Now Playing](docs/screenshots/hero.png)

<sub>Screenshots use the built-in demo library: example album titles with abstract shapes for covers.<br>On a real player the covers come from your own music files.</sub>

</div>

## What it does

- **Music**: Album Flow (a sliding row of covers), Artists, Albums, Songs, Genres, Composers, Audiobooks,
  an On-The-Go playlist (hold the centre button on a song), Search with a letter strip.
- **Now Playing**: wheel = volume, centre then wheel = scrub, play / pause / next / previous on the ring.
  Hold play / pause to turn the screen off (the first time, Android asks to allow it).
  A slow click scrubs 5 seconds; a fast, steady turn speeds up in a long track, so an audiobook of ten hours
  is crossed in under 100 clicks.
- **Picks up where you left off**: after a restart the same queue is there, on the same song, at the same place,
  paused until you press Play. A shuffled queue keeps its order, and an audiobook its place, as long as nothing else
  is played in between.
- **Menu** goes back one screen; held for half a second, it goes straight to the main menu.
- **Long lists**: a fast, steady turn of the wheel speeds up, so 2,000 songs are crossed in a few seconds,
  with the letter you are at shown large over the A-Z lists; a slow turn is always one row per click.
  A title too long for its row slides past while the row is selected, three times round, then rests.
- **Shuffle Songs**, shuffle by songs or albums, repeat one / all, volume limit.
- **Videos**: lists the movies in the player's `Movies` folder, and says which ones it cannot play and why (H.265, too
  large, a copy that was cut short...). The others play full screen from where you left them: wheel = volume, centre then
  wheel = scrub, next / previous = 30 seconds forward, 10 back. Hold the centre to choose the audio track and the
  subtitles (`.srt` files next to the movie: `Movie.srt`, `Movie.eng.srt`); the choice counts for the next movies too.
  A movie that does not open or stops moving is closed, with the reason. Not run on a Y1 yet.
- **Radio**: FM with the headphone cable as antenna: a tuner, a scan, and a station list where you hide the stations
  you don't want. The scan is not tried on a Y1 yet: see Status.
- **Extras**: stopwatch, screen lock, and *Orbit*, a small original game played with the wheel.
- **Settings**: Noir / Blanc, show or hide main-menu and music-menu rows, backlight, brightness, clicker, reset,
  and a Controls page that says what every button does, held or not.
- No clock anywhere, on purpose: setting the time on the Y1 is a chore, so it would mostly be wrong.

## Screens

<div align="center">

| | Noir | Blanc |
|:--|:-:|:-:|
| **Boot** | <img src="docs/screenshots/noir-boot.png" width="300" alt="Boot, Noir"> | <img src="docs/screenshots/blanc-boot.png" width="300" alt="Boot, Blanc"> |
| **Album Flow** | <img src="docs/screenshots/noir-album-flow.png" width="300" alt="Album Flow, Noir"> | <img src="docs/screenshots/blanc-album-flow.png" width="300" alt="Album Flow, Blanc"> |
| **Radio** | <img src="docs/screenshots/noir-radio-tuner.png" width="300" alt="Radio, Noir"> | <img src="docs/screenshots/blanc-radio-tuner.png" width="300" alt="Radio, Blanc"> |
| **Stations** | <img src="docs/screenshots/noir-stations.png" width="300" alt="Stations, Noir"> | <img src="docs/screenshots/blanc-stations.png" width="300" alt="Stations, Blanc"> |
| **Settings** | <img src="docs/screenshots/noir-settings.png" width="300" alt="Settings, Noir"> | <img src="docs/screenshots/blanc-settings.png" width="300" alt="Settings, Blanc"> |

</div>

## Run it on a PC (no player needed)

The same Java code runs on the desktop against small stand-ins for Android's drawing classes (`preview/shim`).
It only needs a JDK (no Android SDK). The scripts look for one in `..\tools\jdk17\<jdk folder>\`, then in `JAVA_HOME`,
then take the `javac` on `PATH`; with none of the three they stop and say where they looked.
Developed with JDK 17, other versions are untested.

```powershell
.\emulator.ps1      # then open http://127.0.0.1:8794/
```

A browser page shows the player with a click wheel you can drag (or use the mouse wheel / arrow keys,
Enter = centre, Esc = Menu, hold Esc = main menu, Space = play). Songs play for real: it reads the MP3s in
`%USERPROFILE%\Music\Y1-backup\Music` (or the folder in `CLASSIC_MUSIC`, or `.\emulator.ps1 -Music <folder>`).
With no MP3s it shows the demo library, which is silent. Movies come from the folder `Movies` next to the music
folder, or from `.\emulator.ps1 -Movies <folder>`, and play in the page as far as the browser can decode them,
which says nothing about the Y1.

On macOS or Linux, with a JDK 17 on the `PATH`, the same emulator starts without PowerShell. **Not tried on either yet**, only
the same commands in Git Bash on Windows:

```sh
mkdir -p .emulator
find src preview -name '*.java' ! -name MainActivity.java ! -name 'Media*.java' ! -name 'Android*.java' \
  ! -name ScreenOff.java ! -name Unplugged.java ! -name CableIn.java ! -name FMRadioNative.java > .emulator/sources.txt
javac -encoding UTF-8 -d .emulator/classes @.emulator/sources.txt
java -cp .emulator/classes app.classic.EmulatorMain . 8794 ~/Music    # the folder with your MP3s
```

```powershell
.\preview.ps1       # renders every screen in both looks to design\preview\
.\crawl.ps1         # presses every row of every menu in both looks (NavCrawl); exit code 0 = nothing broke
```

`.\crawl.ps1 -Music <folder>` takes the real library from that folder, `-Shots <folder>` also saves a picture of every screen.

## Build the APK

Windows + PowerShell, no Gradle. `build.ps1` needs a JDK (found as above) and an Android SDK holding one build-tools
version and one platform. It looks next to this folder first, which is the layout it is developed with:

```
..\tools\jdk17\<jdk folder>\          JDK 17
..\tools\android-sdk\platforms\android-34\
..\tools\android-sdk\build-tools\34.0.0\
```

Without `..\tools\android-sdk` it uses the SDK in `ANDROID_HOME`, then `ANDROID_SDK_ROOT`, with the newest build-tools
and the newest platform installed there (only 34 is tested). When something is missing it stops with one line
that names it and the places it looked in.

```powershell
.\build.ps1         # aapt2 -> javac -> d8 (--min-api 17) -> zipalign -> apksigner  =>  build\Classic.apk
```

The code still carries the working name, Classic: package `app.classic`, `Classic.apk`.
It signs with a debug key it creates on first run. `check.ps1 -Out <folder>` only compiles, for both targets (`-Only desktop` needs no SDK).

## Install on a Y1

> **Done on one Y1 so far** (28 Dec 2026, with Better-Y v1.2.1). Read all of this first.

Stock Y1 firmware has had ADB switched off [since the versions after 2.1.9][fw-302], so you cannot install an app on an
untouched player. You need a community firmware based on **3.1.x** that takes `adb install`: [Better-Y][better-y] and
[InniClassic][inniclassic] are both built on 3.1.2, and both describe updating their own app that way.

> **Never downgrade.** The [archive of the stock firmware][fw-302] warns that going back to 3.0.2 from a newer version,
> such as 3.0.7, breaks the player. Take that as a rule for every older version: do **not** use the old "ADB-2.1.9" image.
> Back up your music first.

> **Check your wheel type.** Players that shipped with software older than 2.0.0 are "Type B". Firmware made for Type A,
> [stock 3.1.2][fw-312] included, leaves their wheel dead. Better-Y has a separate file for Type B.

[fw-302]: https://github.com/y1-community/y1-stock-rom/releases/tag/3.0.2
[fw-312]: https://github.com/y1-community/y1-stock-rom/releases/tag/3.1.2
[better-y]: https://github.com/Leska1337/better-Y#install
[inniclassic]: https://github.com/FabianZettl/inniclassic

Then:

```powershell
adb install build\Classic.apk
```

and choose Platine as the home app when the player asks. The package is `app.classic`.

**To go back to the stock interface**, uninstall Platine from the PC. The player should return to its own home
screen; your music is not touched. There is no way out from Platine's own menus.

```powershell
adb uninstall app.classic
```

Platine has no Bluetooth or Wi-Fi screen yet. This should open Android's own settings on the player:

```powershell
adb shell am start -a android.settings.SETTINGS
```

Neither of these last two commands has been tried on a Y1 yet.

## How it's made

- `src/app/classic`: the app. `ClassicView` is the frame (screen stack, buttons, slide animation, title bar,
  drawing kit); each screen is a small class (`Screen`, `ListScreen`, `MenuScreen`...), wired together in `Menus.java`.
  `Theme.java` holds the two looks. `Playback` is the queue, behind a `Player` interface:
  `AndroidPlayer` (MediaPlayer) on the device, the browser's audio element in the emulator.
  `MovieFile` reads the header of a movie and judges it, before any of Android's own readers is asked to.
  `MoviePlayback` is the movie that is open, behind a `VideoPlayer` interface: `AndroidVideo` (a MediaPlayer on a thread of
  its own, with its picture on a surface behind the interface) on the device, the browser's video element in the emulator.
  `Subtitles` reads the `.srt` files, and the launcher draws them itself, each line on a black plate.
- Built for the Y1's TN panel: flat colours only, no gradients, no blur, no thin grey-on-grey.
- Android 4.2 / API 17 only. The compiler targets a newer SDK, so the dex was checked against the API level of every
  framework call it makes.
- `preview/src/app/classic/NavCrawl.java` presses every row of every menu, in both looks, with the demo library,
  a real library, an empty one and a player still reading its music, and fails on any crash or row that does nothing.
  It then plays a few paths button by button and checks the result (Clear Playlist asks first, Menu held goes home,
  a fast turn crosses a long list or a ten-hour track, a long title slides and then stops asking for redraws,
  a restart brings back the queue, the song and the place, paused, also from damaged saved data,
  each button does what the Controls page says, each setting changes something except Language, which has one choice,
  "Reading your music…" shows only while the music is read, each kind of movie that cannot be played says why,
  20,000 movie headers with a wrong byte and 20,000 subtitle texts with wrong letters all get an answer, a stand-in for
  the movie player that never opens, freezes or dies always ends on a screen that says so, and another audio track closes the movie once and
  opens it once, at the same place).
  `.\crawl.ps1` runs it.

## Status

Verified on a PC:
- the emulator: real playback of music and of converted movies, subtitles, every menu row, both looks, Menu short and held
  from the keyboard and the wheel;
- the APK builds (about 145 KB).

Verified on a real Y1 since 28 Dec 2026: it installs, stays the home screen after a restart, finds the music and plays it.
Since 2 Jan 2027 the radio too: sound in the headphones, and Previous from station to station.

**Not verified on a real Y1 yet**: playback of movies, album covers, the centre-button and Menu long presses, media buttons with
the screen off, picking up the last song after a restart, finding the movie folders, changing the audio track of a movie,
how fast the real wheel has to turn before long lists and the scrub speed up, how smoothly a long title slides, how the TN
screen renders the two looks, and how the player draws the app icon (the mark, built from flat shapes in `res/drawable/ic_launcher.xml`).

Not built: video playlists, photos, podcasts and notes, which show a polite, slightly judgemental empty screen. Subtitles
stored inside a movie file are not shown.
The radio talks to the Y1's FM chip through the library in its firmware. Its scan, its volume and pulling the headphones
out are not yet tried on the player.
Until the first scan it lists the stations of Paris, from memory; in the emulator it is a silent demo.

## History

- **12 Nov 2026**: started as "Y1 Classic", a custom launcher for the Y1, with the no-Gradle build.
- **15 Nov 2026**: plan revised after finding out that stock firmware has ADB switched off and that old images must not be flashed on newer players.
- **2-3 Dec 2026**: art direction settled on two looks, Noir and Blanc, built into the app; desktop previews and the browser emulator.
- **3 Dec 2026**: real playback in the emulator, every menu row reachable, clock removed, renamed **Platine** with its own ring logo and spinning boot.
- **9 Dec 2026**: v0.1 published. The code was split into logical commits at publication, so every commit carries that date.

What changed since v0.1 is in [CHANGELOG.md](CHANGELOG.md).

## License

[MIT](LICENSE) © 2026 Ammar Ouhmoudou.

<div align="center">
<br>
<picture><source media="(prefers-color-scheme: dark)" srcset="docs/brand/mark-noir.svg"><img src="docs/brand/mark-blanc.svg" width="28" alt=""></picture>
<br>
<sub>Not affiliated with Innioasis or with any other brand. Album titles in the demo library are only example data.</sub>
</div>
