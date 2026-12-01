// Full run: real folders on disk, a mocked TMDB/TVmaze, the HTTP API.
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { startMockProviders } from './fixtures/mock-providers.js';
import { makeLibrary } from './fixtures/make-library.js';

const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'marquee-test-'));
let mock;
let server;
let base;

const get = async (url) => (await fetch(base + url)).json();
const send = async (method, url, body) =>
  (await fetch(base + url, { method, headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body ?? {}) })).json();

before(async () => {
  mock = await startMockProviders();
  process.env.MARQUEE_DATA_DIR = path.join(tmp, 'data');
  process.env.TMDB_API_BASE = mock.tmdb;
  process.env.TMDB_IMAGE_BASE = mock.images;
  process.env.TVMAZE_API_BASE = mock.tvmaze;
  const { createServer } = await import('../server.js');
  server = createServer();
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  base = `http://127.0.0.1:${server.address().port}`;

  const { libraries } = makeLibrary(path.join(tmp, 'media'));
  await send('PUT', '/api/settings', { libraries, tmdbApiKey: '0123456789abcdef0123456789abcdef' });
  for (let i = 0; i < 100; i++) {
    const scan = await get('/api/scan');
    if (!scan.running && scan.finishedAt) break;
    await new Promise((r) => setTimeout(r, 100));
  }
});

after(async () => {
  const { store } = await import('../src/store.js');
  store.flush();
  server?.close();
  mock?.server.close();
  fs.rmSync(tmp, { recursive: true, force: true });
});

const byTitle = async (title) => (await get('/api/library')).items.find((i) => i.title === title);

test('sorts files into movies and series and fetches their info', async () => {
  const lib = await get('/api/library');
  const titles = (type) => lib.items.filter((i) => i.type === type).map((i) => i.title).sort();
  assert.deepEqual(titles('movie'), ['Home Video', 'Inception', 'Kill Bill: Vol. 1', 'Parasite', 'The Matrix', 'The Matrix Reloaded']);
  assert.deepEqual(titles('show'), ['Breaking Bad', 'Dark', 'Night Shift Diaries']);
  const matrix = lib.items.find((i) => i.title === 'The Matrix');
  assert.equal(matrix.year, 1999);
  assert.ok(matrix.poster.startsWith('/api/img?u='));
  assert.equal(lib.items.find((i) => i.title === 'Home Video').matched, false);
});

test('marks missing and upcoming episodes', async () => {
  const bb = await get(`/api/items/${(await byTitle('Breaking Bad')).id}`);
  const s1 = bb.seasons.find((s) => s.number === 1);
  assert.deepEqual(s1.counts, { available: 6, missing: 1, upcoming: 0 });
  assert.equal(s1.episodes.find((e) => e.episode === 4).status, 'missing');
  const s2 = bb.seasons.find((s) => s.number === 2);
  assert.deepEqual(s2.episodes.filter((e) => e.status === 'available').map((e) => e.episode), [1, 2]);
  // Specials are hidden by default.
  assert.equal(bb.seasons.some((s) => s.number === 0), false);

  const nsd = await get(`/api/items/${(await byTitle('Night Shift Diaries')).id}`);
  const eps = nsd.seasons[0].episodes;
  // S01E02E03 is one file covering two episodes.
  assert.equal(eps[1].fileId, eps[2].fileId);
  assert.equal(eps[2].status, 'available');
  assert.equal(eps[7].status, 'upcoming');
  assert.deepEqual(nsd.seasons[0].counts, { available: 3, missing: 4, upcoming: 1 });
});

test('"only gaps in seasons I have" setting', async () => {
  await send('PUT', '/api/settings', { missingScope: 'owned' });
  const dark = await get(`/api/items/${(await byTitle('Dark')).id}`);
  assert.deepEqual(dark.seasons[0].counts, { available: 2, missing: 8, upcoming: 0 });
  const bb = await get(`/api/items/${(await byTitle('Breaking Bad')).id}`);
  assert.equal(bb.counts.missing, 12); // both seasons have files, so nothing changes
  await send('PUT', '/api/settings', { missingScope: 'all' });
});

test('multi-part movies, subtitles and streaming', async () => {
  const kb = await get(`/api/items/${(await byTitle('Kill Bill: Vol. 1')).id}`);
  assert.deepEqual(kb.files.map((f) => f.part), [1, 2]);
  const ctx = await get(`/api/files/${kb.files[0].id}`);
  assert.equal(ctx.next.fileId, kb.files[1].id);

  const matrix = await get(`/api/items/${(await byTitle('The Matrix')).id}`);
  const fileId = matrix.files[0].id;
  const info = await get(`/api/files/${fileId}`);
  assert.deepEqual(info.externalSubtitles.map((s) => s.label), ['English']);
  const vtt = await (await fetch(`${base}/api/subtitles/${fileId}/external/0?offset=4.5`)).text();
  assert.match(vtt, /^WEBVTT/);
  assert.match(vtt, /00:00:00\.500 --> 00:00:03\.000\nFollow the white rabbit\./);
  assert.doesNotMatch(vtt, /Wake up/);

  const res = await fetch(`${base}/api/stream/${fileId}`, { headers: { Range: 'bytes=0-99' } });
  assert.equal(res.status, 206);
  assert.equal((await res.arrayBuffer()).byteLength, 100);
});

test('progress, continue watching and next episode', async () => {
  const bbId = (await byTitle('Breaking Bad')).id;
  let bb = await get(`/api/items/${bbId}`);
  const [e1, e2] = bb.seasons[0].episodes;
  await send('POST', '/api/progress', { fileId: e1.fileId, position: 2800, duration: 2820 });
  bb = await get(`/api/items/${bbId}`);
  assert.equal(bb.nextUp.fileId, e2.fileId);
  await send('POST', '/api/progress', { fileId: e2.fileId, position: 600, duration: 2820 });
  const lib = await get('/api/library');
  const row = lib.continueWatching.find((r) => r.item.id === bbId);
  assert.equal(row.fileId, e2.fileId);
  assert.equal(Math.round(row.progress.position), 600);
});

test('fixing a wrong match', async () => {
  const home = await byTitle('Home Video');
  const fixed = await send('POST', `/api/items/${home.id}/match`, { provider: 'tmdb', providerId: '27205' });
  assert.equal(fixed.title, 'Inception');
  assert.equal(fixed.matchLocked, true);
  const reset = await send('POST', `/api/items/${home.id}/match`, { reset: true });
  assert.equal(reset.matchLocked, false);
});

test('rejects requests from other web sites', async () => {
  const res = await fetch(`${base}/api/scan`, { method: 'POST', headers: { 'Content-Type': 'text/plain' }, body: '{}' });
  assert.equal(res.status, 415);
});
