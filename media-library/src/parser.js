// Turns messy file and folder names into clean titles, years, seasons and episodes.
import path from 'node:path';

export const VIDEO_EXTENSIONS = new Set([
  '.mkv', '.mp4', '.m4v', '.avi', '.mov', '.webm', '.wmv', '.ts', '.m2ts',
  '.mpg', '.mpeg', '.flv', '.ogv', '.3gp', '.divx', '.vob',
]);
export const SUBTITLE_EXTENSIONS = new Set(['.srt', '.vtt', '.ass', '.ssa']);

export function isVideoFile(file) {
  return VIDEO_EXTENSIONS.has(path.extname(file).toLowerCase());
}

// Words that mark the end of the real title in a release name.
const JUNK_TOKENS = [
  '2160p', '1080p', '1080i', '720p', '576p', '480p', '360p', '4k', 'uhd', 'hdr', 'hdr10', 'dv', 'dolby',
  'bluray', 'blu-ray', 'bdrip', 'brrip', 'bdremux', 'remux', 'webrip', 'web-dl', 'webdl', 'web', 'hdtv',
  'hdrip', 'dvdrip', 'dvdscr', 'dvd', 'dvd5', 'dvd9', 'hdcam', 'cam', 'ts', 'telesync', 'screener', 'r5',
  'x264', 'x265', 'h264', 'h265', 'h.264', 'h.265', 'hevc', 'avc', 'xvid', 'divx', '10bit', '8bit',
  'aac', 'aac2', 'ac3', 'dts', 'dts-hd', 'truehd', 'atmos', 'ddp', 'dd5', 'eac3', 'flac', 'mp3',
  '5.1', '7.1', '2.0', 'proper', 'repack', 'internal', 'limited', 'extended', 'unrated', 'uncut',
  'remastered', 'directors', "director's", 'dc', 'imax', 'theatrical', 'multi', 'multisub', 'dual',
  'dubbed', 'subbed', 'vostfr', 'truefrench', 'french', 'vf', 'vff', 'nf', 'amzn', 'dsnp', 'hmax',
  'atvp', 'hulu', 'complete', 'yify', 'yts', 'rarbg', 'eztv', 'ettv', 'psa', 'tigole', 'qxr',
];
const JUNK_SET = new Set(JUNK_TOKENS);

const YEAR_RE = /^(19[2-9]\d|20[0-4]\d)$/;

function stripExtension(name) {
  const ext = path.extname(name);
  return VIDEO_EXTENSIONS.has(ext.toLowerCase()) || SUBTITLE_EXTENSIONS.has(ext.toLowerCase())
    ? name.slice(0, -ext.length)
    : name;
}

function titleCase(str) {
  // Only touch strings that are entirely lower or upper case; keep deliberate casing.
  if (str !== str.toLowerCase() && str !== str.toUpperCase()) return str;
  const small = new Set(['a', 'an', 'the', 'and', 'or', 'of', 'in', 'on', 'at', 'to', 'for', 'vs', 'de', 'la', 'le']);
  return str
    .toLowerCase()
    .split(' ')
    .map((w, i) => (i > 0 && small.has(w) ? w : w.charAt(0).toUpperCase() + w.slice(1)))
    .join(' ');
}

function tidy(str) {
  return str
    .replace(/\s+/g, ' ')
    .replace(/^[\s\-–_.,:;]+|[\s\-–_.,:;(\[]+$/g, '')
    .trim();
}

/**
 * Cleans a release-style name ("The.Matrix.1999.1080p.BluRay.x264-GRP")
 * into { title: "The Matrix", year: 1999 }.
 */
export function cleanTitle(raw) {
  let name = stripExtension(raw);
  // Remove bracketed tags like [YTS.MX] or [1080p] (but keep "(1999)" years for later).
  name = name.replace(/\[[^\]]*\]/g, ' ').replace(/\{[^}]*\}/g, ' ');
  // Separators to spaces (keep dots between digits such as "5.1" for token matching first).
  name = name.replace(/[._]+/g, ' ').replace(/\s+-\s+/g, ' - ');

  const tokens = name.split(/\s+/).filter(Boolean);
  let year = null;
  let cut = tokens.length;

  for (let i = 0; i < tokens.length; i++) {
    const bare = tokens[i].replace(/^[(\[]+|[)\]]+$/g, '');
    const lower = bare.toLowerCase();
    if (YEAR_RE.test(bare) && i > 0) {
      // A year that is not the first word ends the title: "Blade Runner 2049 2017" -> keep scanning
      // so that the LAST year wins when two appear.
      const next = tokens.slice(i + 1).map((t) => t.replace(/^[(\[]+|[)\]]+$/g, ''));
      const laterYear = next.findIndex((t) => YEAR_RE.test(t));
      const junkBeforeLaterYear = next.slice(0, laterYear).some((t) => JUNK_SET.has(t.toLowerCase()));
      if (laterYear !== -1 && !junkBeforeLaterYear) continue;
      year = Number(bare);
      cut = i;
      break;
    }
    if (i > 0 && (JUNK_SET.has(lower) || /^\d{3,4}p$/.test(lower) || /^[xh]\.?26[45]/.test(lower))) {
      cut = i;
      break;
    }
  }

  let title = tidy(tokens.slice(0, cut).join(' '));
  // Release group suffix like "Movie-GRP" when nothing else cut it.
  title = title.replace(/\s*\((?:[^)]*)$/, '').replace(/\(\s*\)/g, '');
  title = tidy(title);
  if (!title && year) {
    title = String(year);
    year = null;
  }
  return { title: titleCase(title), year };
}

// ---------------------------------------------------------------- episodes

const EPISODE_PATTERNS = [
  // S01E02, S01E02E03, S01E02-E03, S01E02-03, S01.E02, S1 E2
  /(?:^|[^a-z0-9])s(\d{1,2})[\s._-]?e(\d{1,3})(?:(?:[\s._-]?e|-)(\d{1,3}))?(?![0-9])/i,
  // 1x02, 01x02-03
  /(?:^|[^a-z0-9])(\d{1,2})x(\d{2,3})(?:-(\d{2,3}))?(?![0-9p])/i,
  // Season 1 Episode 2
  /season[\s._-]*(\d{1,2})[\s._-]*(?:episode|ep)[\s._-]*(\d{1,3})/i,
];

const SEASON_FOLDER_RE = /^(?:season|series|saison|staffel|temporada|s)[\s._-]*(\d{1,2})(?:\D.*)?$/i;
const SPECIALS_FOLDER_RE = /^(specials?|extras?\s*-?\s*specials?)$/i;

export function seasonFromFolder(folderName) {
  if (SPECIALS_FOLDER_RE.test(folderName.trim())) return 0;
  const m = folderName.trim().match(SEASON_FOLDER_RE);
  return m ? Number(m[1]) : null;
}

/**
 * Finds season/episode information in a file name.
 * Returns { season, episode, episodeEnd, showPart, titlePart } or null.
 */
export function parseEpisodeName(fileName) {
  const base = stripExtension(fileName);
  for (const re of EPISODE_PATTERNS) {
    const m = base.match(re);
    if (!m) continue;
    const season = Number(m[1]);
    const episode = Number(m[2]);
    let episodeEnd = m[3] ? Number(m[3]) : episode;
    if (episodeEnd < episode || episodeEnd - episode > 5) episodeEnd = episode;
    const start = m.index + (m[0].match(/^[^a-z0-9]/i) ? 1 : 0);
    const showPart = base.slice(0, start);
    const titlePart = base.slice(m.index + m[0].length);
    return { season, episode, episodeEnd, showPart, titlePart };
  }
  return null;
}

/** For files inside a "Season 2" folder named like "E05", "Episode 5", "05 - Title". */
export function parseLooseEpisode(fileName) {
  const base = stripExtension(fileName).replace(/\[[^\]]*\]/g, ' ');
  let m = base.match(/(?:^|[^a-z])(?:e|ep|episode)[\s._-]*(\d{1,3})(?![0-9])/i);
  if (m) return { episode: Number(m[1]), titlePart: base.slice(m.index + m[0].length) };
  m = base.match(/^(\d{1,3})(?![0-9p])/);
  if (m) return { episode: Number(m[1]), titlePart: base.slice(m[0].length) };
  // "Show Name - 05" (common for anime)
  m = base.match(/\s-\s(\d{1,3})(?![0-9p])/);
  if (m) return { episode: Number(m[1]), titlePart: base.slice(m.index + m[0].length), showPart: base.slice(0, m.index) };
  return null;
}

function cleanEpisodeTitle(part) {
  if (!part) return null;
  const { title } = cleanTitle(part.replace(/^[\s._-]+/, ''));
  return title && !/^\d+$/.test(title) ? title : null;
}

const MULTIPART_RE = /(?:^|[\s._-])(?:cd|disc|disk|part|pt)[\s._-]?([1-9])(?![0-9])/i;

export function parsePartNumber(fileName) {
  const m = stripExtension(fileName).match(MULTIPART_RE);
  return m ? Number(m[1]) : null;
}

const EXTRAS_FOLDERS = /^(extras?|featurettes?|behind[\s._-]the[\s._-]scenes|deleted[\s._-]scenes|interviews?|trailers?|samples?|bonus|shorts?|other)$/i;

export function isExtrasPath(relativeDirs) {
  return relativeDirs.some((d) => EXTRAS_FOLDERS.test(d));
}

export function isSample(fileName, size) {
  return /(^|[\s._-])sample([\s._-]|$)/i.test(stripExtension(fileName)) && size < 300 * 1024 * 1024;
}

/**
 * Classifies one video file found in a library folder.
 *
 * @param {string} relPath path relative to the library root
 * @param {'movies'|'series'|'auto'} libraryType
 * @returns {{kind:'movie', title, year, part} | {kind:'episode', show, showYear, season, episode, episodeEnd, title} | null}
 */
export function classifyFile(relPath, libraryType = 'auto') {
  const parts = relPath.split(/[\\/]+/).filter(Boolean);
  const fileName = parts[parts.length - 1];
  const dirs = parts.slice(0, -1);

  if (libraryType !== 'movies') {
    const ep = parseEpisodeName(fileName);
    const seasonDirIndex = dirs.findLastIndex((d) => seasonFromFolder(d) !== null);
    const folderSeason = seasonDirIndex >= 0 ? seasonFromFolder(dirs[seasonDirIndex]) : null;

    // Show name: the folder that holds the season folders (or the top folder), else the file name.
    let showFolder = null;
    if (libraryType === 'series') {
      showFolder = dirs[0] ?? null;
      if (showFolder !== null && seasonFromFolder(showFolder) !== null) showFolder = null;
    } else if (seasonDirIndex > 0) {
      showFolder = dirs[seasonDirIndex - 1];
    } else if (ep && dirs.length > 0) {
      showFolder = dirs[dirs.length - 1];
    }

    const showFromFolder = showFolder ? cleanTitle(showFolder) : null;
    const showFromFile = ep && ep.showPart ? cleanTitle(ep.showPart) : null;

    if (ep) {
      const show = showFromFolder?.title ? showFromFolder : showFromFile?.title ? showFromFile : null;
      if (show) {
        return {
          kind: 'episode',
          show: show.title,
          showYear: show.year ?? showFromFile?.year ?? null,
          season: ep.season,
          episode: ep.episode,
          episodeEnd: ep.episodeEnd,
          title: cleanEpisodeTitle(ep.titlePart),
        };
      }
    }

    if (libraryType === 'series') {
      const loose = parseLooseEpisode(fileName);
      const show = showFromFolder?.title
        ? showFromFolder
        : loose?.showPart ? cleanTitle(loose.showPart) : cleanTitle(fileName);
      return {
        kind: 'episode',
        show: show.title,
        showYear: show.year ?? null,
        season: folderSeason ?? 1,
        episode: loose ? loose.episode : null,
        episodeEnd: loose ? loose.episode : null,
        title: loose ? cleanEpisodeTitle(loose.titlePart) : cleanTitle(fileName).title,
      };
    }

    // Auto mode: a file in a "Season N" folder is an episode even without SxxEyy in the name.
    if (folderSeason !== null && showFromFolder?.title) {
      const loose = parseLooseEpisode(fileName);
      if (loose) {
        return {
          kind: 'episode',
          show: showFromFolder.title,
          showYear: showFromFolder.year,
          season: folderSeason,
          episode: loose.episode,
          episodeEnd: loose.episode,
          title: cleanEpisodeTitle(loose.titlePart),
        };
      }
    }
  }

  // Movie.
  const part = parsePartNumber(fileName);
  const fromFile = cleanTitle(part ? stripExtension(fileName).replace(MULTIPART_RE, ' ') : fileName);
  const parentDir = dirs[dirs.length - 1];
  const fromDir = parentDir ? cleanTitle(parentDir) : null;
  let chosen = fromFile;
  const fileLooksGeneric =
    !fromFile.title || /^(movie|video|film|cd\s?\d|disc\s?\d|part\s?\d|vts.*|\d+)$/i.test(fromFile.title);
  if (fromDir?.title && (fileLooksGeneric || (fromDir.year && !fromFile.year))) {
    // "Kill Bill (2003)/Kill.Bill.Vol.1.CD2.avi": the file is more specific, the folder has the year.
    const fileIsMoreSpecific =
      !fileLooksGeneric && normalizeKey(fromFile.title).startsWith(normalizeKey(fromDir.title));
    chosen = fileIsMoreSpecific ? { title: fromFile.title, year: fromDir.year } : fromDir;
  }
  return { kind: 'movie', title: chosen.title, year: chosen.year ?? fromFile.year ?? null, part };
}

/** Normalised key used to group files that belong to the same movie or show. */
export function normalizeKey(title) {
  return title
    .toLowerCase()
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '')
    .replace(/&/g, 'and')
    .replace(/[^a-z0-9]+/g, ' ')
    .replace(/^(the|a|an) /, '')
    .trim();
}
