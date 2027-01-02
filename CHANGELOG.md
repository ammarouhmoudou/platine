# Changelog

What changed in Platine, newest first. The README says what the launcher does and how to build it.

## Unreleased (0.2)

On `main`, not released yet. **Nearly everything in this section is verified on a PC only**: compiled for both
targets, pressed row by row by the crawler on the desktop build, and looked at in Noir and Blanc. The crawler calls
the shared code directly: it does not go through the emulator's browser page, and what is new on that page is marked
below. Platine first ran on a real Y1 on 28 Dec 2026 (menus, music index, home screen, restart); what was tried
there says so, and the other parts that depend on the player itself are marked below too.
The app still reports version 0.1.

### Added

- **The radio drives the Y1's FM chip.** It was a drawing: a typed-in list of Paris stations and no sound. The centre on
  a station now plays it, and so does opening the tuner. The wheel tunes; after a press of the centre it sets the
  volume. Next and Previous go to the next station, also from other screens and until a song is played. Scan listens
  through the band and puts what it heard in place of the Paris list. The headphones have to be in: their cable is the
  antenna. On a player without the chip, and in the emulator, the radio stays a silent demo and says so.
  *The crawler plays all of this against a stand-in. The part that talks to the chip (`AndroidTuner`) follows what the
  player's own radio does. Heard on a Y1 on 2 Jan 2027, once the app also asked for `MODIFY_AUDIO_SETTINGS`: without it
  the chip runs, but its sound is not led to the headphones. The scan is not tried there yet.*
- **Videos lists the movies on the player.** Movies and Music Videos show what is in the folders `Movies`, `Videos`,
  `Films` or `Music Videos` (any case, up to four folders deep, 500 files at most), A-Z, with a title made from the
  file name (and the folder, where two have the same one) and the length. A movie that cannot be played is marked
  "Cannot play", and the centre button says why: H.265 or another codec, 10-bit colour, a picture that is too large,
  protected, damaged or cut short, or a kind of file other than MP4 and MKV. Which movies pass is a judgement from the
  file's header, not something a Y1 has confirmed. *The header reader was compared with ffprobe on made files and five
  real movies, and the crawler reads cut and damaged ones. Finding the folders on the Y1's own storage is compiled,
  not run on a Y1.*
- **Movies play.** Centre on a movie plays it full screen, from where it was left; held, it forgets that place. Wheel
  = volume, centre then wheel = scrub (the movie jumps once, when the wheel rests), Next = 30 seconds forward,
  Previous = 10 back, Menu = back to the list. The music pauses first, and Play goes on with it afterwards. A movie
  keeps the screen on while it plays, and pauses when the screen goes off. One that may not play asks first. One that
  does not open within 15 seconds, stands still for 10, is refused or takes the system's media process down is closed,
  with the reason; it is not tried again by itself, and one that did not open in time or took the media process down
  asks the next time. New music that arrives during a movie shows up when you are back on the main menu. *The crawler
  plays all of this against a stand-in that answers what it is told. The player itself (`AndroidVideo`) is compiled,
  not run on a Y1: whether movies play there, how smoothly, and what a bad file does to it is not known. The emulator
  plays movies in its page too. Tried in a browser on 25 Dec with converted movies: play, pause, volume, scrub, 30
  seconds forward and 10 back, the kept place, the end, a refused file, and the music before and after.*
- **Audio track and subtitles.** Centre held on a movie that is open pauses it and lists its audio tracks and the
  `.srt` files next to it (`Movie.srt`, `Movie.eng.srt`, `Movie.fre.forced.srt`). Subtitles change at once; for
  another audio track the movie is closed and opened again at the same place. The choice counts for the next movies
  too, by language, until Reset Settings. Subtitles are white, each line on a black plate, and the picture moves up to
  make room. If the track cannot be changed, a note says so and the movie goes on with the first one. *The crawler
  reads whole, odd and damaged subtitle files and changes tracks on a stand-in. Changing the track through Android's
  MediaPlayer is compiled, not run on a Y1, and its video chip may refuse it. Tried in a browser on 25 Dec: the list, and
  subtitles in English and French. The other audio track was not heard there: that browser has no list of audio
  tracks, so it plays the first one and says so.*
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
- **A start screen for the player itself.** `design/start-screen` draws the mark for the pictures the Y1 shows before
  Platine starts, and puts them into the two firmware files that hold them: the button first, then the ring draws itself.
  It is not part of the APK, and no firmware file is in the repository. *On a real Y1 since 28 Dec, with Better-Y v1.2.1.*
- **"Reading your music…"** While the player reads its music for the first time after starting, the music
  screens say so, instead of listing the demo albums or claiming that the player is empty. An empty player and a
  player that is still reading no longer look the same. *The reading itself only happens on the Y1 (the media
  index), so how long this stays up there is not checked; in the emulator the state is reached by the crawler only.*
- **Picks up where you left off.** After a restart the same queue is loaded, on the same song, at the same place, and
  paused: nothing sounds until Play is pressed. A shuffled queue keeps its order, so "n OF m" and the songs still to
  come are the same. An audiobook that was loaded is back at its place too; playing something else in between still
  loses it. The place is saved on a pause, on a new song, when the screen goes off and every 30 seconds while playing,
  so a battery that dies loses the last half minute at most, a scrub made in it included. Songs whose files are gone
  leave the queue; if the one that was loaded is gone, nothing is loaded, and it is back when the file is. While the
  player is still indexing its music, the queue fills up as songs are found, until Play is pressed. Reset Settings
  does not touch what is playing, and demo songs are never kept. *The crawler restarts the shared code in the middle
  of songs, with shuffle on, with files missing, with a library that arrives in parts and with damaged saved data, and
  counts the writes. Tried in a browser on 24 Dec with the emulator's Restart button, and by stopping the emulator
  and starting it again. The Y1's side, its player opening the song at the saved place and the file the queue is kept
  in, is only compiled.*

### Fixed

- **Platine stays after the cable is pulled out.** The Y1's own app opens its menu at that moment, and the player has no
  Home button to get back from it. Platine now comes to the front again about a second later, when it is the home
  screen. Seen on a Y1 on 2 Jan 2027.
- **Platine comes back from the USB storage screen with the cable still in.** In Better-Y that screen lies on top of the
  Y1's own menu, so pressing Menu there left you in that menu. Platine now comes to the front within about a second,
  when it is the home screen, and not while the computer has the storage. It asks for one more permission, `GET_TASKS`,
  to see which screen is open, and looks only while the cable is in. *The crawler checks when it comes back; the rest
  is compiled, not run on a Y1.*
- **The README's commands for macOS and Linux compile again.** They had missed the files that only the player can use,
  added since 28 Dec.
- **Screen Lock stays locked when the music is read again.** A change in the player's music index used to send
  the player back to the main menu, unlocked, and during start-up it made the boot mark start its spin over.
  The lock and the boot mark now stay as they are, on top of the new main menu. Any other screen still goes back
  to the main menu; a game that is cut short this way is lost, but a best score made in it is kept. *The index
  only changes on the Y1 (new music copied over, the scanner finishing), so this has not been seen on a player;
  in the emulator the state is reached by the crawler only.*

- **Screen Lock also ignores Stop and the volume keys** of a headset or a remote. They still paused the music and
  changed its level, while Play, Next and Previous were ignored. Unlocked, they work from every screen, and they now
  bring the backlight back, as the other buttons do.
  *The crawler checks this on the shared code; the keys themselves only exist on the Y1's side, which is compiled, not run.*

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
  next song, and stopped after three bad files in a row, but nothing on the screen said why. When there is no next
  song (an audiobook, the end of the queue, Repeat One) it now stays loaded at its place, stopped, and Play tries it
  again; it used to go back to 0:00 or to the top of the queue.
  *The crawler checks this with the emulator's player; the Y1's own player follows the same rule but is only compiled.*

### Changed

- **Long artist, album and genre names use the whole title bar.** They were cut at 320 pixels to make room for a clock
  that is gone; they now run up to the play mark or the battery.
- **The screen turns off.** Backlight was Always On on a fresh player, so the screen never went off, and the Y1 has no
  power key. It is now 30 Seconds, after which the player puts the screen out. Holding play / pause turns it off at
  once: the first time, Android's own page asks to allow it. While that is allowed, Android refuses to uninstall
  Platine: switch it off first in the system settings, Security.
  The wheel alone does not reach the buttons of that page; `adb shell input keyevent 20` moves onto them, then the
  wheel and the centre work. *Run on a Y1 on 28 Dec: off after 30 seconds, off at once when held, and the centre
  button or Menu wakes it.*
- **Platine finds the music on a real Y1.** The player's firmware never indexes the card by itself, so Platine looks for
  the songs and gives them to Android's scanner, also when a file is new, changed or gone. It asks for the permission
  to write to the storage again: it writes nothing there, but this firmware lets no app read the card without it.
  *Run on a Y1 on 28 Dec: 93 songs found in about 10 seconds. A song taken off the card is not tried there yet.*
  One song of 94 was missing there, the one with an emoji in its file name. The likely reason is that this Android cannot
  open a file by such a name. Platine now writes the songs it cannot open that way to the system log; to get one back,
  rename the file. *The crawler checks it on a made-up file, the reason is not confirmed on a Y1.*
- **The Legal screen names the MIT License.** It said "All rights reserved", which the LICENSE file contradicts.
- **Scrubbing speeds up in long tracks.** On Now Playing, centre then wheel still moves 5 seconds per slow click, and
  now a fast, steady turn doubles that step, up to the whole track in about 48 clicks (12.5 minutes a click in a
  ten-hour audiobook, which takes under 100 clicks with the run-up). A slow click or a change of direction is
  5 seconds again at once. In such a track a fast turn stops 30 seconds before the end, so that it cannot run out of an
  audiobook; slow clicks go on from there. A track of 4 minutes or less, or one whose length is not known yet, stays
  at 5 seconds per click. *What counts as "fast" is the same 80 ms as in the long lists, a guess until the real wheel has been
  timed.*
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

- GitHub is set up to run `check.ps1` and `crawl.ps1` on every pull request and on every push to `main`
  (`.github/workflows/checks.yml`), with the demo library and no music folder.
- The scripts find the JDK in `..\tools\jdk17`, then `JAVA_HOME`, then the `javac` on `PATH`, and the Android SDK
  in `..\tools\android-sdk`, then `ANDROID_HOME`, then `ANDROID_SDK_ROOT`. A missing tool stops the script with one
  line that says where it looked.
- `-Music` takes a folder that ends in a backslash (`.\crawl.ps1 -Music 'D:\My Music\'`): with a space in the
  path it used to reach Java broken, and the demo library was shown without a word. A `-Music` that is not a
  folder now stops `crawl.ps1` and `emulator.ps1` with "Music folder not found" before anything is compiled.
  `-Shots` takes a trailing backslash too.
- Starting `emulator.ps1` on a port that is already in use stops with one line that names the port, before anything
  is deleted. It used to empty the folders of the emulator that was running there, then end in a Java error.
- One notch of a mouse wheel moves one row in the emulator; it used to move two or three. A touchpad scrolls as before.
  *Checked by running the page's wheel code outside a browser; not tried with a mouse in one.*
- The emulator and the pictures draw Japanese, Chinese, Korean and emoji titles instead of boxes, with fonts of the PC.
  This says nothing about which letters the Y1's own fonts have.
- The README has the commands that start the emulator on macOS or Linux. Tried in Git Bash on Windows only.
- The README links the sources of its firmware warnings, and warns about "Type B" players, whose wheel stops working
  with firmware made for Type A. The rule is now never to go back to an older version, whenever the player was made:
  no public source was found for the date of March 2026 it gave before. *Read from the release notes, not tried on a Y1.*
- When the app crashes in the emulator, the page says so with the cause and the line of code, until a button works
  again. It used to say nothing, or that the server had stopped. A crash in one of the app's timers is shown too,
  and now makes `crawl.ps1` fail. Tried in a browser on 24 Dec, with a crash put in on purpose.
- `crawl.ps1` compiles the desktop code and runs the crawler (NavCrawl), which now also plays chosen paths button
  by button and checks the result: the changes above, what the Controls page says, and that each setting left in
  Settings changes something, except Language, which has one choice. It can also let time pass by itself: a song that
  ends, with each Repeat setting, Radio's Scan, and the boot mark, whose spin now runs on the app's own clock instead
  of the date.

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
