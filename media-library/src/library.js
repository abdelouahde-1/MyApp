// Scans library folders, groups files into movies and shows, fetches metadata, works out missing episodes.
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import {
  classifyFile, isVideoFile, isSample, isExtrasPath, normalizeKey, SUBTITLE_EXTENSIONS,
} from './parser.js';
import { store } from './store.js';
import { providers } from './metadata/index.js';

const hash = (s) => crypto.createHash('sha1').update(s).digest('hex').slice(0, 12);
export const fileIdFor = (absPath) => 'f' + hash(path.resolve(absPath));

const IGNORED_DIRS = /^(\$recycle\.bin|system volume information|\.trash.*|@eadir|lost\+found|node_modules)$/i;
const POSTER_NAMES = ['poster', 'folder', 'cover', 'movie', 'show'];
const BACKDROP_NAMES = ['fanart', 'backdrop', 'background', 'art'];
const IMAGE_EXTS = ['.jpg', '.jpeg', '.png', '.webp'];

export const scanState = {
  running: false,
  phase: 'idle',
  done: 0,
  total: 0,
  message: '',
  errors: [],
  finishedAt: null,
};

// ---------------------------------------------------------------- walking the disk

async function walk(root) {
  const videos = [];
  const dirFiles = new Map(); // dir -> names of all files (for subtitles and artwork)

  async function visit(dir, depth) {
    if (depth > 10) return;
    let entries;
    try {
      entries = await fs.promises.readdir(dir, { withFileTypes: true });
    } catch (err) {
      scanState.errors.push(`Can't read ${dir}: ${err.code || err.message}`);
      return;
    }
    const names = [];
    for (const entry of entries) {
      if (entry.name.startsWith('.')) continue;
      const full = path.join(dir, entry.name);
      let isDir = entry.isDirectory();
      let isFile = entry.isFile();
      if (entry.isSymbolicLink()) {
        try {
          const st = await fs.promises.stat(full);
          isDir = st.isDirectory();
          isFile = st.isFile();
        } catch {
          continue;
        }
      }
      if (isDir) {
        if (!IGNORED_DIRS.test(entry.name)) await visit(full, depth + 1);
      } else if (isFile) {
        names.push(entry.name);
        if (isVideoFile(entry.name)) {
          try {
            const st = await fs.promises.stat(full);
            videos.push({ abs: full, rel: path.relative(root, full), size: st.size, mtime: st.mtimeMs });
          } catch {
            /* vanished during scan */
          }
        }
      }
    }
    dirFiles.set(dir, names);
  }

  await visit(root, 0);
  return { videos, dirFiles };
}

function findSubtitles(videoAbs, dirFiles) {
  const dir = path.dirname(videoAbs);
  const base = path.basename(videoAbs, path.extname(videoAbs)).toLowerCase();
  const subs = [];
  const consider = (folder, names, mustMatch) => {
    for (const name of names ?? []) {
      const ext = path.extname(name).toLowerCase();
      if (!SUBTITLE_EXTENSIONS.has(ext)) continue;
      const stem = name.slice(0, -ext.length);
      const matchesVideo = stem.toLowerCase().startsWith(base);
      if (mustMatch && !matchesVideo) continue;
      // "Movie.en.srt", "Movie.English.forced.srt" -> "en", "English forced"
      const extra = matchesVideo ? stem.slice(base.length).replace(/^[\s._-]+/, '') : stem;
      subs.push({ path: path.join(folder, name), label: subtitleLabel(extra), format: ext.slice(1) });
    }
  };
  const siblings = dirFiles.get(dir) ?? [];
  const videosInDir = siblings.filter(isVideoFile).length;
  consider(dir, siblings, videosInDir > 1);
  for (const subDir of ['Subs', 'subs', 'Subtitles', 'subtitles']) {
    const folder = path.join(dir, subDir);
    if (dirFiles.has(folder)) consider(folder, dirFiles.get(folder), videosInDir > 1);
    // "Subs/<video name>/2_English.srt" layout
    const nested = path.join(folder, path.basename(videoAbs, path.extname(videoAbs)));
    if (dirFiles.has(nested)) consider(nested, dirFiles.get(nested), false);
  }
  return subs;
}

const SUB_LANGS = {
  en: 'English', eng: 'English', fr: 'French', fre: 'French', fra: 'French', ar: 'Arabic', ara: 'Arabic',
  es: 'Spanish', spa: 'Spanish', de: 'German', ger: 'German', deu: 'German', it: 'Italian', ita: 'Italian',
  pt: 'Portuguese', por: 'Portuguese', nl: 'Dutch', tr: 'Turkish', ru: 'Russian', ja: 'Japanese', ko: 'Korean', zh: 'Chinese',
};

function subtitleLabel(extra) {
  const words = extra.replace(/[._]+/g, ' ').trim();
  if (!words) return 'Subtitles';
  return words
    .split(' ')
    .map((w) => SUB_LANGS[w.toLowerCase()] ?? (w.toLowerCase() === 'forced' ? '(forced)' : w.toLowerCase() === 'sdh' ? '(SDH)' : w))
    .join(' ');
}

function findArtwork(dir, dirFiles, prefix = '') {
  const names = dirFiles.get(dir) ?? [];
  const lower = new Map(names.map((n) => [n.toLowerCase(), n]));
  const pick = (candidates) => {
    for (const c of candidates) {
      for (const ext of IMAGE_EXTS) {
        const hit = lower.get(c + ext);
        if (hit) return path.join(dir, hit);
      }
    }
    return null;
  };
  const p = prefix.toLowerCase();
  return {
    poster: pick([...(p ? [`${p}-poster`, p] : []), ...POSTER_NAMES]),
    backdrop: pick([...(p ? [`${p}-fanart`, `${p}-backdrop`] : []), ...BACKDROP_NAMES]),
  };
}

// ---------------------------------------------------------------- building the library

function buildFromDisk(scans) {
  const files = {};
  const movies = new Map();
  const shows = new Map();

  for (const { library, videos, dirFiles } of scans) {
    const root = path.resolve(library.path);
    for (const v of videos) {
      const relDirs = v.rel.split(/[\\/]+/).slice(0, -1);
      if (isSample(path.basename(v.abs), v.size) || isExtrasPath(relDirs)) continue;
      const info = classifyFile(v.rel, library.type);
      if (!info || !info.title && info.kind === 'movie' || info.kind === 'episode' && !info.show) continue;
      const fileId = fileIdFor(v.abs);
      const file = {
        id: fileId,
        path: v.abs,
        size: v.size,
        mtime: v.mtime,
        subtitles: findSubtitles(v.abs, dirFiles),
      };

      if (info.kind === 'movie') {
        const key = `${normalizeKey(info.title)}|${info.year ?? ''}`;
        const id = 'm' + hash(key);
        if (!movies.has(id)) {
          const dir = path.dirname(v.abs);
          const ownFolder = path.resolve(dir) !== root;
          movies.set(id, {
            id,
            type: 'movie',
            parsed: { title: info.title, year: info.year },
            fileIds: [],
            localArt: findArtwork(dir, dirFiles, ownFolder ? '' : path.basename(v.abs, path.extname(v.abs))),
            addedAt: v.mtime,
          });
        }
        const movie = movies.get(id);
        movie.fileIds.push(fileId);
        movie.addedAt = Math.max(movie.addedAt, v.mtime);
        Object.assign(file, { itemId: id, kind: 'movie', part: info.part });
      } else {
        const id = 's' + hash(normalizeKey(info.show));
        if (!shows.has(id)) {
          const relShowDir = library.type === 'series' && relDirs.length ? relDirs[0] : null;
          const showDir = relShowDir ? path.join(root, relShowDir) : path.dirname(v.abs);
          shows.set(id, {
            id,
            type: 'show',
            parsed: { title: info.show, year: info.showYear },
            folder: showDir,
            localEpisodes: [],
            localArt: findArtwork(showDir, dirFiles),
            addedAt: v.mtime,
          });
        }
        const show = shows.get(id);
        if (!show.parsed.year && info.showYear) show.parsed.year = info.showYear;
        show.localEpisodes.push({
          fileId,
          season: info.season,
          episode: info.episode,
          episodeEnd: info.episodeEnd ?? info.episode,
          title: info.title,
        });
        show.addedAt = Math.max(show.addedAt, v.mtime);
        Object.assign(file, { itemId: id, kind: 'episode', season: info.season, episode: info.episode, episodeEnd: info.episodeEnd });
      }
      files[fileId] = file;
    }
  }

  // Multi-part movies: order files by part number.
  for (const m of movies.values()) {
    m.fileIds.sort((a, b) => (files[a].part ?? 0) - (files[b].part ?? 0) || files[a].path.localeCompare(files[b].path));
  }
  return { files, movies: [...movies.values()], shows: [...shows.values()] };
}

const DAY = 24 * 3600 * 1000;

function needsMeta(item, previous, override, force) {
  if (override?.none) return false;
  if (force || !previous?.meta) return true;
  if (override && (previous.meta.provider !== override.provider || previous.meta.providerId !== override.providerId)) return true;
  if (item.type === 'show') {
    // Ongoing shows get new episodes: refresh every 3 days. Finished shows: monthly.
    const ended = /ended|canceled|cancelled/i.test(previous.meta.status || '');
    return Date.now() - (previous.meta.fetchedAt || 0) > (ended ? 30 : 3) * DAY;
  }
  return false;
}

async function fetchMeta(item, override) {
  const p = providers(store.settings);
  if (item.type === 'movie') {
    if (override) return (p.byName(override.provider) ?? p.movie)?.movieDetails(override.providerId) ?? null;
    if (!p.movie) return null;
    return p.movie.findMovie(item.parsed.title, item.parsed.year);
  }
  if (override) return (p.byName(override.provider) ?? p.show).showDetails(override.providerId);
  return p.show.findShow(item.parsed.title, item.parsed.year);
}

let scanPromise = null;

/** Rescans every library folder. `force` re-downloads all metadata. */
export function scanLibrary({ force = false, onlyItemIds = null } = {}) {
  if (scanPromise) return scanPromise;
  scanPromise = runScan({ force, onlyItemIds }).finally(() => {
    scanPromise = null;
  });
  return scanPromise;
}

async function runScan({ force, onlyItemIds }) {
  Object.assign(scanState, { running: true, phase: 'files', done: 0, total: 0, message: 'Looking for video files…', errors: [] });
  try {
    const scans = [];
    for (const library of store.settings.libraries) {
      if (!fs.existsSync(library.path)) {
        scanState.errors.push(`Folder not found: ${library.path}`);
        continue;
      }
      scanState.message = `Scanning ${library.path}…`;
      scans.push({ library, ...(await walk(library.path)) });
    }

    const built = buildFromDisk(scans);
    const old = store.library;
    const previous = new Map([...old.movies, ...old.shows].map((i) => [i.id, i]));
    const items = [...built.movies, ...built.shows];
    for (const item of items) {
      const prev = previous.get(item.id);
      if (prev) {
        item.meta = prev.meta ?? null;
        item.addedAt = prev.firstSeen ?? prev.addedAt ?? item.addedAt;
        item.firstSeen = prev.firstSeen ?? item.addedAt;
        item.metaError = prev.metaError ?? null;
      } else {
        item.meta = null;
        item.firstSeen = Date.now();
      }
    }
    // A library folder that is unplugged (external drive) should not wipe its items' metadata history,
    // but items whose files are gone are dropped from the library.
    store.library = { files: built.files, movies: built.movies, shows: built.shows, scannedAt: Date.now() };
    store.saveLibrary();

    // Metadata.
    const todo = items.filter((item) => {
      if (onlyItemIds && !onlyItemIds.includes(item.id)) return false;
      return needsMeta(item, previous.get(item.id), store.overrides[item.id], force);
    });
    Object.assign(scanState, { phase: 'metadata', done: 0, total: todo.length, message: 'Fetching posters and info…' });
    const p = providers(store.settings);
    if (!p.movie && todo.some((i) => i.type === 'movie')) {
      scanState.errors.push('Movies: add a free TMDB API key in Settings to get posters and info for movies.');
    }

    let sinceSave = 0;
    await runPool(todo, 4, async (item) => {
      try {
        const meta = await fetchMeta(item, store.overrides[item.id]);
        if (meta) {
          item.meta = meta;
          item.metaError = null;
        } else if (item.type === 'show' || p.movie) {
          item.metaError = 'No match found online';
        }
      } catch (err) {
        item.metaError = err.message;
        if (!scanState.errors.some((e) => e.startsWith('Online lookup failed'))) {
          scanState.errors.push(`Online lookup failed (${err.message}). Check your internet connection or API key.`);
        }
      }
      scanState.done++;
      scanState.message = `Fetched info for ${item.meta?.title ?? item.parsed.title}`;
      if (++sinceSave >= 10) {
        sinceSave = 0;
        store.saveLibrary();
      }
    });
    store.saveLibrary();
    scanState.message = `Done: ${built.movies.length} movies, ${built.shows.length} series.`;
  } catch (err) {
    scanState.errors.push(err.stack || err.message);
    scanState.message = 'Scan failed';
  } finally {
    Object.assign(scanState, { running: false, phase: 'idle', finishedAt: Date.now() });
  }
}

async function runPool(items, size, fn) {
  let i = 0;
  await Promise.all(
    Array.from({ length: Math.min(size, items.length) }, async () => {
      while (i < items.length) await fn(items[i++]);
    }),
  );
}

// ---------------------------------------------------------------- views for the UI

export function findItem(id) {
  return store.library.movies.find((m) => m.id === id) ?? store.library.shows.find((s) => s.id === id) ?? null;
}

function artUrl(item, kind) {
  const local = item.localArt?.[kind];
  const remote = item.meta?.[kind];
  if (local && (store.settings.preferLocalArtwork || !remote)) return `/api/art/${item.id}/${kind}`;
  return remote ? imageUrl(remote) : null;
}

export const imageUrl = (remote) => (remote ? `/api/img?u=${encodeURIComponent(remote)}` : null);

const today = () => new Date().toISOString().slice(0, 10);

/**
 * Merges the online episode list with the files on disk.
 * Each episode gets status 'available', 'missing' or 'upcoming'.
 */
export function buildSeasons(show, settings = store.settings, now = today()) {
  const local = new Map(); // "s|e" -> [fileIds]
  const files = store.library.files;
  for (const le of show.localEpisodes) {
    if (le.episode == null) continue;
    for (let e = le.episode; e <= (le.episodeEnd ?? le.episode); e++) {
      const key = `${le.season}|${e}`;
      if (!local.has(key)) local.set(key, []);
      local.get(key).push(le);
    }
  }
  const ownedSeasons = new Set(show.localEpisodes.map((e) => e.season));
  const seasons = new Map();
  const ensureSeason = (number, extra = {}) => {
    if (!seasons.has(number)) {
      seasons.set(number, { number, name: number === 0 ? 'Specials' : `Season ${number}`, overview: '', poster: null, episodes: [], ...extra });
    }
    return seasons.get(number);
  };

  const pickFile = (entries) =>
    // Several copies of one episode (720p and 1080p): play the biggest.
    entries.map((e) => e.fileId).sort((a, b) => (files[b]?.size ?? 0) - (files[a]?.size ?? 0));

  const metaSeasons = show.meta?.seasons ?? [];
  for (const ms of metaSeasons) {
    if (ms.number === 0 && !settings.includeSpecials && !ownedSeasons.has(0)) continue;
    const season = ensureSeason(ms.number, { name: ms.name, overview: ms.overview, poster: imageUrl(ms.poster) });
    for (const me of ms.episodes) {
      const key = `${me.season}|${me.episode}`;
      const entries = local.get(key);
      let status;
      if (entries) status = 'available';
      else if (me.airDate && me.airDate <= now) status = 'missing';
      else status = 'upcoming';
      if (status === 'missing') {
        if (ms.number === 0) status = 'not-owned';
        else if (settings.missingScope === 'owned' && !ownedSeasons.has(ms.number)) status = 'not-owned';
      }
      local.delete(key);
      const fileIds = entries ? pickFile(entries) : [];
      season.episodes.push({
        season: me.season,
        episode: me.episode,
        title: me.title || `Episode ${me.episode}`,
        overview: me.overview,
        still: imageUrl(me.still),
        airDate: me.airDate,
        runtime: me.runtime,
        status,
        fileId: fileIds[0] ?? null,
        alternateFileIds: fileIds.slice(1),
        // A file like S01E01E02 covers two episodes.
        sharedFile: entries?.some((e) => e.episodeEnd !== e.episode) ?? false,
      });
    }
  }

  // Files on disk that the online list doesn't know about (or no metadata at all).
  const leftovers = new Map();
  for (const entries of local.values()) for (const e of entries) leftovers.set(e.fileId + e.season + e.episode, e);
  const unsorted = show.localEpisodes.filter((e) => e.episode == null);
  for (const le of [...new Map([...leftovers.values()].map((e) => [`${e.season}|${e.episode}`, e])).values()]) {
    const season = ensureSeason(le.season);
    const entries = [...leftovers.values()].filter((x) => x.season === le.season && x.episode === le.episode);
    const fileIds = pickFile(entries);
    season.episodes.push({
      season: le.season,
      episode: le.episode,
      title: le.title || `Episode ${le.episode}${le.episodeEnd !== le.episode ? `–${le.episodeEnd}` : ''}`,
      overview: '',
      still: null,
      airDate: null,
      runtime: null,
      status: 'available',
      fileId: fileIds[0],
      alternateFileIds: fileIds.slice(1),
      sharedFile: le.episodeEnd !== le.episode,
      notInOnlineList: Boolean(show.meta),
    });
  }

  // Without online info, gaps in the numbering are the best guess for missing episodes.
  if (!show.meta) {
    for (const season of seasons.values()) {
      const have = new Set();
      for (const ep of season.episodes) have.add(ep.episode);
      for (const le of show.localEpisodes) {
        if (le.season === season.number && le.episode != null) for (let e = le.episode; e <= le.episodeEnd; e++) have.add(e);
      }
      const max = Math.max(0, ...have);
      for (let e = 1; e < max; e++) {
        if (!have.has(e)) {
          season.episodes.push({
            season: season.number, episode: e, title: `Episode ${e}`, overview: '', still: null,
            airDate: null, runtime: null, status: 'missing', fileId: null, alternateFileIds: [], guessed: true,
          });
        }
      }
    }
  }

  const result = [...seasons.values()]
    .map((s) => {
      s.episodes.sort((a, b) => a.episode - b.episode);
      s.counts = countStatuses(s.episodes);
      return s;
    })
    .filter((s) => s.episodes.length)
    .sort((a, b) => (a.number === 0) - (b.number === 0) || a.number - b.number);

  if (unsorted.length) {
    result.push({
      number: -1,
      name: 'Other videos',
      overview: 'Files in this series folder without an episode number.',
      poster: null,
      episodes: unsorted.map((u, i) => ({
        season: u.season, episode: i + 1, title: u.title || files[u.fileId]?.path.split(/[\\/]/).pop(),
        overview: '', still: null, airDate: null, runtime: null, status: 'available',
        fileId: u.fileId, alternateFileIds: [], unsorted: true,
      })),
      counts: { available: unsorted.length, missing: 0, upcoming: 0 },
    });
  }
  return result;
}

function countStatuses(episodes) {
  const counts = { available: 0, missing: 0, upcoming: 0 };
  for (const e of episodes) if (e.status in counts) counts[e.status]++;
  return counts;
}

export function progressFor(fileId) {
  return store.progress[fileId] ?? null;
}

function summary(item) {
  const meta = item.meta ?? {};
  const base = {
    id: item.id,
    type: item.type,
    title: meta.title ?? item.parsed.title,
    year: meta.year ?? item.parsed.year ?? null,
    endYear: meta.endYear ?? null,
    overview: meta.overview ?? '',
    genres: meta.genres ?? [],
    rating: meta.rating ?? null,
    certification: meta.certification ?? null,
    runtime: meta.runtime ?? null,
    poster: artUrl(item, 'poster'),
    backdrop: artUrl(item, 'backdrop'),
    addedAt: item.firstSeen ?? item.addedAt,
    matched: Boolean(item.meta),
  };
  if (item.type === 'movie') {
    const p = item.fileIds.map(progressFor).filter(Boolean);
    base.watched = p.length > 0 && p.every((x) => x.watched);
  } else {
    const seasons = buildSeasons(item);
    const counts = { available: 0, missing: 0, upcoming: 0 };
    for (const s of seasons) if (s.number >= 0) for (const k in counts) counts[k] += s.counts[k];
    base.counts = counts;
    base.seasonCount = seasons.filter((s) => s.number > 0).length;
    const onDisk = seasons.flatMap((s) => s.episodes).filter((e) => e.fileId);
    base.watched = onDisk.length > 0 && onDisk.every((e) => progressFor(e.fileId)?.watched);
    base.status = meta.status ?? null;
  }
  return base;
}

export function listItems() {
  return [...store.library.movies, ...store.library.shows].map(summary);
}

export function itemDetails(id) {
  const item = findItem(id);
  if (!item) return null;
  const meta = item.meta ?? {};
  const files = store.library.files;
  const details = {
    ...summary(item),
    originalTitle: meta.originalTitle ?? null,
    tagline: meta.tagline ?? null,
    director: meta.director ?? null,
    creator: meta.creator ?? null,
    network: meta.network ?? null,
    cast: (meta.cast ?? []).map((c) => ({ ...c, photo: imageUrl(c.photo) })),
    trailer: meta.trailer ?? null,
    provider: meta.provider ?? null,
    providerId: meta.providerId ?? null,
    imdbId: meta.imdbId ?? null,
    parsed: item.parsed,
    metaError: item.metaError ?? null,
    matchLocked: Boolean(store.overrides[item.id]),
  };
  if (item.type === 'movie') {
    details.files = item.fileIds.map((fid) => fileSummary(files[fid]));
  } else {
    details.folder = item.folder;
    details.seasons = buildSeasons(item).map((s) => ({
      ...s,
      episodes: s.episodes.map((e) => ({ ...e, progress: e.fileId ? progressFor(e.fileId) : null })),
    }));
    details.nextUp = nextUp(item);
  }
  return details;
}

function fileSummary(f) {
  if (!f) return null;
  return {
    id: f.id,
    name: path.basename(f.path),
    path: f.path,
    size: f.size,
    part: f.part ?? null,
    progress: progressFor(f.id),
  };
}

/** The episode to play when pressing "Play" on a series. */
export function nextUp(show) {
  const seasons = buildSeasons(show).filter((s) => s.number !== -1);
  const playable = seasons.flatMap((s) => (s.number === 0 ? [] : s.episodes)).filter((e) => e.fileId);
  if (!playable.length) return null;
  let lastIdx = -1;
  let lastTime = 0;
  playable.forEach((e, i) => {
    const p = progressFor(e.fileId);
    if (p && p.updatedAt > lastTime) {
      lastTime = p.updatedAt;
      lastIdx = i;
    }
  });
  if (lastIdx === -1) return { ...playable[0], resume: false };
  const last = playable[lastIdx];
  const p = progressFor(last.fileId);
  if (!p.watched) return { ...last, resume: true, progress: p };
  const next = playable[lastIdx + 1];
  return next ? { ...next, resume: false } : null;
}

/** "Continue watching" row. */
export function continueWatching() {
  const rows = [];
  for (const movie of store.library.movies) {
    const entries = movie.fileIds.map((fid) => [fid, progressFor(fid)]).filter(([, p]) => p && !p.watched && p.position > 30);
    if (!entries.length) continue;
    entries.sort((a, b) => b[1].updatedAt - a[1].updatedAt);
    const [fileId, p] = entries[0];
    rows.push({ item: summary(movie), fileId, progress: p, updatedAt: p.updatedAt });
  }
  for (const show of store.library.shows) {
    const fids = show.localEpisodes.map((e) => e.fileId);
    const latest = Math.max(0, ...fids.map((f) => progressFor(f)?.updatedAt ?? 0));
    if (!latest) continue;
    const up = nextUp(show);
    if (!up) continue;
    rows.push({
      item: summary(show),
      fileId: up.fileId,
      episode: { season: up.season, episode: up.episode, title: up.title, still: up.still },
      progress: up.resume ? up.progress : null,
      updatedAt: latest,
    });
  }
  return rows.sort((a, b) => b.updatedAt - a.updatedAt).slice(0, 20);
}

/** Where a file sits in the library: used by the player for titles and "next episode". */
export function fileContext(fileId) {
  const file = store.library.files[fileId];
  if (!file) return null;
  const item = findItem(file.itemId);
  if (!item) return null;
  const ctx = { fileId, itemId: item.id, type: item.type, title: item.meta?.title ?? item.parsed.title, backdrop: artUrl(item, 'backdrop') };
  if (item.type === 'movie') {
    const idx = item.fileIds.indexOf(fileId);
    ctx.subtitle = item.fileIds.length > 1 ? `Part ${idx + 1} of ${item.fileIds.length}` : item.meta?.year ?? item.parsed.year ?? '';
    const nextFile = item.fileIds[idx + 1];
    if (nextFile) ctx.next = { fileId: nextFile, label: `Part ${idx + 2}` };
  } else {
    const all = buildSeasons(item).flatMap((s) => s.episodes).filter((e) => e.fileId);
    const idx = all.findIndex((e) => e.fileId === fileId || e.alternateFileIds?.includes(fileId));
    const ep = all[idx];
    if (ep) {
      ctx.subtitle = ep.unsorted ? ep.title : `S${ep.season}:E${ep.episode} “${ep.title}”`;
      // Skip over the second half of a double episode stored in one file.
      let n = idx + 1;
      while (all[n] && all[n].fileId === fileId) n++;
      const next = all[n];
      if (next && !next.unsorted) {
        ctx.next = { fileId: next.fileId, label: `S${next.season}:E${next.episode} ${next.title}`, still: next.still };
      }
    }
  }
  return ctx;
}

export function setOverride(itemId, override) {
  if (override) store.overrides[itemId] = override;
  else delete store.overrides[itemId];
  store.saveOverrides();
}
