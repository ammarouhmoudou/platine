package app.classic;

import android.graphics.Canvas;
import android.graphics.Paint;

/**
 * Every menu of the launcher and where each row leads. This is the one place a label meets its screen.
 * The main menu and the Music menu leave out the rows listed in prefs mainmenu.hidden / musicmenu.hidden.
 */
final class Menus {
    private Menus() { }

    /** All rows, in order (Settings > Main Menu / Music Menu show these as checklists). */
    static final String[] MAIN = {"Music", "Videos", "Photos", "Podcasts", "Radio", "Extras", "Settings", "Shuffle Songs", "Now Playing"};
    static final String[] MUSIC = {"Album Flow", "Playlists", "Artists", "Albums", "Songs", "Genres", "Composers", "Audiobooks", "Search"};

    static Screen main(ClassicView v) { return new Main(v); }
    static Screen music(ClassicView v) { return new Music(v); }

    static Screen radio(ClassicView v) { return new RadioMenu(v); }

    /**
     * Radio. "Show All Stations" is there only while some are hidden (a hold on a Stations row hides one for good),
     * so the menu is rebuilt each time it comes back on top. Without a tuner the footer says that all of it is a demo.
     */
    private static final class RadioMenu extends MenuScreen {
        RadioMenu(ClassicView v) {
            super(v, "Radio", false, FOOT);
            build();
        }

        private void build() {
            String keep = selected();
            items.clear();
            items.add(Item.opens("Tuner", () -> new TunerScreen(v)));
            items.add(Item.opens("Stations", () -> new StationsScreen(v)));
            items.add(Item.opens("Scan", () -> new ScanScreen(v)));
            if (v.radio().hiddenCount() > 0) {
                items.add(Item.does("Show All Stations", () -> {
                    v.radio().showAll();
                    v.toast("All stations shown");
                    build();
                }).value(() -> v.radio().hiddenCount() + " hidden"));
            }
            for (int i = 0; i < items.size(); i++) if (items.get(i).label.equals(keep)) sel = i;
            scroll();                                 // also brings sel back inside when the last row went away
        }

        void onShow() { build(); }

        void draw(Canvas c) {
            super.draw(c);
            if (!v.radio().real()) footer(c, "Demo stations: no tuner here", null);
            else if (!v.radio().scanned()) footer(c, "Scan finds the stations where you are", null);
        }
    }

    // Video playlists, photos and podcasts are not built. The headlines joke on purpose; the line under
    // each one still says plainly that the thing is not built.
    static Screen videos(final ClassicView v) {
        return new MenuScreen(v, "Videos", false,
                Item.opens("Movies", () -> new MoviesScreen(v, "Movies", false)),
                Item.opens("Music Videos", () -> new MoviesScreen(v, "Music Videos", true)),
                Item.opens("Video Playlists", () -> new EmptyScreen(v, "Video Playlists", "A playlist of nothing", "Video playlists are not built")));
    }

    static Screen photos(final ClassicView v) {
        return new MenuScreen(v, "Photos", false,
                Item.opens("All Photos", () -> new EmptyScreen(v, "All Photos", "Why photos, dude?", "It's a music player\nPhotos are not built")));
    }

    static Screen podcasts(ClassicView v) {
        return new EmptyScreen(v, "Podcasts", "Nobody's talking yet", "Podcasts are not built\nEpisodes will go in the Podcasts folder");
    }

    static Screen extras(final ClassicView v) {
        return new MenuScreen(v, "Extras", false,
                Item.opens("Games", () -> new GamesScreen(v)),
                Item.opens("Notes", () -> new NotesScreen(v)),
                Item.opens("Screen Lock", () -> new ScreenLockScreen(v)),
                Item.opens("Stopwatch", () -> new StopwatchScreen(v)));
    }

    /** One row of the main menu or the Music menu, by its label. */
    static Item item(final ClassicView v, String label) {
        switch (label) {
            // main menu
            case "Music": return Item.opens(label, () -> music(v));
            case "Videos": return Item.opens(label, () -> videos(v));
            case "Photos": return Item.opens(label, () -> photos(v));
            case "Podcasts": return Item.opens(label, () -> podcasts(v));
            case "Radio": return Item.opens(label, () -> radio(v));
            case "Extras": return Item.opens(label, () -> extras(v));
            case "Settings": return Item.opens(label, () -> new SettingsScreen(v));
            case "Shuffle Songs": return Item.opens(label, () -> { v.playback().shuffleAll(); return new NowPlayingScreen(v); });
            case "Now Playing": return Item.opens(label, () -> new NowPlayingScreen(v));
            // Music
            case "Album Flow": return Item.opens(label, () -> new AlbumFlowScreen(v));
            case "Playlists": return Item.opens(label, () -> new PlaylistsScreen(v));
            case "Artists": return Item.opens(label, () -> new ArtistsScreen(v));
            case "Albums": return Item.opens(label, () -> new AlbumsScreen(v));
            case "Songs": return Item.opens(label, () -> new SongsScreen(v));
            case "Genres": return Item.opens(label, () -> new GenresScreen(v));
            case "Composers": return Item.opens(label, () -> new ComposersScreen(v));
            case "Audiobooks": return Item.opens(label, () -> new AudiobooksScreen(v));
            case "Search": return Item.opens(label, () -> new SearchScreen(v));
            default: return Item.opens(label, null);
        }
    }

    /** Is `label` in the comma list saved under `key`? Settings can never be hidden. */
    static boolean hidden(ClassicView v, String key, String label) {
        if (label.equals("Settings")) return false;
        for (String h : v.pref(key).split(",")) if (h.trim().equals(label)) return true;
        return false;
    }

    /** A split menu whose rows can be hidden in Settings: rebuilt every time it comes back on top. */
    private abstract static class Filtered extends MenuScreen {
        private final String key;
        private final String[] labels;

        Filtered(ClassicView v, String title, String key, String[] labels) {
            super(v, title, true);
            this.key = key; this.labels = labels;
            build();
        }

        private void build() {
            String keep = selected();
            items.clear();
            for (String l : labels) if (!hidden(v, key, l)) items.add(item(v, l));
            for (int i = 0; i < items.size(); i++) if (items.get(i).label.equals(keep)) sel = i;
            scroll();
        }

        void onShow() { build(); }
    }

    /** Main menu: the right pane previews the highlighted row (chosen over "album art, always" on 3 Dec 2026). */
    private static final class Main extends Filtered {
        Main(ClassicView v) { super(v, "Platine", "mainmenu.hidden", MAIN); }

        void pane(Canvas c) {
            Theme th = th();
            float x = Theme.SPLIT_X, top = Theme.TITLE_H;
            String item = selected();
            Library lib = v.lib();
            if (item.equals("Music")) {
                if (v.reading()) v.paneCard(c, "MUSIC", null, 0, MusicScreens.READING);
                else if (v.emptyLibrary || lib.albums.isEmpty()) v.paneCard(c, "MUSIC", "0", 64, "songs. Tragic.");
                else v.cover(c, v.currentAlbum(), x - 45, top, 330);
            } else if (item.equals("Now Playing")) {
                Library.Song song = v.playback().current();
                if (song == null) { v.paneCard(c, "NOW PLAYING", "0:00", 64, "Nothing. Pick a song"); return; }
                float sz = 168, cy = top + (ClassicView.REF_H - top) / 2, y0 = cy - (sz + 14 + 24 + 2 + 19) / 2, cx = x + 120;
                v.cover(c, song.album, cx - sz / 2, y0, sz);
                Paint p = v.type(Theme.STRONG, 18, th.fg);
                String t = ClassicView.ellipsize(song.title, p, 216);
                c.drawText(t, cx - p.measureText(t) / 2, ClassicView.mid(p, y0 + sz + 14, 24), p);
                p = v.type(Theme.REGULAR, Theme.T_SMALL, th.dim);
                t = ClassicView.ellipsize(song.artist, p, 216);
                c.drawText(t, cx - p.measureText(t) / 2, ClassicView.mid(p, y0 + sz + 40, 19), p);
            } else if (item.equals("Radio")) {
                String n = v.radio().stationAt(v.radio().tuned());
                v.paneCard(c, "TUNED", Radio.freq(v.radio().tuned()), 64, n == null ? "" : n);
            } else if (item.equals("Settings")) {
                v.paneCard(c, "THEME", th.name, 48, "Centre, then Theme");
            } else if (item.equals("Extras")) {
                // no clock on this player (on purpose): the game's best score instead
                int best = v.intPref(OrbitGame.BEST, 0);
                v.paneCard(c, "ORBIT", String.valueOf(best), 64, best > 0 ? "best score" : "no score yet. Go play");
            } else if (item.equals("Shuffle Songs")) {
                // the songs Shuffle will really play (the demo lists fewer than its albums claim)
                int n = v.emptyLibrary ? 0 : lib.allSongs().size();
                if (v.reading()) v.paneCard(c, "SHUFFLE", null, 0, MusicScreens.READING);
                else v.paneCard(c, "SHUFFLE", String.valueOf(n), 64, n == 1 ? "song" : "songs, pure chaos");
            } else if (item.equals("Videos")) {
                int state = v.movies().state(), n = v.movies().all().size(), clips = 0;
                for (Movie m : v.movies().all()) if (m.clip) clips++;
                if (state == Movies.NO_STORAGE) v.paneCard(c, "VIDEOS", null, 0, MoviesScreen.NO_STORAGE);
                else if (state != Movies.READY) v.paneCard(c, "VIDEOS", null, 0, MoviesScreen.READING);
                else v.paneCard(c, "VIDEOS", String.valueOf(n), 64, n == 0 ? "it's a music player"
                            : clips == 0 ? (n == 1 ? "movie" : "movies") : (n == 1 ? "video" : "videos"));
            } else if (item.equals("Photos")) {
                v.paneCard(c, "PHOTOS", "0", 64, "why photos, dude?");
            } else if (item.equals("Podcasts")) {
                v.paneCard(c, "PODCASTS", "0", 64, "nobody's talking");
            }
        }
    }

    /** Music: the pane is the art of the album that is playing, else of the first album. */
    private static final class Music extends Filtered {
        Music(ClassicView v) { super(v, "Music", "musicmenu.hidden", MUSIC); }

        void empty(Canvas c) {
            Paint p = v.type(Theme.REGULAR, Theme.T_SMALL, th().dim);
            c.drawText("Every row is hidden", Theme.PAD_L, ClassicView.mid(p, Theme.TITLE_H, Theme.ROW_H), p);
        }

        void pane(Canvas c) {
            if (!v.emptyLibrary && !v.lib().albums.isEmpty()) v.cover(c, v.currentAlbum(), Theme.SPLIT_X - 45, Theme.TITLE_H, 330);
        }
    }
}
