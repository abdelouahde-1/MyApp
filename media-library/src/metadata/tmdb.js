// The Movie Database (themoviedb.org): movies and series. Needs a free API key.
import { getJson } from './http.js';
import { bestMatch } from './match.js';

const API = process.env.TMDB_API_BASE || 'https://api.themoviedb.org/3';
const IMG = process.env.TMDB_IMAGE_BASE || 'https://image.tmdb.org/t/p';

const img = (p, size) => (p ? `${IMG}/${size}${p}` : null);
const yearOf = (d) => (d && /^\d{4}/.test(d) ? Number(d.slice(0, 4)) : null);

export class Tmdb {
  constructor(apiKey, language = 'en-US') {
    this.apiKey = apiKey.trim();
    this.language = language;
    // v4 "API Read Access Token" (a long JWT) goes in a header; the v3 "API Key" goes in the URL.
    this.useBearer = this.apiKey.length > 40;
  }

  get name() {
    return 'tmdb';
  }

  request(pathname, params = {}) {
    const url = new URL(API + pathname);
    if (!this.useBearer) url.searchParams.set('api_key', this.apiKey);
    url.searchParams.set('language', this.language);
    for (const [k, v] of Object.entries(params)) if (v !== undefined && v !== null && v !== '') url.searchParams.set(k, v);
    return getJson(url.toString(), {
      headers: this.useBearer ? { Authorization: `Bearer ${this.apiKey}` } : {},
      maxConcurrent: 6,
    });
  }

  async testKey() {
    const r = await this.request('/configuration');
    return Boolean(r);
  }

  // ------------------------------------------------------------ movies
  async searchMovies(query, year) {
    const r = await this.request('/search/movie', { query, year, include_adult: 'false' });
    let results = r?.results ?? [];
    if (!results.length && year) results = (await this.request('/search/movie', { query }))?.results ?? [];
    return results.map((m) => ({
      provider: 'tmdb',
      id: String(m.id),
      title: m.title,
      year: yearOf(m.release_date),
      overview: m.overview,
      poster: img(m.poster_path, 'w342'),
      _raw: m,
    }));
  }

  async findMovie(title, year) {
    const results = await this.searchMovies(title, year);
    const best = bestMatch(results, title, year, (r) => [r.title, r._raw.original_title], (r) => r.year, (r) => r._raw.popularity);
    return best ? this.movieDetails(best.id) : null;
  }

  async movieDetails(id) {
    const m = await this.request(`/movie/${id}`, { append_to_response: 'credits,release_dates,videos' });
    if (!m) return null;
    const usRelease = m.release_dates?.results?.find((r) => r.iso_3166_1 === 'US');
    const certification = usRelease?.release_dates?.find((d) => d.certification)?.certification || null;
    const trailer = m.videos?.results?.find((v) => v.site === 'YouTube' && v.type === 'Trailer');
    return {
      provider: 'tmdb',
      providerId: String(m.id),
      imdbId: m.imdb_id || null,
      title: m.title,
      originalTitle: m.original_title,
      year: yearOf(m.release_date),
      releaseDate: m.release_date || null,
      tagline: m.tagline || null,
      overview: m.overview || '',
      poster: img(m.poster_path, 'w500'),
      backdrop: img(m.backdrop_path, 'w1280'),
      genres: (m.genres ?? []).map((g) => g.name),
      rating: m.vote_average ? Math.round(m.vote_average * 10) / 10 : null,
      runtime: m.runtime || null,
      certification,
      director: m.credits?.crew?.filter((c) => c.job === 'Director').map((c) => c.name).join(', ') || null,
      cast: castOf(m.credits),
      trailer: trailer ? `https://www.youtube.com/watch?v=${trailer.key}` : null,
      fetchedAt: Date.now(),
    };
  }

  // ------------------------------------------------------------ series
  async searchShows(query, year) {
    const r = await this.request('/search/tv', { query, first_air_date_year: year });
    let results = r?.results ?? [];
    if (!results.length && year) results = (await this.request('/search/tv', { query }))?.results ?? [];
    return results.map((s) => ({
      provider: 'tmdb',
      id: String(s.id),
      title: s.name,
      year: yearOf(s.first_air_date),
      overview: s.overview,
      poster: img(s.poster_path, 'w342'),
      _raw: s,
    }));
  }

  async findShow(title, year) {
    const results = await this.searchShows(title, year);
    const best = bestMatch(results, title, year, (r) => [r.title, r._raw.original_name], (r) => r.year, (r) => r._raw.popularity);
    return best ? this.showDetails(best.id) : null;
  }

  async showDetails(id) {
    const s = await this.request(`/tv/${id}`, { append_to_response: 'aggregate_credits,content_ratings' });
    if (!s) return null;
    const seasons = await Promise.all(
      (s.seasons ?? []).map(async (season) => {
        const full = await this.request(`/tv/${id}/season/${season.season_number}`);
        return {
          number: season.season_number,
          name: season.name,
          overview: full?.overview || season.overview || '',
          poster: img(full?.poster_path ?? season.poster_path, 'w342'),
          airDate: season.air_date || null,
          episodes: (full?.episodes ?? []).map((e) => ({
            season: e.season_number,
            episode: e.episode_number,
            title: e.name,
            overview: e.overview || '',
            still: img(e.still_path, 'w300'),
            airDate: e.air_date || null,
            runtime: e.runtime || null,
            rating: e.vote_average || null,
          })),
        };
      }),
    );
    const usRating = s.content_ratings?.results?.find((r) => r.iso_3166_1 === 'US')?.rating;
    return {
      provider: 'tmdb',
      providerId: String(s.id),
      title: s.name,
      originalTitle: s.original_name,
      year: yearOf(s.first_air_date),
      endYear: s.status === 'Ended' || s.status === 'Canceled' ? yearOf(s.last_air_date) : null,
      status: s.status || null,
      overview: s.overview || '',
      tagline: s.tagline || null,
      poster: img(s.poster_path, 'w500'),
      backdrop: img(s.backdrop_path, 'w1280'),
      genres: (s.genres ?? []).map((g) => g.name),
      rating: s.vote_average ? Math.round(s.vote_average * 10) / 10 : null,
      runtime: s.episode_run_time?.[0] || null,
      certification: usRating || null,
      network: s.networks?.[0]?.name || null,
      creator: (s.created_by ?? []).map((c) => c.name).join(', ') || null,
      cast: castOf(s.aggregate_credits, true),
      seasons: seasons.sort((a, b) => a.number - b.number),
      fetchedAt: Date.now(),
    };
  }
}

function castOf(credits, aggregate = false) {
  return (credits?.cast ?? []).slice(0, 15).map((c) => ({
    name: c.name,
    character: aggregate ? c.roles?.[0]?.character || '' : c.character || '',
    photo: img(c.profile_path, 'w185'),
  }));
}
