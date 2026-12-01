import { $, esc, api, icons, formatTime, toast } from './util.js';

// ---------------------------------------------------------------- what can this browser play?

const probeVideo = document.createElement('video');
const isFirefox = /firefox/i.test(navigator.userAgent);
const isSafari = /^((?!chrome|android).)*safari/i.test(navigator.userAgent);
const mse = (type) => (window.MediaSource?.isTypeSupported?.(type) ?? false) || probeVideo.canPlayType(type) === 'probably';

function videoCodecOk(v) {
  if (!v) return true;
  const c = v.codec;
  if (c === 'h264') {
    // 10-bit H.264 ("Hi10P") doesn't decode in browsers.
    return !/10|4:4:4|4:2:2/.test(v.profile || '') && !/10le|12le|422|444/.test(v.pixFmt || '');
  }
  if (c === 'hevc') return mse('video/mp4; codecs="hvc1.1.6.L93.B0"') || mse('video/mp4; codecs="hev1.1.6.L93.B0"');
  if (c === 'vp9') return mse('video/webm; codecs="vp9"');
  if (c === 'vp8') return mse('video/webm; codecs="vp8"');
  if (c === 'av1') return mse('video/mp4; codecs="av01.0.05M.08"');
  return false;
}

function audioCodecOk(a) {
  if (!a) return true;
  if (['aac', 'mp3', 'opus', 'vorbis'].includes(a.codec)) return true;
  if (a.codec === 'flac') return mse('audio/mp4; codecs="flac"') || !isSafari;
  if (a.codec === 'ac3' || a.codec === 'eac3') return mse(`audio/mp4; codecs="${a.codec === 'ac3' ? 'ac-3' : 'ec-3'}"`);
  return false;
}

function containerOk(container) {
  const c = container || '';
  if (/mp4|mov|m4v/.test(c)) return true;
  if (/webm|matroska|mkv/.test(c)) return !isSafari && (!/matroska|mkv/.test(c) || !isFirefox || mse('video/x-matroska'));
  return false;
}

/** direct: stream the file as-is. copy: repackage + convert sound. h264: convert the picture too. */
function decideMode(info, audioIndex) {
  const m = info.media;
  if (!info.ffmpeg) return 'direct';
  if (!m.video && !m.audio.length) return 'direct'; // not probed: try and fall back on error
  const audio = m.audio[audioIndex];
  const nonDefaultAudio = audioIndex > 0;
  if (!videoCodecOk(m.video)) return 'h264';
  if (containerOk(m.container) && audioCodecOk(audio) && !nonDefaultAudio) return 'direct';
  // VP8/VP9/AV1/HEVC can't always be copied into MP4 for every browser; H.264 always can.
  return m.video?.codec === 'h264' || m.video?.codec === 'hevc' ? 'copy' : 'h264';
}

// ---------------------------------------------------------------- player

let current = null;

export function closePlayer() {
  if (!current) return;
  current.destroy();
  current = null;
}

export async function openPlayer(fileId, { start = null, back = '#/' } = {}) {
  if (current?.fileId === fileId) return;
  closePlayer();
  const p = new Player(fileId, back);
  current = p;
  await p.init(start);
}

class Player {
  constructor(fileId, back) {
    this.fileId = fileId;
    this.back = back;
    this.offset = 0; // seconds skipped at the start of a converted stream
    this.audioIndex = 0;
    this.subtitle = null; // { source, index, label }
    this.burn = null;
    this.mode = 'direct';
    this.lastSaved = 0;
    this.destroyed = false;
    this.listeners = [];
    document.body.style.overflow = 'hidden';
    this.root = document.createElement('div');
    this.root.className = 'player ui paused';
    this.root.innerHTML = `
      <video playsinline preload="auto"></video>
      <div class="p-subs" aria-live="off"></div>
      <div class="p-center"><div class="spinner"></div></div>
      <div class="p-flash"></div>
      <div class="p-top">
        <button class="p-btn" data-act="back" title="Back (Esc)">${icons.back}</button>
        <div class="p-title"></div>
        <span class="p-mode" hidden></span>
      </div>
      <div class="p-bottom">
        <div class="p-seek">
          <div class="p-seek-track"><div class="p-buffer"></div><div class="p-played"></div><div class="p-knob"></div></div>
          <div class="p-hover-time"></div>
        </div>
        <div class="p-controls">
          <button class="p-btn" data-act="toggle" title="Play/Pause (Space)">${icons.play}</button>
          <button class="p-btn" data-act="rew" title="Back 10s (←)">${icons.rewind}</button>
          <button class="p-btn" data-act="fwd" title="Forward 10s (→)">${icons.forward}</button>
          <div class="p-volume">
            <button class="p-btn" data-act="mute" title="Mute (M)">${icons.volume}</button>
            <input type="range" min="0" max="1" step="0.05" aria-label="Volume">
          </div>
          <span class="p-time">0:00 / 0:00</span>
          <span class="p-spacer"></span>
          <button class="p-btn" data-act="next" title="Next episode (N)" hidden>${icons.next}</button>
          <div class="p-menu">
            <button class="p-btn" data-act="tracks" title="Audio & subtitles (C)">${icons.subtitles}</button>
            <div class="p-pop" hidden></div>
          </div>
          <button class="p-btn" data-act="fullscreen" title="Full screen (F)">${icons.fullscreen}</button>
        </div>
      </div>`;
    document.body.appendChild(this.root);
    this.video = $('video', this.root);
    const savedVolume = Number(localStorageGet('volume') ?? 1);
    this.video.volume = Number.isFinite(savedVolume) ? savedVolume : 1;
    this.video.muted = localStorageGet('muted') === '1';
    $('.p-volume input', this.root).value = this.video.volume;
  }

  async init(start) {
    try {
      this.info = await api(`/api/files/${this.fileId}`);
    } catch (err) {
      this.showError('This video is not in your library anymore', err.message);
      return;
    }
    if (this.destroyed) return;
    const info = this.info;
    this.duration = info.media.duration || null;
    $('.p-title', this.root).innerHTML = `<b>${esc(info.title)}</b>${info.subtitle ? `<span>${esc(info.subtitle)}</span>` : ''}`;
    document.title = `${info.title} · Marquee`;
    $('[data-act=next]', this.root).hidden = !info.next;
    this.audioIndex = Math.max(0, info.media.audio.findIndex((a) => a.default));
    this.restoreSubtitleChoice();

    let at = start;
    if (at === null && info.progress && !info.progress.watched && info.progress.position > 30) at = info.progress.position;
    this.bind();
    this.load(at || 0, decideMode(info, this.audioIndex));
  }

  // ------------------------------------------------------------ sources

  get time() {
    return this.offset + (this.video.currentTime || 0);
  }

  get totalDuration() {
    if (this.duration) return this.duration;
    const d = this.video.duration;
    return Number.isFinite(d) ? d + this.offset : 0;
  }

  async load(at, mode) {
    this.mode = mode;
    const v = this.video;
    const wasPaused = this.started && v.paused;
    const ticket = (this.loadTicket = (this.loadTicket ?? 0) + 1);
    this.showSpinner(true);
    if (mode === 'direct') {
      this.offset = 0;
      v.src = `/api/stream/${this.fileId}`;
      v.addEventListener('loadedmetadata', () => (v.currentTime = at), { once: true });
    } else {
      let start = Math.max(0, Math.floor(at));
      if (mode === 'copy' && start > 0) {
        // A copied picture starts on a keyframe: ask where, so the clock and subtitles line up.
        start = (await api(`/api/files/${this.fileId}/keyframe?t=${start}`).catch(() => ({ time: start }))).time;
        if (ticket !== this.loadTicket || this.destroyed) return;
      }
      this.offset = start;
      const q = new URLSearchParams({ t: this.offset, video: mode === 'h264' ? 'h264' : 'copy', audio: this.audioIndex });
      if (this.burn !== null) q.set('burn', this.burn);
      v.src = `/api/transcode/${this.fileId}?${q}`;
    }
    const label = { direct: '', copy: 'Converting sound', h264: 'Converting video' }[mode];
    const modeEl = $('.p-mode', this.root);
    modeEl.hidden = !label;
    modeEl.textContent = label;
    modeEl.title = label ? 'Your browser can\'t play this file as-is, so it is being converted while you watch. Seeking takes a moment.' : '';
    this.applySubtitle();
    if (!wasPaused) v.play().catch(() => this.root.classList.add('paused'));
    this.started = true;
  }

  seek(t) {
    const total = this.totalDuration;
    t = Math.max(0, total ? Math.min(t, total - 1) : t);
    if (this.mode === 'direct') {
      this.video.currentTime = t;
    } else {
      // A converted stream can only move forward within what's been produced; restart it at the new time.
      const local = t - this.offset;
      const buffered = this.video.buffered;
      for (let i = 0; i < buffered.length; i++) {
        if (local >= buffered.start(i) && local <= buffered.end(i)) {
          this.video.currentTime = local;
          return;
        }
      }
      this.load(t, this.mode);
    }
    this.updateTime();
  }

  // ------------------------------------------------------------ subtitles and audio

  restoreSubtitleChoice() {
    // Remember the language the user picked last time and use it again.
    const lang = localStorageGet('subLang');
    if (!lang || lang === 'off') return;
    const ext = this.info.externalSubtitles.find((s) => s.label.toLowerCase().startsWith(lang));
    if (ext) {
      this.subtitle = { source: 'external', index: ext.index, label: ext.label };
      return;
    }
    const emb = this.info.media.subtitles.find((s) => s.text && (s.language || '').toLowerCase().startsWith(lang));
    if (emb) this.subtitle = { source: 'embedded', index: emb.index, label: subLabel(emb) };
  }

  applySubtitle() {
    for (const t of [...this.video.querySelectorAll('track')]) t.remove();
    this.renderCues(null);
    if (!this.subtitle) return;
    const track = document.createElement('track');
    track.kind = 'subtitles';
    track.label = this.subtitle.label;
    track.default = true;
    track.src = `/api/subtitles/${this.fileId}/${this.subtitle.source}/${this.subtitle.index}?offset=${this.offset}`;
    track.addEventListener('error', () => toast('Could not load these subtitles', { error: true }));
    this.video.appendChild(track);
    const show = () => {
      for (const tt of this.video.textTracks) {
        const mine = tt.label === this.subtitle?.label;
        tt.mode = mine ? 'hidden' : 'disabled';
        tt.oncuechange = mine ? () => this.renderCues(tt) : null;
      }
    };
    show();
    track.addEventListener('load', show);
  }

  renderMenu() {
    const pop = $('.p-pop', this.root);
    const { media, externalSubtitles } = this.info;
    const subs = [
      ...externalSubtitles.map((s) => ({ key: `external:${s.index}`, label: s.label, source: 'external', index: s.index })),
      ...media.subtitles.map((s) => ({ key: `embedded:${s.index}`, label: subLabel(s), source: 'embedded', index: s.index, image: !s.text })),
    ];
    const curSub = this.burn !== null ? `burn:${this.burn}` : this.subtitle ? `${this.subtitle.source}:${this.subtitle.index}` : 'off';
    pop.innerHTML = `
      ${media.audio.length > 1 ? `<h4>Audio</h4>${media.audio.map((a) => `<button data-audio="${a.index}" class="${a.index === this.audioIndex ? 'on' : ''}">${esc(audioLabel(a))}</button>`).join('')}<hr>` : ''}
      <h4>Subtitles</h4>
      <button data-sub="off" class="${curSub === 'off' ? 'on' : ''}">Off</button>
      ${subs.map((s) => {
        const key = s.image ? `burn:${s.index}` : s.key;
        const disabled = s.image && !this.info.ffmpeg;
        return `<button data-sub="${key}" class="${key === curSub ? 'on' : ''}" ${disabled ? 'disabled' : ''} title="${s.image ? 'Picture-based subtitles: the video will be converted to show them' : ''}">${esc(s.label)}${s.image ? ' (converts video)' : ''}</button>`;
      }).join('')}
      ${subs.length ? '' : '<p style="margin:4px 16px;color:var(--muted);font-size:.85rem">No subtitles found. Put an .srt file with the same name next to the video.</p>'}`;
  }

  chooseSubtitle(key) {
    const prevBurn = this.burn;
    this.burn = null;
    if (key === 'off') {
      this.subtitle = null;
      localStorageSet('subLang', 'off');
    } else if (key.startsWith('burn:')) {
      this.subtitle = null;
      this.burn = Number(key.slice(5));
    } else {
      const [source, index] = key.split(':');
      const label = source === 'external'
        ? this.info.externalSubtitles[Number(index)].label
        : subLabel(this.info.media.subtitles[Number(index)]);
      this.subtitle = { source, index: Number(index), label };
      const lang = source === 'embedded' ? this.info.media.subtitles[Number(index)].language : label.split(/\s/)[0];
      if (lang) localStorageSet('subLang', lang.toLowerCase().slice(0, 2));
    }
    if (this.burn !== null || prevBurn !== null) {
      this.load(this.time, this.burn !== null ? 'h264' : decideMode(this.info, this.audioIndex));
    } else {
      this.applySubtitle();
    }
  }

  chooseAudio(index) {
    if (index === this.audioIndex) return;
    this.audioIndex = index;
    const mode = this.burn !== null ? 'h264' : decideMode(this.info, index);
    this.load(this.time, mode === 'direct' ? 'direct' : mode);
  }

  // ------------------------------------------------------------ events

  on(target, event, fn, opts) {
    target.addEventListener(event, fn, opts);
    this.listeners.push(() => target.removeEventListener(event, fn, opts));
  }

  bind() {
    const v = this.video;
    const root = this.root;
    this.on(v, 'playing', () => {
      this.showSpinner(false);
      root.classList.remove('paused');
      $('[data-act=toggle]', root).innerHTML = icons.pause;
    });
    this.on(v, 'pause', () => {
      root.classList.add('paused');
      $('[data-act=toggle]', root).innerHTML = icons.play;
      this.saveProgress(true);
    });
    this.on(v, 'waiting', () => this.showSpinner(true));
    this.on(v, 'canplay', () => this.showSpinner(false));
    this.on(v, 'timeupdate', () => {
      this.updateTime();
      if (Date.now() - this.lastSaved > 10000) this.saveProgress();
      this.maybeOfferNext();
    });
    this.on(v, 'progress', () => this.updateBuffer());
    this.on(v, 'ended', () => this.onEnded());
    this.on(v, 'error', () => this.onError());
    this.on(v, 'click', () => this.toggle());
    this.on(v, 'dblclick', () => this.toggleFullscreen());

    this.on(root, 'click', (e) => {
      const btn = e.target.closest('[data-act]');
      if (btn) this.action(btn.dataset.act);
      const a = e.target.closest('[data-audio]');
      if (a) {
        this.chooseAudio(Number(a.dataset.audio));
        $('.p-pop', root).hidden = true;
      }
      const s = e.target.closest('[data-sub]');
      if (s) {
        this.chooseSubtitle(s.dataset.sub);
        $('.p-pop', root).hidden = true;
      }
    });

    const volume = $('.p-volume input', root);
    this.on(volume, 'input', () => {
      v.volume = Number(volume.value);
      v.muted = v.volume === 0;
      this.updateVolumeIcon();
    });
    this.updateVolumeIcon();

    // Seek bar.
    const seekEl = $('.p-seek', root);
    const timeAt = (e) => {
      const r = seekEl.getBoundingClientRect();
      return Math.max(0, Math.min(1, (e.clientX - r.left) / r.width)) * this.totalDuration;
    };
    let dragging = false;
    this.on(seekEl, 'pointerdown', (e) => {
      dragging = true;
      seekEl.setPointerCapture(e.pointerId);
      this.previewTime(timeAt(e));
    });
    this.on(seekEl, 'pointermove', (e) => {
      const t = timeAt(e);
      const tip = $('.p-hover-time', root);
      tip.textContent = formatTime(t);
      tip.style.left = `${(t / (this.totalDuration || 1)) * 100}%`;
      if (dragging) this.previewTime(t);
    });
    this.on(seekEl, 'pointerup', (e) => {
      if (!dragging) return;
      dragging = false;
      this.previewing = false;
      this.seek(timeAt(e));
    });

    // Hide controls when the mouse rests.
    let idle;
    const wake = () => {
      root.classList.add('ui');
      clearTimeout(idle);
      idle = setTimeout(() => {
        if (!$('.p-pop', root).hidden || dragging) return;
        root.classList.remove('ui');
      }, 2800);
    };
    this.on(root, 'mousemove', wake);
    this.on(root, 'touchstart', wake, { passive: true });
    wake();

    this.on(document, 'keydown', (e) => this.onKey(e));
    this.on(document, 'fullscreenchange', () => {
      $('[data-act=fullscreen]', root).innerHTML = document.fullscreenElement ? icons.exitFullscreen : icons.fullscreen;
    });
    this.on(window, 'beforeunload', () => this.saveProgress(true, true));
  }

  action(act) {
    const v = this.video;
    switch (act) {
      case 'back': return this.exit();
      case 'toggle': return this.toggle();
      case 'rew': this.flash(icons.rewind); return this.seek(this.time - 10);
      case 'fwd': this.flash(icons.forward); return this.seek(this.time + 10);
      case 'mute':
        v.muted = !v.muted;
        if (!v.muted && v.volume === 0) v.volume = 0.5;
        return this.updateVolumeIcon();
      case 'fullscreen': return this.toggleFullscreen();
      case 'next': return this.playNext();
      case 'tracks': {
        const pop = $('.p-pop', this.root);
        if (pop.hidden) this.renderMenu();
        pop.hidden = !pop.hidden;
        return;
      }
      case 'external':
        api(`/api/files/${this.fileId}/open`, { method: 'POST', body: { action: 'play' } }).then(() => toast('Opened in your default video player'));
        this.video.pause();
        return;
      case 'retry-convert': return this.load(this.time, 'h264');
    }
  }

  onKey(e) {
    if (e.target.matches('input[type=text],input[type=search],textarea')) return;
    const v = this.video;
    const k = e.key;
    if (k === ' ' || k === 'k' || k === 'K') this.toggle();
    else if (k === 'ArrowLeft' || k === 'j') { this.flash(icons.rewind); this.seek(this.time - (k === 'j' ? 10 : 5)); }
    else if (k === 'ArrowRight' || k === 'l') { this.flash(icons.forward); this.seek(this.time + (k === 'l' ? 10 : 5)); }
    else if (k === 'ArrowUp') { v.volume = Math.min(1, v.volume + 0.1); v.muted = false; this.updateVolumeIcon(); }
    else if (k === 'ArrowDown') { v.volume = Math.max(0, v.volume - 0.1); this.updateVolumeIcon(); }
    else if (k === 'f' || k === 'F') this.toggleFullscreen();
    else if (k === 'm' || k === 'M') this.action('mute');
    else if (k === 'c' || k === 'C') this.action('tracks');
    else if (k === 'n' || k === 'N') this.info?.next && this.playNext();
    else if (k === 'Escape') {
      if (!$('.p-pop', this.root).hidden) $('.p-pop', this.root).hidden = true;
      else if (!document.fullscreenElement) this.exit();
      return;
    } else if (/^[0-9]$/.test(k) && this.totalDuration) this.seek((Number(k) / 10) * this.totalDuration);
    else return;
    e.preventDefault();
    this.root.dispatchEvent(new Event('mousemove'));
  }

  toggle() {
    const v = this.video;
    if (v.paused) {
      v.play().catch(() => {});
      this.flash(icons.play);
    } else {
      v.pause();
      this.flash(icons.pause);
    }
  }

  toggleFullscreen() {
    if (document.fullscreenElement) document.exitFullscreen();
    else this.root.requestFullscreen?.().catch(() => {});
  }

  flash(icon) {
    const el = $('.p-flash', this.root);
    el.innerHTML = icon;
    el.classList.remove('go');
    void el.offsetWidth;
    el.classList.add('go');
  }

  // ------------------------------------------------------------ UI updates

  /** Subtitles are drawn by the player (not the browser) so they can move above the controls. */
  renderCues(track) {
    const box = $('.p-subs', this.root);
    box.replaceChildren();
    for (const cue of track?.activeCues ?? []) {
      const line = document.createElement('span');
      line.append(cue.getCueAsHTML());
      box.append(line);
    }
  }

  showSpinner(on) {
    const center = $('.p-center', this.root);
    if (center.querySelector('.p-error')) return;
    center.innerHTML = on ? '<div class="spinner"></div>' : '';
  }

  previewTime(t) {
    this.previewing = true;
    const total = this.totalDuration || 1;
    $('.p-played', this.root).style.width = `${(t / total) * 100}%`;
    $('.p-knob', this.root).style.left = `${(t / total) * 100}%`;
    $('.p-time', this.root).textContent = `${formatTime(t)} / ${formatTime(this.totalDuration)}`;
  }

  updateTime() {
    if (this.previewing) return;
    const t = this.time;
    const total = this.totalDuration || 1;
    $('.p-played', this.root).style.width = `${(t / total) * 100}%`;
    $('.p-knob', this.root).style.left = `${(t / total) * 100}%`;
    $('.p-time', this.root).textContent = `${formatTime(t)} / ${formatTime(this.totalDuration)}`;
  }

  updateBuffer() {
    const b = this.video.buffered;
    if (!b.length) return;
    const end = b.end(b.length - 1) + this.offset;
    $('.p-buffer', this.root).style.width = `${Math.min(100, (end / (this.totalDuration || 1)) * 100)}%`;
  }

  updateVolumeIcon() {
    const v = this.video;
    $('[data-act=mute]', this.root).innerHTML = v.muted || v.volume === 0 ? icons.mute : icons.volume;
    $('.p-volume input', this.root).value = v.muted ? 0 : v.volume;
    localStorageSet('volume', String(v.volume));
    localStorageSet('muted', v.muted ? '1' : '0');
  }

  // ------------------------------------------------------------ progress, next episode, errors

  saveProgress(force = false, beacon = false) {
    const total = this.totalDuration;
    if (!total || !this.started) return;
    if (!force && this.video.paused) return;
    this.lastSaved = Date.now();
    const body = JSON.stringify({ fileId: this.fileId, position: this.time, duration: total });
    if (beacon && navigator.sendBeacon) {
      navigator.sendBeacon('/api/progress', new Blob([body], { type: 'application/json' }));
    } else {
      fetch('/api/progress', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body, keepalive: true }).catch(() => {});
    }
  }

  maybeOfferNext() {
    const next = this.info?.next;
    const total = this.totalDuration;
    if (!next || !total || this.nextShown || this.nextDismissed) return;
    const left = total - this.time;
    // Offer the next episode during the end credits.
    if (left > 0 && left < Math.min(40, total * 0.04)) this.showNextCard(next, 10);
  }

  showNextCard(next, seconds) {
    this.nextShown = true;
    const card = document.createElement('div');
    card.className = 'p-next';
    card.innerHTML = `
      ${next.still ? `<img src="${esc(next.still)}" alt="" onerror="this.remove()">` : ''}
      <div><small>Next${seconds ? ` in <b data-count>${seconds}</b>s` : ''}</small><br><b>${esc(next.label)}</b>
        <div class="detail-actions">
          <button class="btn btn-small btn-play" data-next-now>${icons.play} Play now</button>
          <button class="btn btn-small btn-ghost" data-next-cancel>Keep watching</button>
        </div>
      </div>`;
    this.root.appendChild(card);
    let left = seconds;
    this.countdown = setInterval(() => {
      if (this.video.paused) return;
      left--;
      const el = card.querySelector('[data-count]');
      if (el) el.textContent = left;
      if (left <= 0) this.playNext();
    }, 1000);
    card.querySelector('[data-next-now]').addEventListener('click', () => this.playNext());
    card.querySelector('[data-next-cancel]').addEventListener('click', () => {
      clearInterval(this.countdown);
      this.nextDismissed = true;
      card.remove();
    });
  }

  playNext() {
    const next = this.info?.next;
    if (!next) return;
    this.saveProgress(true);
    clearInterval(this.countdown);
    location.replace(`#/watch/${next.fileId}`);
  }

  onEnded() {
    // Converted streams can stop at the end of what ffmpeg produced; treat near-end as the end.
    if (this.totalDuration && this.totalDuration - this.time > 15) {
      this.load(this.time, this.mode);
      return;
    }
    this.saveProgress(true);
    if (this.info?.next && !this.nextDismissed) this.playNext();
    else this.exit();
  }

  onError() {
    if (this.destroyed || !this.video.error) return;
    const code = this.video.error.code;
    if (this.mode === 'direct' && this.info?.ffmpeg && !this.erroredOnce) {
      // The browser refused the file: convert it instead.
      this.erroredOnce = true;
      const video = this.info.media.video;
      this.load(this.time, video && videoCodecOk(video) && ['h264', 'hevc'].includes(video.codec) ? 'copy' : 'h264');
      return;
    }
    if (this.mode === 'copy' && !this.triedFull) {
      this.triedFull = true;
      this.load(this.time, 'h264');
      return;
    }
    this.showError(
      'This video can\'t be played in the browser',
      !this.info?.ffmpeg
        ? 'Its format isn\'t supported by your browser. Install ffmpeg (ffmpeg.org) and restart Marquee so it can convert files on the fly, or open the file in another player.'
        : `The file may be damaged or use an unusual format (error ${code}). You can open it in another player.`,
    );
  }

  showError(title, text) {
    $('.p-center', this.root).innerHTML = `
      <div class="p-error">
        <h3>${esc(title)}</h3><p>${esc(text)}</p>
        <div class="detail-actions">
          ${this.info ? `<button class="btn btn-play btn-small" data-act="external">${icons.external} Open in another player</button>` : ''}
          <button class="btn btn-ghost btn-small" data-act="back">Go back</button>
        </div>
      </div>`;
  }

  exit() {
    const itemHash = this.info?.itemId ? `#/title/${this.info.itemId}` : '#/';
    location.hash = this.back && !this.back.startsWith('#/watch') ? this.back : itemHash;
  }

  destroy() {
    this.destroyed = true;
    this.saveProgress(true);
    clearInterval(this.countdown);
    for (const off of this.listeners) off();
    this.video.removeAttribute('src');
    this.video.load();
    if (document.fullscreenElement) document.exitFullscreen().catch(() => {});
    this.root.remove();
    document.body.style.overflow = '';
    document.title = 'Marquee';
  }
}

function subLabel(s) {
  const lang = s.language && s.language !== 'und' ? languageName(s.language) : '';
  return [lang, s.title, s.forced ? 'Forced' : ''].filter(Boolean).join(' · ') || `Track ${s.index + 1}`;
}

function audioLabel(a) {
  const lang = a.language && a.language !== 'und' ? languageName(a.language) : `Track ${a.index + 1}`;
  const ch = a.channels ? (a.channels >= 6 ? ` ${a.channels - 1}.1` : a.channels === 2 ? ' Stereo' : '') : '';
  return `${lang}${a.title ? ` · ${a.title}` : ''}${ch} (${a.codec})`;
}

const names = new Intl.DisplayNames([navigator.language || 'en'], { type: 'language' });
const ISO3 = { eng: 'en', fre: 'fr', fra: 'fr', ara: 'ar', spa: 'es', ger: 'de', deu: 'de', ita: 'it', por: 'pt', jpn: 'ja', kor: 'ko', chi: 'zh', zho: 'zh', rus: 'ru', tur: 'tr', dut: 'nl', nld: 'nl', hin: 'hi', pol: 'pl', swe: 'sv', nor: 'no', dan: 'da', fin: 'fi', gre: 'el', ell: 'el', heb: 'he', per: 'fa', fas: 'fa' };
function languageName(code) {
  try {
    return names.of(ISO3[code] ?? code) ?? code;
  } catch {
    return code;
  }
}

function localStorageGet(key) {
  try {
    return localStorage.getItem(`marquee.${key}`);
  } catch {
    return null;
  }
}
function localStorageSet(key, value) {
  try {
    localStorage.setItem(`marquee.${key}`, value);
  } catch {
    /* private mode */
  }
}
