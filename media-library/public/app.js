import { $, $$, esc, api, toast, icons, formatRuntime, formatSize, formatDate, hueFor } from './util.js';
import { openPlayer, closePlayer } from './player.js';

const app = $('#app');
const state = { library: null, lastHash: '#/', scanWasRunning: false };

// ---------------------------------------------------------------- data

async function loadLibrary() {
  state.library = await api('/api/library');
  updateScanPill(state.library.scan);
  return state.library;
}

const itemsOf = (type) => state.library.items.filter((i) => !type || i.type === type);

let pollTimer = null;
function watchScan() {
  clearTimeout(pollTimer);
  pollTimer = setTimeout(async () => {
    try {
      const scan = await api('/api/scan');
      updateScanPill(scan);
      if (scan.running) {
        state.scanWasRunning = true;
        // Show new posters as they arrive.
        if (scan.phase === 'metadata' && scan.done % 5 === 0) await refreshCurrent();
        watchScan();
      } else if (state.scanWasRunning) {
        state.scanWasRunning = false;
        await refreshCurrent();
        toast(scan.message || 'Library updated');
      }
    } catch {
      watchScan();
    }
  }, 1500);
}

async function refreshCurrent() {
  await loadLibrary();
  // Don't re-render pages where the user might be typing or watching.
  const h = location.hash;
  if (!h.startsWith('#/watch') && !h.startsWith('#/settings') && !closeActiveModal) render();
  if (h.startsWith('#/settings')) renderScanStatus();
}

function updateScanPill(scan) {
  const pill = $('#scan-pill');
  if (scan?.running) {
    pill.hidden = false;
    pill.innerHTML = `<span>${scan.phase === 'metadata' ? `Getting info ${scan.done}/${scan.total}` : 'Scanning…'}</span>`;
    if (!state.scanWasRunning) {
      state.scanWasRunning = true;
      watchScan();
    }
  } else {
    pill.hidden = true;
  }
}

// ---------------------------------------------------------------- components

function posterHtml(item, { label = true, flags = true } = {}) {
  const hue = hueFor(item.title);
  const fallback = `<div class="poster-fallback" style="--c1:hsl(${hue} 45% 28%);--c2:hsl(${(hue + 40) % 360} 35% 10%)"><strong>${esc(item.title)}</strong><span>${esc(item.year ?? '')}</span></div>`;
  const img = item.poster ? `<img src="${esc(item.poster)}" alt="" loading="lazy" onerror="this.remove()">` : '';
  let flag = '';
  if (flags) {
    if (item.type === 'show' && item.counts?.missing) flag = `<span class="flag missing">${item.counts.missing} missing</span>`;
    else if (Date.now() - item.addedAt < 7 * 864e5 && !item.watched) flag = '<span class="flag new">NEW</span>';
    if (item.watched) flag += `<span class="flag watched" title="Watched">${icons.check}</span>`;
  }
  return `
    <a class="card" href="#/title/${item.id}" title="${esc(item.title)}">
      <div class="poster">${fallback}${img}${flag}</div>
      ${label ? `<div class="card-label">${esc(item.title)}</div><div class="card-sub">${cardSub(item)}</div>` : ''}
    </a>`;
}

function cardSub(item) {
  const bits = [item.year];
  if (item.type === 'show') bits.push(item.seasonCount ? `${item.seasonCount} season${item.seasonCount > 1 ? 's' : ''}` : 'Series');
  else if (item.runtime) bits.push(formatRuntime(item.runtime));
  return esc(bits.filter(Boolean).join(' · '));
}

function continueCard(entry) {
  const { item, episode, progress, fileId } = entry;
  const pct = progress?.duration ? Math.min(100, (progress.position / progress.duration) * 100) : 0;
  const image = episode?.still || item.backdrop || item.poster;
  const hue = hueFor(item.title);
  const sub = episode ? `S${episode.season}:E${episode.episode} ${episode.title}${progress ? '' : ' · Up next'}` : pct ? `${Math.round(pct)}% watched` : '';
  return `
    <a class="card wide-card" href="#/watch/${fileId}${progress?.position ? `?t=${Math.floor(progress.position)}` : ''}" title="${esc(item.title)}">
      <div class="poster" style="background:linear-gradient(135deg,hsl(${hue} 40% 25%),#111)">
        ${image ? `<img src="${esc(image)}" alt="" loading="lazy" onerror="this.remove()">` : ''}
        <div class="play-hover">${icons.play}</div>
        <div class="wide-overlay"><strong>${esc(item.title)}</strong><span>${esc(sub)}</span></div>
        ${pct ? `<div class="progress"><i style="width:${pct}%"></i></div>` : ''}
      </div>
    </a>`;
}

function rowHtml(title, cardsHtml, link) {
  if (!cardsHtml) return '';
  return `
    <section class="row">
      <h2 class="row-title">${esc(title)}${link ? ` <a href="${link}">Explore all ›</a>` : ''}</h2>
      <div class="row-viewport">
        <button class="row-arrow left" aria-label="Scroll left" data-scroll="-1">‹</button>
        <div class="row-track">${cardsHtml}</div>
        <button class="row-arrow right" aria-label="Scroll right" data-scroll="1">›</button>
      </div>
    </section>`;
}

function metaLine(item) {
  const bits = [];
  if (item.rating) bits.push(`<span class="rating">★ ${item.rating.toFixed(1)}</span>`);
  if (item.year) bits.push(`<span>${item.year}${item.type === 'show' && item.endYear > item.year ? `–${item.endYear}` : ''}</span>`);
  if (item.certification) bits.push(`<span class="badge">${esc(item.certification)}</span>`);
  if (item.type === 'movie' && item.runtime) bits.push(`<span>${formatRuntime(item.runtime)}</span>`);
  if (item.type === 'show' && item.seasonCount) bits.push(`<span>${item.seasonCount} Season${item.seasonCount > 1 ? 's' : ''}</span>`);
  if (item.genres?.length) bits.push(`<span>${esc(item.genres.slice(0, 3).join(' · '))}</span>`);
  return bits.join('');
}

// ---------------------------------------------------------------- pages

function renderWelcome() {
  app.innerHTML = `
    <div class="page welcome">
      <h1>Your movies. Your series. One place.</h1>
      <p>Point Marquee at the folders where you keep your movies and series. It sorts them, finds posters and info online, and tracks the episodes you're missing.</p>
      <a class="btn btn-accent" href="#/settings">${icons.folder} Add your folders</a>
    </div>`;
}

function renderHome() {
  const lib = state.library;
  if (!lib.configured) return renderWelcome();
  const items = lib.items;
  if (!items.length) {
    app.innerHTML = `<div class="page welcome"><h1>No videos found yet</h1>
      <p>${lib.scan.running ? 'Scanning your folders…' : 'Nothing was found in your library folders. Check the folders in Settings.'}</p>
      <a class="btn btn-ghost" href="#/settings">Open settings</a></div>`;
    return;
  }

  // Hero: something with artwork, preferring things not watched yet.
  const withArt = items.filter((i) => i.backdrop && i.overview);
  const pool = withArt.filter((i) => !i.watched).length ? withArt.filter((i) => !i.watched) : withArt.length ? withArt : items;
  const daySeed = Math.floor(Date.now() / 36e5); // changes hourly
  const hero = pool[daySeed % pool.length];

  const byAdded = [...items].sort((a, b) => b.addedAt - a.addedAt);
  const movies = itemsOf('movie').sort((a, b) => a.title.localeCompare(b.title));
  const shows = itemsOf('show').sort((a, b) => a.title.localeCompare(b.title));
  const topRated = items.filter((i) => i.rating >= 7.5).sort((a, b) => b.rating - a.rating);
  const missing = shows.filter((s) => s.counts?.missing).sort((a, b) => b.counts.missing - a.counts.missing);

  const genreCounts = new Map();
  for (const i of items) for (const g of i.genres) genreCounts.set(g, (genreCounts.get(g) ?? 0) + 1);
  const genres = [...genreCounts].filter(([, n]) => n >= 3).sort((a, b) => b[1] - a[1]).slice(0, 8).map(([g]) => g);

  const cards = (list) => list.map((i) => posterHtml(i)).join('');
  app.innerHTML = `
    ${heroHtml(hero)}
    <div class="rows">
      ${rowHtml('Continue Watching', lib.continueWatching.map(continueCard).join(''))}
      ${rowHtml('Recently Added', cards(byAdded.slice(0, 30)))}
      ${rowHtml('Movies', cards(movies.slice(0, 40)), movies.length > 0 ? '#/movies' : null)}
      ${rowHtml('Series', cards(shows.slice(0, 40)), shows.length > 0 ? '#/series' : null)}
      ${rowHtml('Top Rated', cards(topRated.slice(0, 30)))}
      ${genres.map((g) => rowHtml(g, cards(items.filter((i) => i.genres.includes(g)).slice(0, 30)), `#/browse?genre=${encodeURIComponent(g)}`)).join('')}
      ${rowHtml('Series With Missing Episodes', cards(missing), '#/series?missing=1')}
    </div>`;
}

function heroHtml(item) {
  if (!item) return '<div style="height:90px"></div>';
  return `
    <section class="hero">
      <div class="hero-bg" style="${item.backdrop ? `background-image:url('${esc(item.backdrop)}')` : `background:linear-gradient(120deg,hsl(${hueFor(item.title)} 40% 22%),#141414)`}"></div>
      <div class="hero-content">
        <h1 class="hero-title">${esc(item.title)}</h1>
        <div class="hero-meta">${metaLine(item)}</div>
        <p class="hero-overview">${esc(item.overview)}</p>
        <div class="hero-actions">
          <button class="btn btn-play" data-play-item="${item.id}">${icons.play} Play</button>
          <a class="btn btn-ghost" href="#/title/${item.id}">${icons.info} More Info</a>
        </div>
      </div>
    </section>`;
}

function renderBrowse(type, params) {
  const title = type === 'movie' ? 'Movies' : type === 'show' ? 'Series' : params.get('genre') || 'Browse';
  let list = itemsOf(type);
  const genre = params.get('genre') || '';
  const sort = params.get('sort') || (type ? 'title' : 'added');
  const missingOnly = params.get('missing') === '1';
  const unwatched = params.get('unwatched') === '1';
  if (genre) list = list.filter((i) => i.genres.includes(genre));
  if (missingOnly) list = list.filter((i) => i.counts?.missing);
  if (unwatched) list = list.filter((i) => !i.watched);
  const sorters = {
    title: (a, b) => a.title.localeCompare(b.title),
    added: (a, b) => b.addedAt - a.addedAt,
    year: (a, b) => (b.year ?? 0) - (a.year ?? 0),
    rating: (a, b) => (b.rating ?? 0) - (a.rating ?? 0),
  };
  list.sort(sorters[sort] ?? sorters.title);
  const allGenres = [...new Set(itemsOf(type).flatMap((i) => i.genres))].sort();
  const route = type === 'movie' ? '#/movies' : type === 'show' ? '#/series' : '#/browse';
  const link = (changes) => {
    const p = new URLSearchParams(params);
    for (const [k, v] of Object.entries(changes)) v ? p.set(k, v) : p.delete(k);
    const s = p.toString();
    return route + (s ? `?${s}` : '');
  };
  app.innerHTML = `
    <div class="page">
      <div class="page-head">
        <h1>${esc(title)}</h1>
        <div class="filters">
          <select class="select" data-link-select aria-label="Genre">
            <option value="${link({ genre: '' })}">All genres</option>
            ${allGenres.map((g) => `<option value="${esc(link({ genre: g }))}" ${g === genre ? 'selected' : ''}>${esc(g)}</option>`).join('')}
          </select>
          <select class="select" data-link-select aria-label="Sort">
            ${[['title', 'A–Z'], ['added', 'Recently added'], ['year', 'Newest'], ['rating', 'Top rated']]
              .map(([k, l]) => `<option value="${esc(link({ sort: k }))}" ${k === sort ? 'selected' : ''}>${l}</option>`).join('')}
          </select>
          ${type === 'show' ? `<a class="chip ${missingOnly ? 'on' : ''}" href="${esc(link({ missing: missingOnly ? '' : '1' }))}">Missing episodes</a>` : ''}
          ${type === 'movie' ? `<a class="chip ${unwatched ? 'on' : ''}" href="${esc(link({ unwatched: unwatched ? '' : '1' }))}">Not watched</a>` : ''}
        </div>
      </div>
      ${list.length ? `<div class="grid">${list.map((i) => posterHtml(i)).join('')}</div>` : '<p class="empty">Nothing here.</p>'}
    </div>`;
}

function renderSearch(q) {
  const query = q.trim().toLowerCase();
  const list = query
    ? state.library.items.filter((i) => [i.title, i.overview, ...i.genres, String(i.year ?? '')].join(' ').toLowerCase().includes(query))
    : [];
  app.innerHTML = `
    <div class="page">
      <div class="page-head"><h1>${query ? `Results for “${esc(q)}”` : 'Search'}</h1></div>
      ${list.length ? `<div class="grid">${list.map((i) => posterHtml(i)).join('')}</div>` : `<p class="empty">${query ? 'No titles match your search.' : 'Type to search your library.'}</p>`}
    </div>`;
}

// ---------------------------------------------------------------- details

let detailState = { id: null, season: null, filter: 'all' };

async function renderDetail(id) {
  let item;
  try {
    item = await api(`/api/items/${id}`);
  } catch (err) {
    app.innerHTML = `<div class="page"><p class="empty">${esc(err.message)}</p></div>`;
    return;
  }
  if (detailState.id !== id) detailState = { id, season: null, filter: 'all' };
  const isShow = item.type === 'show';

  let playBtn = '';
  if (isShow) {
    const up = item.nextUp;
    if (up) {
      const label = up.resume ? `Resume S${up.season}:E${up.episode}` : `Play S${up.season}:E${up.episode}`;
      playBtn = `<a class="btn btn-play" href="#/watch/${up.fileId}${up.resume && up.progress ? `?t=${Math.floor(up.progress.position)}` : ''}">${icons.play} ${label}</a>`;
    }
  } else if (item.files.length) {
    const f = item.files.find((x) => x.progress && !x.progress.watched && x.progress.position > 30);
    playBtn = f
      ? `<a class="btn btn-play" href="#/watch/${f.id}?t=${Math.floor(f.progress.position)}">${icons.play} Resume</a>
         <a class="btn btn-ghost" href="#/watch/${f.id}?t=0">Play from start</a>`
      : `<a class="btn btn-play" href="#/watch/${item.files[0].id}">${icons.play} Play</a>`;
  }
  const allFileIds = isShow
    ? item.seasons.flatMap((s) => s.episodes).filter((e) => e.fileId).map((e) => e.fileId)
    : item.files.map((f) => f.id);

  const facts = [];
  if (item.director) facts.push(`<div><b>Director:</b> ${esc(item.director)}</div>`);
  if (item.creator) facts.push(`<div><b>Created by:</b> ${esc(item.creator)}</div>`);
  if (item.cast.length) facts.push(`<div><b>Starring:</b> ${esc(item.cast.slice(0, 4).map((c) => c.name).join(', '))}</div>`);
  if (item.network) facts.push(`<div><b>Network:</b> ${esc(item.network)}${item.status ? ` · ${esc(item.status)}` : ''}</div>`);
  if (isShow && item.counts) {
    const c = item.counts;
    facts.push(`<div><b>On disk:</b> ${c.available} episode${c.available === 1 ? '' : 's'}${c.missing ? ` · <span style="color:var(--missing)">${c.missing} missing</span>` : ''}${c.upcoming ? ` · ${c.upcoming} not aired yet` : ''}</div>`);
  }

  let notice = '';
  if (!item.matched) {
    notice = item.type === 'movie' && !state.library.hasTmdbKey
      ? `<p class="notice">No online info yet. Add a free TMDB API key in <a href="#/settings" style="text-decoration:underline">Settings</a> to get the poster, summary and cast.</p>`
      : `<p class="notice">Couldn't find this title online${item.metaError ? ` (${esc(item.metaError)})` : ''}. Use <b>Fix match</b> to search for it by name.<br><small>Read from disk as “${esc(item.parsed.title)}”${item.parsed.year ? ` (${item.parsed.year})` : ''}.</small></p>`;
  }

  app.innerHTML = `
    <section class="detail-hero">
      <div class="hero-bg" style="${item.backdrop ? `background-image:url('${esc(item.backdrop)}')` : `background:linear-gradient(120deg,hsl(${hueFor(item.title)} 40% 20%),#141414)`}"></div>
      <div class="detail-inner">
        ${posterHtml(item, { label: false, flags: false }).replace('<a class="card"', '<div class="card" style="cursor:default;transform:none"').replace(/<\/a>\s*$/, '</div>')}
        <div>
          <h1 class="detail-title">${esc(item.title)}</h1>
          ${item.originalTitle && item.originalTitle !== item.title ? `<p class="detail-original">${esc(item.originalTitle)}</p>` : ''}
          <div class="hero-meta">${metaLine(item)}</div>
          ${item.tagline ? `<p class="tagline">${esc(item.tagline)}</p>` : ''}
          <p class="detail-overview">${esc(item.overview || '')}</p>
          <div class="facts">${facts.join('')}</div>
          <div class="detail-actions">
            ${playBtn}
            ${allFileIds.length ? `<button class="round-btn ${item.watched ? 'on' : ''}" title="${item.watched ? 'Mark as not watched' : 'Mark all as watched'}" data-watched='${JSON.stringify({ ids: allFileIds, watched: !item.watched })}'>${icons.check}</button>` : ''}
            ${item.trailer ? `<a class="round-btn" href="${esc(item.trailer)}" target="_blank" rel="noopener" title="Watch trailer on YouTube">${icons.external}</a>` : ''}
            <button class="round-btn" title="Fix match: choose the right title" data-fix-match>${icons.edit}</button>
            <button class="round-btn" title="Download the info again" data-refresh-item>${icons.refresh}</button>
          </div>
          ${notice}
        </div>
      </div>
    </section>
    ${isShow ? episodesSection(item) : filesSection(item)}
    ${item.cast.length ? `
      <section class="section">
        <h2>Cast</h2>
        <div class="cast">${item.cast.map((c) => `
          <div class="person">
            <div class="face">${c.photo ? `<img src="${esc(c.photo)}" alt="" loading="lazy" onerror="this.remove()">` : esc(c.name?.[0] ?? '')}</div>
            <div>${esc(c.name)}</div><span>${esc(c.character)}</span>
          </div>`).join('')}
        </div>
      </section>` : ''}`;

  app.onclick = async (e) => {
    const t = e.target.closest('[data-fix-match],[data-refresh-item],[data-episode],[data-ep-watched],[data-open-file]');
    if (!t) return;
    if (t.matches('[data-fix-match]')) openMatchModal(item);
    else if (t.matches('[data-refresh-item]')) {
      t.disabled = true;
      toast('Downloading info…');
      try {
        await api(`/api/items/${id}/refresh`, { method: 'POST', body: {} });
        await loadLibrary();
        renderDetail(id);
        toast('Info updated');
      } catch (err) {
        toast(err.message, { error: true });
      }
    } else if (t.matches('[data-ep-watched]')) {
      e.stopPropagation();
      const { ids, watched } = JSON.parse(t.dataset.epWatched);
      await api('/api/watched', { method: 'POST', body: { fileIds: ids, watched } });
      await loadLibrary();
      renderDetail(id);
    } else if (t.matches('[data-open-file]')) {
      e.stopPropagation();
      await api(`/api/files/${t.dataset.openFile}/open`, { method: 'POST', body: { action: t.dataset.action } });
      toast(t.dataset.action === 'folder' ? 'Opened the folder' : 'Opened in your default video player');
    } else if (t.matches('[data-episode]') && t.dataset.episode) {
      location.hash = `#/watch/${t.dataset.episode}${t.dataset.resume ? `?t=${t.dataset.resume}` : ''}`;
    }
  };
  app.onchange = (e) => {
    if (e.target.matches('[data-season-select]')) {
      detailState.season = Number(e.target.value);
      renderDetail(id);
    }
  };
  $$('[data-ep-filter]').forEach((b) =>
    b.addEventListener('click', () => {
      detailState.filter = b.dataset.epFilter;
      renderDetail(id);
    }),
  );
}

function episodesSection(item) {
  const seasons = item.seasons;
  if (!seasons.length) return '<section class="section"><p class="empty">No episodes found.</p></section>';
  if (detailState.season === null || !seasons.some((s) => s.number === detailState.season)) {
    // Open the season of the next episode to watch, else the first real season.
    detailState.season = item.nextUp?.season ?? seasons.find((s) => s.number > 0)?.number ?? seasons[0].number;
  }
  const season = seasons.find((s) => s.number === detailState.season);
  const f = detailState.filter;
  const episodes = season.episodes.filter((e) => f === 'all' || (f === 'missing' ? e.status === 'missing' : e.status === 'available'));
  const c = season.counts;
  const seasonLabel = (s) => `${s.name}${s.counts.missing ? ` (${s.counts.missing} missing)` : ''}`;

  return `
    <section class="section">
      <div class="season-bar">
        ${seasons.length > 1
          ? `<select class="select" data-season-select aria-label="Season">${seasons.map((s) => `<option value="${s.number}" ${s.number === season.number ? 'selected' : ''}>${esc(seasonLabel(s))}</option>`).join('')}</select>`
          : `<h2 style="margin:0">${esc(season.name)}</h2>`}
        <div class="season-stats">
          <span>${c.available} of ${season.episodes.filter((e) => e.status !== 'upcoming').length} on disk</span>
          ${c.missing ? `<span class="missing">${c.missing} missing</span>` : ''}
          ${c.upcoming ? `<span class="upcoming">${c.upcoming} not aired yet</span>` : ''}
        </div>
        <div class="filters" style="margin-left:auto">
          ${[['all', 'All'], ['available', 'On disk'], ['missing', 'Missing']].map(([k, l]) => `<button class="chip ${f === k ? 'on' : ''}" data-ep-filter="${k}">${l}</button>`).join('')}
        </div>
      </div>
      ${season.overview ? `<p class="detail-overview" style="color:var(--muted);font-size:.95rem">${esc(season.overview)}</p>` : ''}
      <div class="episodes">
        ${episodes.map((e) => episodeRow(e, item)).join('') || '<p class="empty">No episodes match this filter.</p>'}
      </div>
    </section>`;
}

function episodeRow(e, show) {
  const p = e.progress;
  const pct = p?.duration && !p.watched ? (p.position / p.duration) * 100 : 0;
  const playable = e.status === 'available' && e.fileId;
  let status = '';
  if (e.status === 'missing') status = `<span class="status missing">${e.guessed ? 'Missing?' : 'Missing'}</span>`;
  else if (e.status === 'upcoming') status = `<span class="status upcoming">${e.airDate ? `Airs ${formatDate(e.airDate)}` : 'Not aired yet'}</span>`;
  else if (e.status === 'not-owned') status = '<span class="status not-owned">Not in library</span>';
  else if (p?.watched) status = '<span class="status watched">Watched</span>';
  if (e.notInOnlineList) status += '<span class="status extra">Not in online episode list</span>';
  const meta = [e.runtime ? formatRuntime(e.runtime) : '', e.status !== 'upcoming' && e.airDate ? formatDate(e.airDate) : ''].filter(Boolean).join(' · ');
  const hue = hueFor(show.title + e.episode);
  return `
    <div class="episode ${e.status}" ${playable ? `data-episode="${e.fileId}" ${pct ? `data-resume="${Math.floor(p.position)}"` : ''} tabindex="0" role="button"` : ''}>
      <div class="ep-num">${e.unsorted ? '•' : e.episode}</div>
      <div class="ep-thumb" style="background:linear-gradient(135deg,hsl(${hue} 30% 22%),#111)">
        ${e.still ? `<img src="${esc(e.still)}" alt="" loading="lazy" onerror="this.remove()">` : ''}
        ${playable ? `<div class="play-hover">${icons.play}</div>` : ''}
        ${pct ? `<div class="progress"><i style="width:${pct}%"></i></div>` : ''}
      </div>
      <div>
        <div class="ep-head">
          <div class="ep-title">${e.unsorted ? '' : `${e.episode}. `}${esc(e.title)}${status}</div>
          <div class="ep-meta">${esc(meta)}</div>
        </div>
        ${e.overview ? `<p class="ep-overview">${esc(e.overview)}</p>` : ''}
        ${playable ? `<div class="ep-actions">
          <button class="link-btn" data-ep-watched='${JSON.stringify({ ids: [e.fileId, ...e.alternateFileIds], watched: !p?.watched })}'>${p?.watched ? 'Mark as not watched' : 'Mark as watched'}</button>
          <button class="link-btn" data-open-file="${e.fileId}" data-action="play">Open in another player</button>
        </div>` : ''}
      </div>
    </div>`;
}

function filesSection(item) {
  if (!item.files.length) return '';
  return `
    <section class="section">
      <h2>${item.files.length > 1 ? 'Files' : 'File'}</h2>
      <div class="files">
        ${item.files.map((f) => `
          <div class="file-row">
            <code>${esc(f.path)}</code>
            <span>${formatSize(f.size)}</span>
            <a class="btn btn-small btn-ghost" href="#/watch/${f.id}">${icons.play} ${f.part ? `Part ${f.part}` : 'Play'}</a>
            <button class="btn btn-small btn-ghost" data-open-file="${f.id}" data-action="play" title="Open with your computer's default video player (VLC, etc.)">${icons.external} Other player</button>
            <button class="btn btn-small btn-ghost" data-open-file="${f.id}" data-action="folder">${icons.folder} Show in folder</button>
          </div>`).join('')}
      </div>
    </section>`;
}

// ---------------------------------------------------------------- modals

let closeActiveModal = null;

function openModal(title, bodyHtml, { wide = false } = {}) {
  closeActiveModal?.();
  const root = $('#modal-root');
  root.innerHTML = `
    <div class="modal-backdrop">
      <div class="modal" role="dialog" aria-modal="true" aria-label="${esc(title)}" ${wide ? 'style="width:min(1000px,100%)"' : ''}>
        <div class="modal-head"><h2>${esc(title)}</h2><button class="modal-close" aria-label="Close">×</button></div>
        <div class="modal-body">${bodyHtml}</div>
      </div>
    </div>`;
  const backdrop = $('.modal-backdrop', root);
  const close = () => {
    root.innerHTML = '';
    document.removeEventListener('keydown', onKey);
    closeActiveModal = null;
  };
  closeActiveModal = close;
  const onKey = (e) => e.key === 'Escape' && close();
  document.addEventListener('keydown', onKey);
  backdrop.addEventListener('mousedown', (e) => e.target === backdrop && close());
  $('.modal-close', root).addEventListener('click', close);
  return { el: $('.modal-body', root), close };
}

function openMatchModal(item) {
  const type = item.type === 'movie' ? 'movie' : 'show';
  const { el, close } = openModal(`Fix match: ${item.title}`, `
    <form class="match-form">
      <input class="input" name="q" value="${esc(item.parsed.title)}" placeholder="Title" required>
      <input class="input" name="year" value="${esc(item.parsed.year ?? '')}" placeholder="Year" inputmode="numeric" style="flex:0 0 90px">
      <button class="btn btn-accent btn-small">Search</button>
    </form>
    <div class="match-results"><p class="empty">Search for the right title, then click it.</p></div>
    <div style="margin-top:18px;display:flex;gap:16px;flex-wrap:wrap">
      ${item.matchLocked ? '<button class="link-btn" data-reset>Go back to automatic matching</button>' : ''}
      ${item.matched ? '<button class="link-btn" data-none>Remove online info for this title</button>' : ''}
    </div>`, { wide: true });
  const results = $('.match-results', el);
  const form = $('form', el);
  const search = async () => {
    results.innerHTML = '<div class="spinner" style="margin:20px auto"></div>';
    try {
      const list = await api(`/api/search-online?type=${type}&q=${encodeURIComponent(form.q.value)}&year=${encodeURIComponent(form.year.value)}`);
      results.innerHTML = list.length
        ? list.map((r) => `
          <button class="card" style="background:none;border:0;padding:0;text-align:left" data-provider="${r.provider}" data-pid="${esc(r.id)}">
            ${posterHtml({ ...r, type, genres: [], addedAt: 0 }, { label: false, flags: false }).replace(/^\s*<a[^>]*>/, '').replace(/<\/a>\s*$/, '')}
            <div class="card-label">${esc(r.title)}</div>
            <div class="card-sub">${esc(r.year ?? '')} <span class="provider-tag">${r.provider === 'tmdb' ? 'TMDB' : 'TVmaze'}</span></div>
          </button>`).join('')
        : '<p class="empty">No results. Try a shorter title or remove the year.</p>';
    } catch (err) {
      results.innerHTML = `<p class="empty">${esc(err.message)}</p>`;
    }
  };
  form.addEventListener('submit', (e) => {
    e.preventDefault();
    search();
  });
  const apply = async (body) => {
    results.innerHTML = '<div class="spinner" style="margin:20px auto"></div>';
    try {
      await api(`/api/items/${item.id}/match`, { method: 'POST', body });
      close();
      await loadLibrary();
      renderDetail(item.id);
      toast('Updated');
    } catch (err) {
      toast(err.message, { error: true });
    }
  };
  el.addEventListener('click', (e) => {
    const card = e.target.closest('[data-pid]');
    if (card) apply({ provider: card.dataset.provider, providerId: card.dataset.pid });
    if (e.target.closest('[data-reset]')) apply({ reset: true });
    if (e.target.closest('[data-none]')) apply({ none: true });
  });
  search();
}

function openFolderPicker(onPick) {
  const { el, close } = openModal('Choose a folder', `
    <div class="dir-path"><input class="input" placeholder="Type or paste a folder path"><button class="btn btn-small btn-ghost" data-go>Go</button></div>
    <div class="dir-list"></div>
    <div style="display:flex;justify-content:space-between;align-items:center;margin-top:14px;gap:10px;flex-wrap:wrap">
      <small style="color:var(--muted)" data-current></small>
      <button class="btn btn-accent btn-small" data-choose>Use this folder</button>
    </div>`);
  const input = $('input', el);
  const list = $('.dir-list', el);
  let current = '';
  const load = async (p) => {
    try {
      const r = await api(`/api/fs${p != null ? `?path=${encodeURIComponent(p)}` : ''}`);
      current = r.path;
      input.value = r.path;
      $('[data-current]', el).textContent = r.path ? '' : 'Pick a drive';
      $('[data-choose]', el).disabled = !r.path;
      list.innerHTML =
        (r.parent !== null && r.parent !== undefined ? `<button data-dir="${esc(r.parent)}">⬑ Up one level</button>` : '') +
        (r.dirs.length ? r.dirs.map((d) => `<button data-dir="${esc(d.path)}">${icons.folder} ${esc(d.name)}</button>`).join('') : '<p class="empty" style="padding:12px">No sub-folders</p>');
    } catch (err) {
      toast(err.message, { error: true });
    }
  };
  list.addEventListener('click', (e) => {
    const b = e.target.closest('[data-dir]');
    if (b) load(b.dataset.dir);
  });
  $('[data-go]', el).addEventListener('click', () => load(input.value));
  input.addEventListener('keydown', (e) => e.key === 'Enter' && load(input.value));
  $('[data-choose]', el).addEventListener('click', () => {
    onPick(current);
    close();
  });
  load(null);
}

// ---------------------------------------------------------------- settings

let settingsDraft = null;

async function renderSettings() {
  const s = await api('/api/settings');
  settingsDraft = { libraries: s.libraries.map((l) => ({ ...l })) };
  const typeOptions = (sel) => [['movies', 'Movies'], ['series', 'Series'], ['auto', 'Mixed (detect)']]
    .map(([v, l]) => `<option value="${v}" ${v === sel ? 'selected' : ''}>${l}</option>`).join('');

  const libsHtml = () => settingsDraft.libraries.length
    ? settingsDraft.libraries.map((l, i) => `
      <div class="lib-row">
        <code title="${esc(l.path)}">${esc(l.path)}</code>
        <select class="select" data-lib-type="${i}" aria-label="Folder contains">${typeOptions(l.type)}</select>
        <button class="btn btn-small btn-ghost" data-lib-remove="${i}">Remove</button>
      </div>`).join('')
    : '<p class="empty" style="padding:6px 0 14px">No folders yet.</p>';

  app.innerHTML = `
    <div class="page settings">
      <div class="page-head"><h1>Settings</h1></div>

      <section class="panel">
        <h2>Library folders</h2>
        <p>Choose what each folder holds. In <b>Series</b> folders, each show should have its own folder (for example <code>Series/Breaking Bad/Season 1/…</code>). <b>Mixed</b> tells movies and episodes apart by their names (S01E02, 1x02…).</p>
        <div data-libs>${libsHtml()}</div>
        <div style="display:flex;gap:10px;flex-wrap:wrap">
          <button class="btn btn-small btn-ghost" data-add-folder>${icons.plus} Add folder</button>
          <button class="btn btn-small btn-accent" data-save-libs>Save and scan</button>
        </div>
      </section>

      <section class="panel">
        <h2>Online info</h2>
        <p>Series info, posters and episode lists come from <b>TVmaze</b> without any setup. For <b>movies</b> (and nicer series artwork) add a free key from The Movie Database: create an account at themoviedb.org, then go to <a href="https://www.themoviedb.org/settings/api" target="_blank" rel="noopener" style="text-decoration:underline">Settings → API</a> and copy the “API Key” or “API Read Access Token”.</p>
        <label class="field"><span>TMDB API key</span>
          <div class="field-inline">
            <input class="input" name="tmdb" value="${esc(s.tmdbApiKey)}" placeholder="Paste your key here" autocomplete="off" spellcheck="false">
            <button class="btn btn-small btn-ghost" data-test-key>Test</button>
          </div>
          <small data-key-status>${s.hasTmdbKey ? 'A key is saved.' : 'No key yet: movies will show without posters.'}</small>
        </label>
        <label class="field"><span>Language for titles and summaries</span>
          <select class="select" name="language" style="max-width:260px">
            ${[['en-US', 'English'], ['fr-FR', 'Français'], ['ar-SA', 'العربية'], ['es-ES', 'Español'], ['de-DE', 'Deutsch'], ['it-IT', 'Italiano'], ['pt-BR', 'Português (BR)'], ['tr-TR', 'Türkçe'], ['nl-NL', 'Nederlands'], ['ja-JP', '日本語'], ['ko-KR', '한국어']]
              .map(([v, l]) => `<option value="${v}" ${v === s.language ? 'selected' : ''}>${l}</option>`).join('')}
          </select>
          <small>TMDB only. TVmaze is in English.</small>
        </label>
        <label class="check"><input type="checkbox" name="preferLocalArtwork" ${s.preferLocalArtwork ? 'checked' : ''}>
          <span>Use my own artwork when present<small>poster.jpg / folder.jpg / fanart.jpg next to the video files.</small></span></label>
      </section>

      <section class="panel">
        <h2>Missing episodes</h2>
        <label class="check"><input type="radio" name="missingScope" value="all" ${s.missingScope === 'all' ? 'checked' : ''}>
          <span>Every aired episode I don't have<small>Whole seasons you don't have count as missing too.</small></span></label>
        <label class="check"><input type="radio" name="missingScope" value="owned" ${s.missingScope === 'owned' ? 'checked' : ''}>
          <span>Only gaps in seasons I have<small>Seasons with no files at all are listed as “Not in library” instead.</small></span></label>
        <label class="check"><input type="checkbox" name="includeSpecials" ${s.includeSpecials ? 'checked' : ''}>
          <span>Show the “Specials” season<small>Specials are never counted as missing.</small></span></label>
      </section>

      <section class="panel">
        <h2>Library status</h2>
        <div data-scan-status></div>
        <div style="display:flex;gap:10px;flex-wrap:wrap;margin-top:14px">
          <button class="btn btn-small btn-ghost" data-scan>${icons.refresh} Scan for new files</button>
          <button class="btn btn-small btn-ghost" data-scan-force>Download all info again</button>
        </div>
      </section>

      <section class="panel">
        <h2>Playback</h2>
        <div class="status-line"><span class="dot ${s.ffmpeg ? 'ok' : 'bad'}"></span>
          ${s.ffmpeg ? 'ffmpeg found: files your browser can\'t play directly are converted while you watch.' : 'ffmpeg not found. MP4 and most MKV files will play, but some formats (AVI, DTS/AC3 sound, HEVC) need ffmpeg. Install it from ffmpeg.org and restart Marquee.'}
        </div>
        <p style="margin:12px 0 0;color:var(--dim);font-size:.85rem">Data folder: <code>${esc(s.dataDir)}</code></p>
      </section>
    </div>`;

  renderScanStatus();
  const libsEl = $('[data-libs]');
  const rerenderLibs = () => (libsEl.innerHTML = libsHtml());

  const collect = () => ({
    libraries: settingsDraft.libraries,
    tmdbApiKey: $('[name=tmdb]').value,
    language: $('[name=language]').value,
    preferLocalArtwork: $('[name=preferLocalArtwork]').checked,
    missingScope: $('[name=missingScope]:checked').value,
    includeSpecials: $('[name=includeSpecials]').checked,
  });
  const save = async (message = 'Saved') => {
    try {
      await api('/api/settings', { method: 'PUT', body: collect() });
      await loadLibrary();
      toast(message);
    } catch (err) {
      toast(err.message, { error: true });
    }
  };

  app.onclick = async (e) => {
    const t = e.target.closest('button');
    if (!t) return;
    if (t.matches('[data-add-folder]')) {
      openFolderPicker((p) => {
        if (settingsDraft.libraries.some((l) => l.path === p)) return;
        const lower = p.toLowerCase();
        const guess = /series|shows|tv|séries|serie/.test(lower) ? 'series' : /movie|film/.test(lower) ? 'movies' : 'auto';
        settingsDraft.libraries.push({ path: p, type: guess });
        rerenderLibs();
        toast('Folder added. Press “Save and scan”.');
      });
    } else if (t.matches('[data-lib-remove]')) {
      settingsDraft.libraries.splice(Number(t.dataset.libRemove), 1);
      rerenderLibs();
    } else if (t.matches('[data-save-libs]')) {
      await save('Saved. Scanning your folders…');
      watchScan();
    } else if (t.matches('[data-test-key]')) {
      const status = $('[data-key-status]');
      status.textContent = 'Testing…';
      const r = await api('/api/settings/test-key', { method: 'POST', body: { key: $('[name=tmdb]').value } }).catch((err) => ({ ok: false, error: err.message }));
      status.innerHTML = r.ok ? '<span style="color:var(--ok)">✓ The key works.</span>' : `<span style="color:var(--missing)">✗ ${esc(r.error || 'The key does not work.')}</span>`;
      if (r.ok) save('Key saved. Downloading movie info…').then(watchScan);
    } else if (t.matches('[data-scan]') || t.matches('[data-scan-force]')) {
      await api('/api/scan', { method: 'POST', body: { force: t.matches('[data-scan-force]') } });
      state.scanWasRunning = true;
      watchScan();
      renderScanStatus();
    }
  };
  app.onchange = (e) => {
    if (e.target.matches('[data-lib-type]')) {
      settingsDraft.libraries[Number(e.target.dataset.libType)].type = e.target.value;
    } else if (e.target.matches('[name=language],[name=preferLocalArtwork],[name=missingScope],[name=includeSpecials]')) {
      save();
    } else if (e.target.matches('[name=tmdb]') && e.target.value && !e.target.value.startsWith('••••')) {
      save('Key saved. Downloading movie info…').then(watchScan);
    }
  };
}

async function renderScanStatus() {
  const el = $('[data-scan-status]');
  if (!el) return;
  const scan = await api('/api/scan');
  const lib = state.library;
  const movies = lib.items.filter((i) => i.type === 'movie').length;
  const shows = lib.items.filter((i) => i.type === 'show').length;
  const unmatched = lib.items.filter((i) => !i.matched).length;
  el.innerHTML = `
    <div class="status-line"><span class="dot ${scan.running ? '' : 'ok'}"></span>
      ${scan.running ? esc(scan.message) + (scan.total ? ` (${scan.done}/${scan.total})` : '') : `${movies} movies · ${shows} series${unmatched ? ` · ${unmatched} without online info` : ''}`}
    </div>
    ${lib.scannedAt ? `<p style="margin:6px 0 0;color:var(--dim);font-size:.85rem">Last scan: ${new Date(lib.scannedAt).toLocaleString()}</p>` : ''}
    ${scan.errors.length ? `<ul class="errors">${scan.errors.slice(0, 8).map((e) => `<li>${esc(e)}</li>`).join('')}</ul>` : ''}`;
  if (scan.running) setTimeout(() => location.hash.startsWith('#/settings') && renderScanStatus(), 1500);
}

// ---------------------------------------------------------------- router

function setActiveNav(name) {
  $$('[data-nav]').forEach((a) => a.classList.toggle('active', a.dataset.nav === name));
}

async function render() {
  const hash = location.hash || '#/';
  const [pathPart, queryPart = ''] = hash.slice(1).split('?');
  const params = new URLSearchParams(queryPart);
  const parts = pathPart.split('/').filter(Boolean);

  if (parts[0] === 'watch') {
    openPlayer(parts[1], { start: params.has('t') ? Number(params.get('t')) : null, back: state.lastHash });
    return;
  }
  closePlayer();
  closeActiveModal?.();
  state.lastHash = hash;
  app.onclick = null;
  app.onchange = null;
  if (!state.library) await loadLibrary();

  const searchInput = $('#search-input');
  if (parts[0] !== 'search' && document.activeElement !== searchInput) searchInput.value = '';

  switch (parts[0]) {
    case undefined:
      setActiveNav('home');
      renderHome();
      break;
    case 'movies':
      setActiveNav('movies');
      renderBrowse('movie', params);
      break;
    case 'series':
      setActiveNav('series');
      renderBrowse('show', params);
      break;
    case 'browse':
      setActiveNav('');
      renderBrowse(null, params);
      break;
    case 'search':
      setActiveNav('');
      renderSearch(params.get('q') || '');
      break;
    case 'title':
      setActiveNav('');
      await renderDetail(parts[1]);
      break;
    case 'settings':
      setActiveNav('settings');
      await renderSettings();
      break;
    default:
      location.hash = '#/';
  }
}

window.addEventListener('hashchange', async () => {
  const wasDetail = state.lastHash.startsWith('#/title/');
  await render();
  if (!location.hash.startsWith('#/watch') && !(wasDetail && location.hash.startsWith('#/title/') && state.lastHash === location.hash)) {
    window.scrollTo(0, 0);
  }
});

// Global UI behaviour.
document.addEventListener('click', async (e) => {
  const arrow = e.target.closest('[data-scroll]');
  if (arrow) {
    const track = arrow.parentElement.querySelector('.row-track');
    track.scrollBy({ left: Number(arrow.dataset.scroll) * track.clientWidth * 0.85 });
  }
  const playItem = e.target.closest('[data-play-item]');
  if (playItem) {
    const item = await api(`/api/items/${playItem.dataset.playItem}`);
    if (item.type === 'show' && item.nextUp) location.hash = `#/watch/${item.nextUp.fileId}${item.nextUp.resume && item.nextUp.progress ? `?t=${Math.floor(item.nextUp.progress.position)}` : ''}`;
    else if (item.files?.length) {
      const f = item.files.find((x) => x.progress && !x.progress.watched) ?? item.files[0];
      location.hash = `#/watch/${f.id}${f.progress?.position ? `?t=${Math.floor(f.progress.position)}` : ''}`;
    }
  }
  const watchedBtn = e.target.closest('[data-watched]');
  if (watchedBtn) {
    const { ids, watched } = JSON.parse(watchedBtn.dataset.watched);
    await api('/api/watched', { method: 'POST', body: { fileIds: ids, watched } });
    await loadLibrary();
    render();
    toast(watched ? 'Marked as watched' : 'Marked as not watched');
  }
});
document.addEventListener('change', (e) => {
  if (e.target.matches('[data-link-select]')) location.hash = e.target.value;
});
document.addEventListener('keydown', (e) => {
  if (e.key === 'Enter' && e.target.matches('.episode[data-episode]')) e.target.click();
});

let searchTimer;
$('#search-input').addEventListener('input', (e) => {
  clearTimeout(searchTimer);
  searchTimer = setTimeout(() => {
    const q = e.target.value;
    if (q.trim()) location.hash = `#/search?q=${encodeURIComponent(q)}`;
    else if (location.hash.startsWith('#/search')) location.hash = '#/';
  }, 250);
});

window.addEventListener('scroll', () => $('#nav').classList.toggle('solid', window.scrollY > 40), { passive: true });

render();
