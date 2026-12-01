# Marquee: a Netflix-style home for your own movies and series

Marquee reads the folders where you keep your video files. It sorts them into **Movies** and **Series**, downloads posters, summaries, ratings and cast from the internet, and plays them in your browser. For series, it lists **every episode** and marks the ones you don't have as **Missing**.

![Home screen](docs/home.png)
![Series page with a missing episode](docs/episodes.png)

*(Screenshots taken with test videos and placeholder artwork. Your library shows the real posters.)*

## What it does

- **Sorts your files automatically.** It understands messy names like `The.Matrix.1999.1080p.BluRay.x264-GRP.mkv`, `Breaking.Bad.S01E02.mkv`, `2x05`, `Season 1/Episode 4.mp4`, double episodes (`S03E09E10`), multi-part movies (`CD1`/`CD2`), and skips samples and extras.
- **Online info:** posters, backdrops, summary, genres, rating, runtime, cast, and episode titles and pictures.
  - Series work right away through **TVmaze** (free, no account).
  - Movies need a free **TMDB** key (see below). It also gives nicer artwork for series.
- **Missing episodes:** each series shows which episodes you have, which are **Missing** (already aired, not on your disk), and which are **not aired yet**. A "Series with missing episodes" row and a filter help you find gaps.
- **Plays everything in the browser:** resume where you stopped, "Continue Watching", next-episode countdown, keyboard shortcuts, `.srt`/`.vtt`/`.ass` subtitles next to the file, plus subtitles and audio tracks inside MKV files.
- **Plays the "difficult" files too.** If the browser can't play a file (AVI, MKV with DTS/AC3 sound, HEVC, 10-bit…), Marquee converts it while you watch with **ffmpeg**. There's also a button to open any file in your usual player (VLC…).
- **Fix match:** if a title was recognised wrongly, search for the right one and click it. Your choice is remembered.
- Uses your own `poster.jpg` / `folder.jpg` / `fanart.jpg` if you have them.

## Install (once)

1. Install **Node.js** (the LTS version) from <https://nodejs.org>.
2. Recommended: install **ffmpeg** so that every format plays:
   - Windows: `winget install ffmpeg` in a terminal (or download from <https://ffmpeg.org>)
   - Mac: `brew install ffmpeg`
   - Linux: `sudo apt install ffmpeg`
3. Download this `media-library` folder.

No `npm install` is needed: Marquee has no dependencies.

## Start it

- **Windows:** double-click `Start Marquee (Windows).bat`
- **Mac:** double-click `Start Marquee (Mac).command` (the first time: right-click → Open)
- **Linux / terminal:** `node server.js`

Your browser opens at <http://localhost:8787>. Keep the small window open while you watch; close it to stop Marquee.

## First setup

1. Open **Settings** (gear icon) → **Add folder**, and pick your movies folder. Set it to **Movies**.
2. Add your series folder and set it to **Series**. If movies and episodes are mixed in one folder, choose **Mixed (detect)**.
3. Press **Save and scan**.
4. For movie posters: create a free account at [themoviedb.org](https://www.themoviedb.org/signup), open **Settings → API**, request a key (choose "Personal"/"Developer"), and paste the **API Key** (or the **API Read Access Token**) into Marquee's settings. Press **Test**.

### How to organise series (recommended)

```
Series/
  Breaking Bad/
    Season 1/
      Breaking.Bad.S01E01.mkv
      Breaking.Bad.S01E02.mkv
    Season 2/
      ...
```

Most other layouts work too (`Show/S01/1x02.mkv`, `Show.S01E02.mkv` loose in a folder, `Show/Season 1/02 - Title.mkv`).

## Keyboard shortcuts in the player

| Key | Action |
|---|---|
| Space / K | Play / pause |
| ← / → | Back / forward 5 s (J / L: 10 s) |
| ↑ / ↓ | Volume |
| F | Full screen |
| M | Mute |
| C | Audio & subtitles menu |
| N | Next episode |
| 0–9 | Jump to 0 %–90 % |
| Esc | Leave the player |

## Watch on your TV or phone

Start Marquee with `HOST=0.0.0.0 node server.js` (Windows PowerShell: `$env:HOST="0.0.0.0"; node server.js`). It prints an address like `http://192.168.1.20:8787` to open on any device on your Wi-Fi. Only do this on a network you trust.

## Where things are stored

Everything is in the `data/` folder next to `server.js`: settings, the library index, watch progress, your match fixes and downloaded images. Marquee never changes, moves or deletes your video files. Use `MARQUEE_DATA_DIR` to keep the data somewhere else, and `PORT` to change the port.

## For developers

- `server.js`: HTTP server and API (Node 18+, no dependencies)
- `src/parser.js`: file name → movie / episode
- `src/library.js`: scanning, grouping, metadata and missing-episode logic
- `src/metadata/`: TMDB and TVmaze clients
- `src/media.js`: streaming, ffmpeg conversion, subtitles
- `public/`: the web app (plain JavaScript, no build step)
- `npm test`: runs the tests. They build a small library of real video files (with ffmpeg) and use a fake TMDB/TVmaze server, so no internet or API key is needed.
