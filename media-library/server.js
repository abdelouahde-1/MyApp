#!/usr/bin/env node
// Marquee: a Netflix-style library and player for your own movies and series.
import http from 'node:http';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';
import { store, CACHE_DIR, DEFAULT_SETTINGS } from './src/store.js';
import {
  scanLibrary, scanState, listItems, itemDetails, continueWatching, findItem, fileContext, setOverride,
} from './src/library.js';
import {
  tools, probe, keyframeBefore, streamFile, streamTranscode, externalSubtitleVtt, embeddedSubtitleVtt, shiftVtt, openWithSystem,
} from './src/media.js';
import { providers } from './src/metadata/index.js';

const PUBLIC_DIR = path.join(path.dirname(fileURLToPath(import.meta.url)), 'public');
const PORT = Number(process.env.PORT) || 8787;
const HOST = process.env.HOST || '127.0.0.1';

// ---------------------------------------------------------------- tiny router

const routes = [];
const route = (method, pattern, handler) => {
  const keys = [];
  const re = new RegExp('^' + pattern.replace(/:(\w+)/g, (_, k) => (keys.push(k), '([^/]+)')) + '$');
  routes.push({ method, re, keys, handler });
};

const send = (res, status, body) => {
  res.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' });
  res.end(JSON.stringify(body));
};

async function readBody(req) {
  let data = '';
  for await (const chunk of req) {
    data += chunk;
    if (data.length > 1e6) throw new Error('Body too large');
  }
  return data ? JSON.parse(data) : {};
}

const fileOr404 = (res, id) => {
  const file = store.library.files[id];
  if (!file) send(res, 404, { error: 'Unknown file. Try rescanning your library.' });
  return file;
};

// ---------------------------------------------------------------- library

route('GET', '/api/library', (req, res) => {
  send(res, 200, {
    items: listItems(),
    continueWatching: continueWatching(),
    scannedAt: store.library.scannedAt,
    scan: scanState,
    configured: store.settings.libraries.length > 0,
    hasTmdbKey: Boolean(store.settings.tmdbApiKey),
  });
});

route('GET', '/api/items/:id', (req, res, { id }) => {
  const details = itemDetails(id);
  details ? send(res, 200, details) : send(res, 404, { error: 'Not found' });
});

route('GET', '/api/search-online', async (req, res, _p, query) => {
  const p = providers(store.settings);
  const q = query.get('q') || '';
  const year = Number(query.get('year')) || undefined;
  try {
    let results = [];
    if (query.get('type') === 'movie') {
      if (!p.tmdb) return send(res, 400, { error: 'Add a TMDB API key in Settings to search for movies.' });
      results = await p.tmdb.searchMovies(q, year);
    } else {
      const lists = await Promise.all([p.tmdb?.searchShows(q, year) ?? [], p.tvmaze.searchShows(q)]);
      results = lists.flat();
    }
    send(res, 200, results.slice(0, 30).map(({ _raw, ...r }) => ({ ...r, poster: r.poster ? `/api/img?u=${encodeURIComponent(r.poster)}` : null })));
  } catch (err) {
    send(res, 502, { error: `Online search failed: ${err.message}` });
  }
});

route('POST', '/api/items/:id/match', async (req, res, { id }) => {
  const item = findItem(id);
  if (!item) return send(res, 404, { error: 'Not found' });
  const body = await readBody(req);
  if (body.reset) setOverride(id, null);
  else if (body.none) setOverride(id, { none: true });
  else setOverride(id, { provider: String(body.provider), providerId: String(body.providerId) });
  if (body.none) {
    item.meta = null;
    store.saveLibrary();
  } else {
    await scanLibrary({ force: true, onlyItemIds: [id] });
  }
  send(res, 200, itemDetails(id) ?? { ok: true });
});

route('POST', '/api/items/:id/refresh', async (req, res, { id }) => {
  if (!findItem(id)) return send(res, 404, { error: 'Not found' });
  await scanLibrary({ force: true, onlyItemIds: [id] });
  send(res, 200, itemDetails(id));
});

route('POST', '/api/scan', async (req, res) => {
  const body = await readBody(req);
  scanLibrary({ force: Boolean(body.force) });
  send(res, 202, scanState);
});

route('GET', '/api/scan', (req, res) => send(res, 200, scanState));

// ---------------------------------------------------------------- playback

route('GET', '/api/files/:id', async (req, res, { id }) => {
  const file = fileOr404(res, id);
  if (!file) return;
  const info = await probe(file);
  send(res, 200, {
    ...fileContext(id),
    name: path.basename(file.path),
    path: file.path,
    size: file.size,
    media: info,
    externalSubtitles: file.subtitles.map((s, i) => ({ index: i, label: s.label, format: s.format })),
    progress: store.progress[id] ?? null,
    ffmpeg: tools.ffmpeg,
  });
});

route('GET', '/api/files/:id/keyframe', async (req, res, { id }, q) => {
  const file = fileOr404(res, id);
  if (file) send(res, 200, { time: await keyframeBefore(file, Math.max(0, Number(q.get('t')) || 0)) });
});

route('GET', '/api/stream/:id', (req, res, { id }) => {
  const file = fileOr404(res, id);
  if (file) streamFile(req, res, file);
});

route('GET', '/api/transcode/:id', async (req, res, { id }, q) => {
  const file = fileOr404(res, id);
  if (!file) return;
  const info = await probe(file);
  streamTranscode(req, res, file, {
    sourceCodec: info.video?.codec ?? null,
    start: Math.max(0, Number(q.get('t')) || 0),
    video: q.get('video') === 'h264' ? 'h264' : 'copy',
    audioIndex: Number(q.get('audio')) || 0,
    burnSubtitle: q.has('burn') ? Number(q.get('burn')) : null,
  });
});

route('GET', '/api/subtitles/:id/:source/:index', async (req, res, { id, source, index }, q) => {
  const file = fileOr404(res, id);
  if (!file) return;
  let vtt = null;
  try {
    if (source === 'external') {
      const sub = file.subtitles[Number(index)];
      if (sub) vtt = await externalSubtitleVtt(sub, `${id}-ext-${index}-${Math.round(file.mtime)}`);
    } else {
      vtt = await embeddedSubtitleVtt(file, Number(index));
    }
  } catch (err) {
    console.error('Subtitle error:', err.message);
  }
  if (!vtt) return send(res, 404, { error: 'Subtitles could not be read' });
  res.writeHead(200, { 'Content-Type': 'text/vtt; charset=utf-8', 'Cache-Control': 'no-store' });
  res.end(shiftVtt(vtt, Number(q.get('offset')) || 0));
});

route('POST', '/api/files/:id/open', async (req, res, { id }) => {
  const file = fileOr404(res, id);
  if (!file) return;
  const body = await readBody(req);
  openWithSystem(file.path, { reveal: body.action === 'folder' });
  send(res, 200, { ok: true });
});

route('POST', '/api/progress', async (req, res) => {
  const { fileId, position, duration } = await readBody(req);
  if (!store.library.files[fileId]) return send(res, 404, { error: 'Unknown file' });
  const prev = store.progress[fileId] ?? {};
  const watched = duration > 0 && (position / duration > 0.92 || duration - position < 120 && duration > 600);
  store.progress[fileId] = {
    position: Math.max(0, Number(position) || 0),
    duration: Number(duration) || prev.duration || 0,
    watched: watched || (prev.watched && position < 30) || false,
    updatedAt: Date.now(),
  };
  if (watched) store.progress[fileId].position = 0;
  store.saveProgress();
  send(res, 200, store.progress[fileId]);
});

route('POST', '/api/watched', async (req, res) => {
  const { fileIds = [], watched } = await readBody(req);
  for (const fid of fileIds) {
    if (!store.library.files[fid]) continue;
    if (watched) store.progress[fid] = { position: 0, duration: store.progress[fid]?.duration ?? 0, watched: true, updatedAt: Date.now() };
    else delete store.progress[fid];
  }
  store.saveProgress(true);
  send(res, 200, { ok: true });
});

// ---------------------------------------------------------------- images

const IMAGE_HOSTS = new Set(['image.tmdb.org', 'static.tvmaze.com', 'static.tvmaze.com:443']);
if (process.env.TMDB_IMAGE_BASE) IMAGE_HOSTS.add(new URL(process.env.TMDB_IMAGE_BASE).host);
const imageDir = path.join(CACHE_DIR, 'images');
const inflight = new Map();

route('GET', '/api/img', async (req, res, _p, q) => {
  const url = q.get('u') || '';
  let parsed;
  try {
    parsed = new URL(url);
  } catch {
    return send(res, 400, { error: 'Bad image URL' });
  }
  if (!IMAGE_HOSTS.has(parsed.host)) return send(res, 403, { error: 'Image host not allowed' });
  const file = path.join(imageDir, crypto.createHash('sha1').update(url).digest('hex'));
  const serve = () => {
    const type = fs.existsSync(file + '.type') ? fs.readFileSync(file + '.type', 'utf8') : 'image/jpeg';
    res.writeHead(200, { 'Content-Type': type, 'Cache-Control': 'public, max-age=31536000, immutable' });
    fs.createReadStream(file).pipe(res);
  };
  if (fs.existsSync(file)) return serve();
  try {
    if (!inflight.has(file)) {
      inflight.set(
        file,
        (async () => {
          const r = await fetch(url, { signal: AbortSignal.timeout(20000) });
          if (!r.ok) throw new Error(`HTTP ${r.status}`);
          const buf = Buffer.from(await r.arrayBuffer());
          fs.writeFileSync(file + '.type', r.headers.get('content-type') || 'image/jpeg');
          fs.writeFileSync(file, buf);
        })().finally(() => inflight.delete(file)),
      );
    }
    await inflight.get(file);
    serve();
  } catch {
    res.writeHead(502).end();
  }
});

route('GET', '/api/art/:id/:kind', (req, res, { id, kind }) => {
  const item = findItem(id);
  const file = item?.localArt?.[kind === 'backdrop' ? 'backdrop' : 'poster'];
  if (!file || !fs.existsSync(file)) return res.writeHead(404).end();
  const ext = path.extname(file).toLowerCase();
  res.writeHead(200, { 'Content-Type': ext === '.png' ? 'image/png' : ext === '.webp' ? 'image/webp' : 'image/jpeg', 'Cache-Control': 'max-age=3600' });
  fs.createReadStream(file).pipe(res);
});

// ---------------------------------------------------------------- settings

const publicSettings = () => ({
  ...store.settings,
  tmdbApiKey: store.settings.tmdbApiKey ? '••••' + store.settings.tmdbApiKey.slice(-4) : '',
  hasTmdbKey: Boolean(store.settings.tmdbApiKey),
  ffmpeg: tools.ffmpeg,
  ffprobe: tools.ffprobe,
  platform: process.platform,
  dataDir: path.dirname(CACHE_DIR),
});

route('GET', '/api/settings', (req, res) => send(res, 200, publicSettings()));

route('PUT', '/api/settings', async (req, res) => {
  const body = await readBody(req);
  const s = store.settings;
  const keyLang = () => `${s.tmdbApiKey}|${s.language}`;
  const libs = () => JSON.stringify(s.libraries);
  const [keyLangBefore, libsBefore] = [keyLang(), libs()];
  if (Array.isArray(body.libraries)) {
    s.libraries = body.libraries
      .filter((l) => l && typeof l.path === 'string' && l.path.trim())
      .map((l) => ({ path: path.resolve(l.path.trim()), type: ['movies', 'series', 'auto'].includes(l.type) ? l.type : 'auto' }));
  }
  if (typeof body.tmdbApiKey === 'string' && !body.tmdbApiKey.startsWith('••••')) s.tmdbApiKey = body.tmdbApiKey.trim();
  if (typeof body.language === 'string') s.language = body.language.trim() || DEFAULT_SETTINGS.language;
  if (['all', 'owned'].includes(body.missingScope)) s.missingScope = body.missingScope;
  if (typeof body.includeSpecials === 'boolean') s.includeSpecials = body.includeSpecials;
  if (typeof body.preferLocalArtwork === 'boolean') s.preferLocalArtwork = body.preferLocalArtwork;
  store.saveSettings();
  // New key or language: refetch all info so titles and posters match. New folders: just rescan.
  const keyOrLangChanged = keyLang() !== keyLangBefore;
  if (keyOrLangChanged || libs() !== libsBefore) scanLibrary({ force: keyOrLangChanged });
  send(res, 200, publicSettings());
});

route('POST', '/api/settings/test-key', async (req, res) => {
  const { key } = await readBody(req);
  const k = key && !key.startsWith('••••') ? key : store.settings.tmdbApiKey;
  if (!k) return send(res, 400, { ok: false, error: 'No key entered' });
  try {
    const { Tmdb } = await import('./src/metadata/tmdb.js');
    send(res, 200, { ok: await new Tmdb(k).testKey() });
  } catch (err) {
    send(res, 200, { ok: false, error: err.status === 401 ? 'The key was rejected by TMDB' : err.message });
  }
});

// Folder browser for picking library folders.
route('GET', '/api/fs', async (req, res, _p, q) => {
  let dir = q.get('path');
  if (!dir) {
    if (process.platform === 'win32') {
      const drives = [];
      for (const letter of 'CDEFGHIJKLMNOPQRSTUVWXYZ') {
        if (fs.existsSync(`${letter}:\\`)) drives.push({ name: `${letter}:`, path: `${letter}:\\` });
      }
      return send(res, 200, { path: '', parent: null, dirs: drives });
    }
    dir = os.homedir();
  }
  dir = path.resolve(dir);
  try {
    const entries = await fs.promises.readdir(dir, { withFileTypes: true });
    const dirs = entries
      .filter((e) => (e.isDirectory() || e.isSymbolicLink()) && !e.name.startsWith('.') && !e.name.startsWith('$'))
      .map((e) => ({ name: e.name, path: path.join(dir, e.name) }))
      .sort((a, b) => a.name.localeCompare(b.name, undefined, { numeric: true }));
    const parent = path.dirname(dir);
    send(res, 200, { path: dir, parent: parent === dir ? (process.platform === 'win32' ? '' : null) : parent, dirs, home: os.homedir() });
  } catch (err) {
    send(res, 400, { error: `Can't open ${dir}: ${err.code || err.message}` });
  }
});

// ---------------------------------------------------------------- static files

const STATIC_TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8', '.svg': 'image/svg+xml', '.png': 'image/png', '.ico': 'image/x-icon', '.json': 'application/json' };

function serveStatic(req, res, pathname) {
  const rel = pathname === '/' ? 'index.html' : decodeURIComponent(pathname).replace(/^\/+/, '');
  const file = path.join(PUBLIC_DIR, rel);
  if (!file.startsWith(PUBLIC_DIR) || !fs.existsSync(file) || fs.statSync(file).isDirectory()) {
    res.writeHead(404).end('Not found');
    return;
  }
  res.writeHead(200, { 'Content-Type': STATIC_TYPES[path.extname(file)] || 'application/octet-stream', 'Cache-Control': 'no-cache' });
  fs.createReadStream(file).pipe(res);
}

// ---------------------------------------------------------------- server

// Only answer requests addressed to this machine, so web pages can't reach the API through DNS tricks.
function hostAllowed(hostHeader = '') {
  const host = hostHeader.replace(/:\d+$/, '').replace(/^\[|\]$/g, '');
  return host === 'localhost' || /^[\d.]+$/.test(host) || host.includes(':') || host === os.hostname().toLowerCase() || host.endsWith('.local');
}

export function createServer() {
  return http.createServer(async (req, res) => {
    if (!hostAllowed(req.headers.host?.toLowerCase())) {
      res.writeHead(403).end('Forbidden host');
      return;
    }
    const url = new URL(req.url, 'http://local');
    if (req.method !== 'GET' && req.method !== 'HEAD' && !/^application\/json/.test(req.headers['content-type'] || '')) {
      return send(res, 415, { error: 'JSON required' });
    }
    if (url.pathname.startsWith('/api/')) {
      const method = req.method === 'HEAD' ? 'GET' : req.method;
      for (const r of routes) {
        if (r.method !== method) continue;
        const m = r.re.exec(url.pathname);
        if (!m) continue;
        const params = Object.fromEntries(r.keys.map((k, i) => [k, decodeURIComponent(m[i + 1])]));
        try {
          await r.handler(req, res, params, url.searchParams);
        } catch (err) {
          console.error(err);
          if (!res.headersSent) send(res, 500, { error: err.message });
          else res.end();
        }
        return;
      }
      return send(res, 404, { error: 'No such API' });
    }
    serveStatic(req, res, url.pathname);
  });
}

const isMain = process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url);
if (isMain) {
  const server = createServer();
  server.listen(PORT, HOST, () => {
    const url = `http://localhost:${PORT}`;
    console.log(`\n  Marquee is running: ${url}\n`);
    if (!tools.ffmpeg) console.log('  Tip: install ffmpeg so files your browser can\'t play (MKV with DTS/AC3 audio, AVI, HEVC…) get converted on the fly.\n');
    if (HOST !== '127.0.0.1' && HOST !== 'localhost') {
      const ips = Object.values(os.networkInterfaces()).flat().filter((i) => i?.family === 'IPv4' && !i.internal).map((i) => i.address);
      for (const ip of ips) console.log(`  On your network: http://${ip}:${PORT}`);
      console.log('');
    }
    if (!process.argv.includes('--no-open')) openWithSystem(url);
    if (store.settings.libraries.length) scanLibrary();
  });
  server.on('error', (err) => {
    if (err.code === 'EADDRINUSE') {
      console.log(`Marquee seems to be running already: http://localhost:${PORT}`);
      if (!process.argv.includes('--no-open')) openWithSystem(`http://localhost:${PORT}`);
    } else {
      console.error(err);
    }
    process.exitCode = 1;
  });
  const shutdown = () => {
    store.flush();
    process.exit(0);
  };
  process.on('SIGINT', shutdown);
  process.on('SIGTERM', shutdown);
}
