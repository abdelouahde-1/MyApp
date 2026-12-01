// A stand-in for the TMDB and TVmaze APIs, used by the tests (no internet needed).
import http from 'node:http';

const day = (offset) => new Date(Date.now() + offset * 864e5).toISOString().slice(0, 10);

export const MOVIES = [
  { id: 603, title: 'The Matrix', release_date: '1999-03-31', genres: ['Action', 'Science Fiction'], runtime: 136, vote: 8.2 },
  { id: 27205, title: 'Inception', release_date: '2010-07-15', genres: ['Action', 'Science Fiction', 'Adventure'], runtime: 148, vote: 8.4 },
  { id: 496243, title: 'Parasite', original_title: '기생충', release_date: '2019-05-30', genres: ['Comedy', 'Thriller', 'Drama'], runtime: 133, vote: 8.5 },
  { id: 24, title: 'Kill Bill: Vol. 1', release_date: '2003-10-10', genres: ['Action', 'Crime'], runtime: 111, vote: 8.0 },
  { id: 9999, title: 'The Matrix Reloaded', release_date: '2003-05-15', genres: ['Action', 'Science Fiction'], runtime: 138, vote: 7.0 },
];

export const SHOWS = [
  {
    id: 1396, name: 'Breaking Bad', first_air_date: '2008-01-20', status: 'Ended', genres: ['Drama', 'Crime'],
    seasons: { 1: 7, 2: 13 },
  },
  { id: 70523, name: 'Dark', first_air_date: '2017-12-01', status: 'Ended', genres: ['Drama', 'Mystery', 'Science Fiction'], seasons: { 1: 10 } },
  // Still airing: the last two episodes are in the future.
  { id: 5555, name: 'Night Shift Diaries', first_air_date: day(-60), status: 'Returning Series', genres: ['Comedy'], seasons: { 1: 8 }, airing: true },
];

function episodesFor(show, season, count) {
  return Array.from({ length: count }, (_, i) => ({
    season_number: Number(season),
    episode_number: i + 1,
    name: `${show.name} ${season}x${i + 1}`,
    overview: `Episode ${i + 1} of season ${season}.`,
    still_path: `/still-${show.id}-${season}-${i + 1}.svg`,
    air_date: show.airing ? day(-60 + i * 9) : `${Number(show.first_air_date.slice(0, 4)) + Number(season) - 1}-0${Math.min(9, 1 + Math.floor(i / 4))}-1${i % 9}`,
    runtime: 47,
    vote_average: 8,
  }));
}

function svg(label, w, h, hue) {
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${w}" height="${h}" viewBox="0 0 ${w} ${h}">
<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="hsl(${hue},60%,35%)"/><stop offset="1" stop-color="hsl(${(hue + 60) % 360},50%,12%)"/></linearGradient></defs>
<rect width="100%" height="100%" fill="url(#g)"/><text x="50%" y="${h > w ? '80%' : '55%'}" font-family="Georgia,serif" font-weight="bold" font-size="${Math.round(w / 11)}" fill="#fff" text-anchor="middle">${label.replace(/[<&]/g, '')}</text></svg>`;
}

export function startMockProviders(port = 0) {
  const calls = [];
  const server = http.createServer((req, res) => {
    const url = new URL(req.url, 'http://x');
    calls.push(url.pathname);
    const json = (body, status = 200) => {
      res.writeHead(status, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify(body));
    };
    const p = url.pathname;
    const q = (url.searchParams.get('query') || url.searchParams.get('q') || '').toLowerCase();
    const matches = (name) => name.toLowerCase().replace(/[^a-z0-9 ]/g, '').includes(q.replace(/[^a-z0-9 ]/g, '')) || q.includes(name.toLowerCase());

    // Images.
    let m = p.match(/^\/img\/(\w+)\/(.+)\.svg$/);
    if (m) {
      const name = decodeURIComponent(m[2]);
      const wide = /backdrop|still|w1280|w300/.test(m[1] + name);
      const hue = [...name].reduce((a, c) => a + c.charCodeAt(0), 0) % 360;
      const label = name.replace(/^(poster|backdrop|still|face)-/, '').replace(/-/g, ' ');
      res.writeHead(200, { 'Content-Type': 'image/svg+xml' });
      return res.end(wide ? svg(label, 640, 360, hue) : svg(label, 400, 600, hue));
    }

    // TMDB.
    if (p === '/tmdb/configuration') return json({ images: {} });
    if (p === '/tmdb/search/movie') {
      return json({
        results: MOVIES.filter((x) => matches(x.title)).map((x) => ({
          id: x.id, title: x.title, original_title: x.original_title ?? x.title, release_date: x.release_date,
          poster_path: `/poster-${x.title.replace(/\W+/g, '-')}.svg`, overview: `About ${x.title}`, popularity: 50,
        })),
      });
    }
    if ((m = p.match(/^\/tmdb\/movie\/(\d+)$/))) {
      const x = MOVIES.find((mv) => mv.id === Number(m[1]));
      if (!x) return json({}, 404);
      const slug = x.title.replace(/\W+/g, '-');
      return json({
        id: x.id, imdb_id: 'tt0000' + x.id, title: x.title, original_title: x.original_title ?? x.title,
        release_date: x.release_date, overview: `${x.title}: a gripping story told across ${x.runtime} minutes, with twists you won't see coming.`,
        tagline: 'Reality is a thing of the past.', poster_path: `/poster-${slug}.svg`, backdrop_path: `/backdrop-${slug}.svg`,
        genres: x.genres.map((name, i) => ({ id: i, name })), vote_average: x.vote, runtime: x.runtime,
        credits: { cast: [{ name: 'Keanu Reeves', character: 'Neo', profile_path: '/face-Keanu.svg' }, { name: 'Carrie-Anne Moss', character: 'Trinity', profile_path: null }], crew: [{ job: 'Director', name: 'Some Director' }] },
        release_dates: { results: [{ iso_3166_1: 'US', release_dates: [{ certification: 'R' }] }] },
        videos: { results: [] },
      });
    }
    if (p === '/tmdb/search/tv') {
      return json({
        results: SHOWS.filter((x) => matches(x.name)).map((x) => ({
          id: x.id, name: x.name, original_name: x.name, first_air_date: x.first_air_date, poster_path: `/poster-${x.name.replace(/\W+/g, '-')}.svg`, overview: '', popularity: 80,
        })),
      });
    }
    if ((m = p.match(/^\/tmdb\/tv\/(\d+)$/))) {
      const x = SHOWS.find((s) => s.id === Number(m[1]));
      if (!x) return json({}, 404);
      const slug = x.name.replace(/\W+/g, '-');
      return json({
        id: x.id, name: x.name, original_name: x.name, first_air_date: x.first_air_date, last_air_date: '2013-09-29', status: x.status,
        overview: `${x.name}: an acclaimed series full of suspense.`, poster_path: `/poster-${slug}.svg`, backdrop_path: `/backdrop-${slug}.svg`,
        genres: x.genres.map((name, i) => ({ id: i, name })), vote_average: 8.9, episode_run_time: [47],
        networks: [{ name: 'AMC' }], created_by: [{ name: 'A Creator' }],
        seasons: [{ season_number: 0, name: 'Specials', episode_count: 1 }, ...Object.entries(x.seasons).map(([n, c]) => ({ season_number: Number(n), name: `Season ${n}`, episode_count: c, poster_path: null }))],
        aggregate_credits: { cast: [{ name: 'Bryan Cranston', roles: [{ character: 'Walter White' }], profile_path: '/face-Bryan.svg' }] },
        content_ratings: { results: [{ iso_3166_1: 'US', rating: 'TV-MA' }] },
      });
    }
    if ((m = p.match(/^\/tmdb\/tv\/(\d+)\/season\/(\d+)$/))) {
      const x = SHOWS.find((s) => s.id === Number(m[1]));
      const count = m[2] === '0' ? 1 : x?.seasons[m[2]];
      if (!count) return json({}, 404);
      return json({ overview: '', poster_path: null, episodes: episodesFor(x, m[2], count) });
    }

    // TVmaze.
    if (p === '/tvmaze/search/shows') {
      return json(SHOWS.filter((x) => matches(x.name)).map((x) => ({ score: 1, show: { id: x.id, name: x.name, premiered: x.first_air_date, summary: '<p>Show</p>', weight: 90 } })));
    }
    if ((m = p.match(/^\/tvmaze\/shows\/(\d+)$/))) {
      const x = SHOWS.find((s) => s.id === Number(m[1]));
      if (!x) return json({}, 404);
      const episodes = Object.entries(x.seasons).flatMap(([n, c]) =>
        episodesFor(x, n, c).map((e) => ({ season: e.season_number, number: e.episode_number, name: e.name, summary: `<p>${e.overview}</p>`, airdate: e.air_date, runtime: 47, image: null })),
      );
      return json({
        id: x.id, name: x.name, premiered: x.first_air_date, status: x.status === 'Ended' ? 'Ended' : 'Running', summary: '<p>A <b>great</b> show.</p>',
        genres: x.genres, rating: { average: 8.8 }, network: { name: 'AMC' }, image: null,
        _embedded: { episodes, cast: [], seasons: Object.keys(x.seasons).map((n) => ({ number: Number(n), name: '' })), images: [] },
      });
    }
    json({ error: 'not mocked' }, 404);
  });
  return new Promise((resolve) => {
    server.listen(port, '127.0.0.1', () => {
      const base = `http://127.0.0.1:${server.address().port}`;
      resolve({ server, calls, base, tmdb: `${base}/tmdb`, tvmaze: `${base}/tvmaze`, images: `${base}/img` });
    });
  });
}
