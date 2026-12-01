# Marquee for Android TV

A Netflix-style app for **your own** movies and series, made for the TV remote. Point it at a **USB drive**, the **TV's own storage**, or a **network folder on your NAS**. It sorts everything into Movies and Series and downloads posters, summaries, ratings and cast. For series, it lists every episode and marks the ones you don't have as **Missing**.

![Home](docs/home.jpg)
![Series page](docs/series-detail.jpg)
![Episodes with a missing one](docs/series-episodes.jpg)

*(Screenshots made with placeholder artwork. Your library shows the real posters.)*

## What it does

- **Sorts files automatically.** It understands names like `The.Matrix.1999.1080p.BluRay.x264-GRP.mkv`, `Breaking.Bad.S01E02.mkv`, `2x05`, `Season 1/Episode 4.mp4`, double episodes (`S03E09E10`), multi-part movies (`CD1`/`CD2`), and skips samples and extras.
- **Online info:** posters, backdrops, summary, genres, rating, cast, and episode titles and pictures.
  - Series work right away through **TVmaze** (free, no account).
  - Movies need a free **TMDB** key (see below).
- **Missing episodes:** each series shows which episodes are on your drive, which are **Missing** (already aired), and which are **not aired yet**. The Series page has a "Missing episodes" filter, and Home has a "Series with missing episodes" row.
- **Plays almost everything:** MKV, MP4, AVI, TS… with Android's video player (Media3). Sound the TV can't decode itself (DTS, TrueHD…) is decoded by a built-in **FFmpeg**. It also supports subtitles (`.srt`/`.ass`/`.vtt` next to the file, or inside the MKV), choosing the audio language, resuming where you stopped, and an automatic **next episode**.
- **Fix match:** if a title was recognised wrongly, search for the right one and select it.
- If the NAS is switched off or the USB drive is unplugged, your library and watch history stay. They come back when the folder is reachable again.

## Install on your TV

You need the file **`Marquee-TV.apk`**.

**Easiest: with a USB stick**
1. Copy `Marquee-TV.apk` to a USB stick and plug it into the TV.
2. On the TV, install a file manager from the Play Store, for example **"File Commander"** or **"X-plore"**.
3. Open the USB stick in the file manager and select the APK.
4. The first time, Android asks you to allow installing apps from this file manager: allow it, then go back and select the APK again.

**Without a USB stick: with the "Downloader" app**
1. Install **Downloader** (by AFTVnews) from the Play Store.
2. Put the APK somewhere you can download it from (Google Drive link, your NAS's web server…) and type the address into Downloader.

**From a computer (adb)**
```
adb connect <TV's IP address>
adb install Marquee-TV.apk
```

After installing, **Marquee** appears in the TV's app list. To add it to the home screen: long-press it and choose "Add to favourites".

## First setup (with the remote)

1. Open Marquee. The first time, it opens on **Settings**.
2. **USB drive or TV storage:** choose **+ USB drive or TV storage** and allow access to videos.
   - Pick the drive, open the folder (for example `Movies`), choose what it contains (**Movies**, **Series** or **Mixed**), then **Use this folder**.
3. **NAS:** choose **+ Network folder (NAS)**.
   - Type the NAS address (like `192.168.1.20`), the shared folder name (like `video`), and your NAS user name and password, then press **Connect**.
   - Then pick the folder inside the share (for example `Series`), choose its type, and **Use this folder**.
4. **Movie posters:** on your phone or computer, create a free account at [themoviedb.org](https://www.themoviedb.org/signup), go to *Settings → API*, request a key (Personal use), and copy the **API Key**.
   - Type it into Marquee's settings and press **Save & test**.
   - Tip: the **Google TV app** on your phone has a keyboard for the TV, which is much easier for long keys.

Scanning starts automatically. Posters appear within a minute or two.

### Recommended folder layout for series

```
Series/
  Breaking Bad/
    Season 1/
      Breaking.Bad.S01E01.mkv
      Breaking.Bad.S01E02.mkv
    Season 2/
```

Other layouts work too (`Show/S01/1x02.mkv`, `Show.S01E02.mkv` loose in a folder, `Show/Season 1/02 - Title.mkv`).

## Using it with the remote

- **Home:** the big title at the top follows the poster you're on. Press **Up** to reach the tabs (Home, Movies, Series, Search, Settings).
- **Title page:** Play / Resume, *Mark watched*, *Fix match*, *Refresh info*. On a series, pick the season, then an episode. **Long-press OK** on an episode to mark it watched or not watched.
- **Player:**
  - **OK** shows the controls.
  - **Left/Right** jump 10 seconds.
  - The **CC** button chooses subtitles, and the **⚙** button chooses the audio track.
  - **Back** leaves the player.
  - When the next episode is offered: **OK** plays it now, and **Back** lets you keep watching.

## Good to know

- **Subtitle files on a USB drive:** to use `.srt` files stored next to your videos, allow "All files access" (*Settings → Subtitle files* in Marquee). Subtitles inside MKV files, and `.srt` files on your NAS, work without it.
- **NAS password:** it's stored inside the app's private storage on the TV. Use a NAS account that can only read your video folders.
- **Some TVs** can't decode certain video formats in hardware (for example 10-bit H.264, or 4K HEVC on older models). In that case Marquee shows a message. Sound is never a problem thanks to FFmpeg.
- **Updating:** install a newer APK over the old one; your library and settings are kept. If Android says the app "conflicts with an existing package", the new APK was built with a different signing key: uninstall Marquee first, then install the new one. Your folders need to be added again.

## For developers

- Module `:tv` in this repository (Kotlin, Jetpack Compose for TV, Media3, smbj, Coil).
- `./gradlew :tv:assembleRelease` builds `tv/build/outputs/apk/release/tv-release.apk`.
- `./gradlew :tv:testDebugUnitTest` runs the tests:
  - file-name parsing and missing-episode logic;
  - TMDB/TVmaze clients against a fake server;
  - screens rendered with Robolectric (add `-Proborazzi.test.record=true` to save screenshots to `tv/build/outputs/roborazzi/`);
  - optional tests against a real SMB server (set `SMB_TEST_HOST`, `SMB_TEST_SHARE`, `SMB_TEST_USER`, `SMB_TEST_PASSWORD`, `SMB_TEST_LOCAL_DIR`).

Code layout:
- `core/`: models, file-name parser, library logic (pure Kotlin)
- `metadata/`: TMDB and TVmaze
- `sources/`: USB/TV storage, SMB network shares, and the SMB data source for the player
- `data/Repository.kt`: settings, library, watch progress, scanning
- `ui/`: screens
- `player/`: the player
