import { Tmdb } from './tmdb.js';
import { TvMaze } from './tvmaze.js';

/** Returns the providers available with the current settings. */
export function providers(settings) {
  const tmdb = settings.tmdbApiKey?.trim() ? new Tmdb(settings.tmdbApiKey, settings.language) : null;
  const tvmaze = new TvMaze();
  return {
    tmdb,
    tvmaze,
    movie: tmdb,
    // Series: TMDB when a key is set (better artwork), TVmaze otherwise (no key needed).
    show: tmdb ?? tvmaze,
    byName: (name) => (name === 'tmdb' ? tmdb : name === 'tvmaze' ? tvmaze : null),
  };
}
