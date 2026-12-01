// Small JSON-file persistence: settings, library, watch progress and manual overrides.
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const appDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
export const DATA_DIR = path.resolve(process.env.MARQUEE_DATA_DIR || path.join(appDir, 'data'));
export const CACHE_DIR = path.join(DATA_DIR, 'cache');

fs.mkdirSync(path.join(CACHE_DIR, 'images'), { recursive: true });

function readJson(file, fallback) {
  try {
    return JSON.parse(fs.readFileSync(path.join(DATA_DIR, file), 'utf8'));
  } catch {
    return structuredClone(fallback);
  }
}

const pendingWrites = new Map();

function writeJson(file, value) {
  const target = path.join(DATA_DIR, file);
  const tmp = `${target}.${process.pid}.tmp`;
  fs.writeFileSync(tmp, JSON.stringify(value, null, 1));
  fs.renameSync(tmp, target);
}

/** Debounced write so frequent progress updates don't hammer the disk. */
function scheduleWrite(file, getValue, delay = 1500) {
  clearTimeout(pendingWrites.get(file));
  pendingWrites.set(
    file,
    setTimeout(() => {
      pendingWrites.delete(file);
      writeJson(file, getValue());
    }, delay),
  );
}

export const DEFAULT_SETTINGS = {
  // Each library: { path, type: 'movies' | 'series' | 'auto' }
  libraries: [],
  tmdbApiKey: '',
  language: 'en-US',
  // 'all': every aired episode you don't have is "missing".
  // 'owned': only episodes inside seasons you have at least one episode of.
  missingScope: 'all',
  includeSpecials: false,
  preferLocalArtwork: true,
};

export const store = {
  settings: { ...DEFAULT_SETTINGS, ...readJson('settings.json', {}) },
  library: readJson('library.json', { movies: [], shows: [], files: {}, scannedAt: null }),
  progress: readJson('progress.json', {}),
  overrides: readJson('overrides.json', {}),

  saveSettings() {
    writeJson('settings.json', this.settings);
  },
  saveLibrary() {
    writeJson('library.json', this.library);
  },
  saveProgress(immediate = false) {
    if (immediate) writeJson('progress.json', this.progress);
    else scheduleWrite('progress.json', () => this.progress);
  },
  saveOverrides() {
    writeJson('overrides.json', this.overrides);
  },
  flush() {
    for (const [file, timer] of pendingWrites) {
      clearTimeout(timer);
      if (file === 'progress.json') writeJson(file, this.progress);
    }
    pendingWrites.clear();
  },
};
