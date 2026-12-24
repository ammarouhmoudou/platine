# Changelog

What changed in Platine, newest first. The README says what the launcher does and how to build it.

## Unreleased (0.2)

On `main`, not released yet. **Everything in this section is verified on a PC only**: compiled for both
targets, pressed row by row by the crawler on the desktop build, and looked at in Noir and Blanc. The crawler calls
the shared code directly: it does not go through the emulator's browser page, and what is new on that page is marked
below. None of it has run on a real Y1 yet, and the parts that depend on the player itself are marked below too.
The app still reports version 0.1.

### Added

- **Menu held goes home.** Holding Menu for half a second goes straight to the main menu from anywhere; the music
  keeps playing. A short press is still one screen back. Screen Lock stays locked, and the result list of Search
  goes back to its letters first. *On the Y1 this depends on the Menu button reporting a long press: not checked.*
  The emulator page follows: Esc, Backspace or the ring's MENU zone held for half a second, and a short press now
  goes back when it is released. Tried in a browser on 13 Dec: short and held Esc and Backspace, a tap and a hold on
  the MENU zone, and a turn of the wheel that starts on MENU (it scrolls, it does not go back).
- **Faster wheel in long lists.** In a list of 48 rows or more, a fast, steady turn moves several rows per click,
  up to the whole list in about 48 clicks. A slow click or a change of direction is one row again at once.
  Short menus, the volume, the tuner and Search keep one step per click. *The 80 ms that count as "fast" are a
  guess until the real wheel has been timed.*
- **The letter over A-Z lists.** While the wheel is sped up in Songs, Artists, Genres, Composers or Albums, the
  first letter of the selected row shows large in a flat square, and goes 0.7 s after the last fast click.
- **Long titles slide.** A selected row whose title is cut rests for 1.2 s, then slides left and comes round,
  three times, then rests. Rows that fit, and rows that are not selected, do not move. *How smooth it is on the
  Y1's screen is not checked.*
- **Controls page.** Settings > Controls says what every button does, pressed or held.
- **"Reading your music…"** While the player reads its music for the first time after starting, the music
  screens say so, instead of listing the demo albums or claiming that the player is empty. An empty player and a
  player that is still reading no longer look the same. *The reading itself only happens on the Y1 (the media
  index), so how long this stays up there is not checked; in the emulator the state is reached by the crawler only.*

### Fixed

- **Screen Lock stays locked when the music is read again.** A change in the player's music index used to send
  the player back to the main menu, unlocked, and during start-up it made the boot mark start its spin over.
  The lock and the boot mark now stay as they are, on top of the new main menu. Any other screen still goes back
  to the main menu; a game that is cut short this way is lost, but a best score made in it is kept. *The index
  only changes on the Y1 (new music copied over, the scanner finishing), so this has not been seen on a player;
  in the emulator the state is reached by the crawler only.*

- **No demo albums while the player starts.** A home screen starts before the storage is mounted, and an index that
  could not be opened yet counted as "no music", so the demo library could show first. "Reading your music…" now
  stays up and the index is asked again every 3 seconds, and as soon as the storage is mounted, for 2 minutes at
  most. A player whose storage is missing or unreadable gets the demo at once, as before.
  *This is device-only code: it is compiled, but nothing on a PC can run it.*

- **Accented names sit with their base letter.** In Songs, Artists, Albums, Genres and Composers, "Étoile" now
  comes among the E's and "Ça ira" among the C's; they used to land after Z. The large letter over a fast turn
  follows: it shows E for "Éclair". Names that differ only by an accent keep one fixed order.
  *Checked by the crawler and with the MP3 reader of the emulator; the Y1's own music index is not checked.*

- **Holding an album in the results of Search adds it to On-The-Go**, all its songs, as it does in the album lists;
  it used to do nothing. When the bottom result is the one selected, the toast now shows over the title bar there
  too, instead of over that result. Holding an artist still does nothing, as in Artists.

- **A song that cannot be played is named in a toast**, "Cannot play" and its title. The queue already went on to the
  next song, and stopped after three bad files in a row, but nothing on the screen said why.
  *The crawler checks this with the emulator's player; the Y1's own player follows the same rule but is only compiled.*

### Changed

- **Clear Playlist asks first.** Clearing On-The-Go opens a question with Cancel highlighted; only the
  "Clear Playlist" row empties the list.
- **Toasts stay 2 seconds** instead of 1.2, so a line such as "Added to On-The-Go" can be read. When the selected
  row is the bottom one of a full list, the toast shows over the title bar instead of over that row.
- **The empty On-The-Go screen** also says that holding the centre on an album in a list adds the whole album.
- **EQ and Sound Check are no longer in Settings.** They only saved a value that nothing applied to the sound.
  The rows are switched off by one constant (`SHOW_UNWIRED_SOUND_ROWS` in `SettingsScreens.java`) and come back
  when a player applies them. No other setting was removed.
- **The app icon is the Platine mark**: the ring, its notch and the centre dot in cream on black, in place of the
  grey square that stood in for it. It is built from flat shapes that Android 4.2 can draw. *Only the resource
  compile and a drawing of the same shapes on a PC are checked: the icon has not been seen on a Y1.*

### Tooling

- The scripts find the JDK in `..\tools\jdk17`, then `JAVA_HOME`, then the `javac` on `PATH`, and the Android SDK
  in `..\tools\android-sdk`, then `ANDROID_HOME`, then `ANDROID_SDK_ROOT`. A missing tool stops the script with one
  line that says where it looked.
- `-Music` takes a folder that ends in a backslash (`.\crawl.ps1 -Music 'D:\My Music\'`): with a space in the
  path it used to reach Java broken, and the demo library was shown without a word. A `-Music` that is not a
  folder now stops `crawl.ps1` and `emulator.ps1` with "Music folder not found" before anything is compiled.
  `-Shots` takes a trailing backslash too.
- Starting `emulator.ps1` on a port that is already in use stops with one line that names the port, before anything
  is deleted. It used to empty the folders of the emulator that was running there, then end in a Java error.
- When the app crashes in the emulator, the page says so with the cause and the line of code, until a button works
  again. It used to say nothing, or that the server had stopped. A crash in one of the app's timers is shown too,
  and now makes `crawl.ps1` fail. *The page's script is checked against a stand-in server, not yet in a browser.*
- `crawl.ps1` compiles the desktop code and runs the crawler (NavCrawl), which now also plays chosen paths button
  by button and checks the result: the changes above, what the Controls page says, and that each setting left in
  Settings changes something, except Language, which has one choice.

## 0.1 - 9 Dec 2026

First published version. Verified in the desktop emulator, not tested on a real Y1.

- **12 Nov 2026**: started as "Y1 Classic", a custom launcher for the Y1, with the no-Gradle build.
- **15 Nov 2026**: plan revised after finding out that stock firmware has ADB switched off and that old images
  must not be flashed on newer players.
- **2-3 Dec 2026**: art direction settled on two looks, Noir and Blanc, built into the app; desktop previews and
  the browser emulator.
- **3 Dec 2026**: real playback in the emulator, every menu row reachable, clock removed, renamed **Platine** with
  its own ring logo and spinning boot.
- **9 Dec 2026**: v0.1 published. The code was split into logical commits at publication, so every commit carries
  that date.
