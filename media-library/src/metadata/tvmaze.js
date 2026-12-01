// TVmaze (tvmaze.com): series only, free and without an API key. Used when no TMDB key is set.
import { getJson } from './http.js';
import { bestMatch } from './match.js';

const API = process.env.TVMAZE_API_BASE || 'https://api.tvmaze.com';

const yearOf = (d) => (d && /^\d{4}/.test(d) ? Number(d.slice(0, 4)) : null);
const stripHtml = (html) => (html || '').replace(/<[^>]+>/g, '').replace(/&amp;/g, '&').replace(/&quot;/g, '"').replace(/&#39;/g, "'").trim();
const https = (url) => (url ? url.replace(/^http:/, 'https:') : null);

export class TvMaze {
  get name() {
    return 'tvmaze';
  }

  request(pathname) {
    // TVmaze allows about 20 calls per 10 seconds.
    return getJson(API + pathname, { maxConcurrent: 2 });
  }

  async searchShows(query) {
    const r = (await this.request(`/search/shows?q=${encodeURIComponent(query)}`)) ?? [];
    return r.map(({ show, score }) => ({
      provider: 'tvmaze',
      id: String(show.id),
      title: show.name,
      year: yearOf(show.premiered),
      overview: stripHtml(show.summary),
      poster: https(show.image?.medium),
      _raw: { ...show, score },
    }));
  }

  async findShow(title, year) {
    const results = await this.searchShows(title);
    const best = bestMatch(results, title, year, (r) => r.title, (r) => r.year, (r) => (r._raw.weight ?? 0) * 10);
    return best ? this.showDetails(best.id) : null;
  }

  async showDetails(id) {
    const s = await this.request(`/shows/${id}?embed[]=episodes&embed[]=cast&embed[]=seasons&embed[]=images`);
    if (!s) return null;
    const episodes = s._embedded?.episodes ?? [];
    // TVmaze lists specials separately; they're not needed for missing-episode tracking.
    const seasonsById = new Map();
    for (const season of s._embedded?.seasons ?? []) {
      seasonsById.set(season.number, {
        number: season.number,
        name: season.name || `Season ${season.number}`,
        overview: stripHtml(season.summary),
        poster: https(season.image?.original || season.image?.medium),
        airDate: season.premiereDate || null,
        episodes: [],
      });
    }
    for (const e of episodes) {
      if (e.number == null) continue;
      if (!seasonsById.has(e.season)) {
        seasonsById.set(e.season, { number: e.season, name: `Season ${e.season}`, overview: '', poster: null, airDate: null, episodes: [] });
      }
      seasonsById.get(e.season).episodes.push({
        season: e.season,
        episode: e.number,
        title: e.name,
        overview: stripHtml(e.summary),
        still: https(e.image?.medium),
        airDate: e.airdate || null,
        runtime: e.runtime || null,
        rating: e.rating?.average || null,
      });
    }
    const images = s._embedded?.images ?? [];
    const background = images.find((i) => i.type === 'background' && i.main) || images.find((i) => i.type === 'background');
    return {
      provider: 'tvmaze',
      providerId: String(s.id),
      imdbId: s.externals?.imdb || null,
      title: s.name,
      year: yearOf(s.premiered),
      endYear: s.status === 'Ended' ? yearOf(s.ended) : null,
      status: s.status || null,
      overview: stripHtml(s.summary),
      poster: https(s.image?.original || s.image?.medium),
      backdrop: https(background?.resolutions?.original?.url),
      genres: s.genres ?? [],
      rating: s.rating?.average ?? null,
      runtime: s.averageRuntime || s.runtime || null,
      network: s.network?.name || s.webChannel?.name || null,
      cast: (s._embedded?.cast ?? []).slice(0, 15).map((c) => ({
        name: c.person?.name,
        character: c.character?.name || '',
        photo: https(c.person?.image?.medium),
      })),
      seasons: [...seasonsById.values()].filter((x) => x.episodes.length).sort((a, b) => a.number - b.number),
      fetchedAt: Date.now(),
    };
  }
}
