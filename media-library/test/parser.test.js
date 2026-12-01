import { test } from 'node:test';
import assert from 'node:assert/strict';
import { cleanTitle, classifyFile, normalizeKey } from '../src/parser.js';

test('cleans release names into title and year', () => {
  assert.deepEqual(cleanTitle('The.Matrix.1999.1080p.BluRay.x264-GRP.mkv'), { title: 'The Matrix', year: 1999 });
  assert.deepEqual(cleanTitle('[YTS.MX] Parasite (2019) [1080p].mp4'), { title: 'Parasite', year: 2019 });
  assert.deepEqual(cleanTitle('1917.2019.1080p.mkv'), { title: '1917', year: 2019 });
  assert.deepEqual(cleanTitle('Blade.Runner.2049.2017.2160p.mkv'), { title: 'Blade Runner 2049', year: 2017 });
  assert.deepEqual(cleanTitle('2001 A Space Odyssey (1968).mp4'), { title: '2001 A Space Odyssey', year: 1968 });
  assert.deepEqual(cleanTitle('the.dark.knight.2008.mkv'), { title: 'The Dark Knight', year: 2008 });
  assert.deepEqual(cleanTitle('Amélie.mkv'), { title: 'Amélie', year: null });
});

test('movies: folder names, generic file names and multi-part films', () => {
  assert.deepEqual(classifyFile('Inception (2010)/movie.mkv', 'movies'), { kind: 'movie', title: 'Inception', year: 2010, part: null });
  assert.deepEqual(classifyFile('Kill Bill (2003)/Kill.Bill.Vol.1.CD2.avi', 'movies'), { kind: 'movie', title: 'Kill Bill Vol 1', year: 2003, part: 2 });
  // In a movies folder, SxxEyy-looking names are still movies.
  assert.equal(classifyFile('Se7en (1995)/Se7en.1995.mkv', 'movies').kind, 'movie');
});

test('episodes in all common naming styles', () => {
  const ep = (p, type = 'auto') => {
    const r = classifyFile(p, type);
    return r.kind === 'episode' ? [r.show, r.season, r.episode, r.episodeEnd] : r.kind;
  };
  assert.deepEqual(ep('Breaking Bad/Season 1/Breaking.Bad.S01E02.720p.mkv', 'series'), ['Breaking Bad', 1, 2, 2]);
  assert.deepEqual(ep('Breaking Bad/Season 2/05 - Breakage.mkv', 'series'), ['Breaking Bad', 2, 5, 5]);
  assert.deepEqual(ep('Game.of.Thrones.S03E09E10.mkv'), ['Game of Thrones', 3, 9, 10]);
  assert.deepEqual(ep('Lost.S01E01-E02.mkv'), ['Lost', 1, 1, 2]);
  assert.deepEqual(ep('The Office (US)/S02/the.office.us.2x05.halloween.avi'), ['The Office (US)', 2, 5, 5]);
  assert.deepEqual(ep('Friends/Season 03/Episode 4.mp4'), ['Friends', 3, 4, 4]);
  assert.deepEqual(ep('Naruto/Naruto - 012 [1080p].mkv', 'series'), ['Naruto', 1, 12, 12]);
  assert.deepEqual(ep('Dark/Specials/Dark.S00E01.mkv', 'series'), ['Dark', 0, 1, 1]);
  assert.deepEqual(ep('Sherlock - Season 1 Episode 3.mkv'), ['Sherlock', 1, 3, 3]);
  assert.equal(ep('Some.Movie.2014.1080p.mkv'), 'movie');
  // A resolution like 1920x1080 must not look like an episode.
  assert.equal(ep('Movie.Name.2010.1920x1080.mkv'), 'movie');
});

test('normalised keys group the same title', () => {
  assert.equal(normalizeKey('The Office & Friends'), normalizeKey('office and friends'));
  assert.equal(normalizeKey('Amélie'), 'amelie');
});
