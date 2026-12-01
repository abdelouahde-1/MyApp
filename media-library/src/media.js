// Streaming, ffmpeg conversion for formats browsers can't play, and subtitles.
import fs from 'node:fs';
import path from 'node:path';
import { spawn, spawnSync } from 'node:child_process';
import { CACHE_DIR } from './store.js';

const FFMPEG = process.env.FFMPEG_PATH || 'ffmpeg';
const FFPROBE = process.env.FFPROBE_PATH || 'ffprobe';

function hasBinary(bin) {
  try {
    return spawnSync(bin, ['-version'], { stdio: 'ignore', timeout: 5000 }).status === 0;
  } catch {
    return false;
  }
}

export const tools = { ffmpeg: hasBinary(FFMPEG), ffprobe: hasBinary(FFPROBE) };

const MIME = {
  '.mp4': 'video/mp4', '.m4v': 'video/mp4', '.mov': 'video/mp4', '.webm': 'video/webm',
  '.mkv': 'video/x-matroska', '.ogv': 'video/ogg', '.avi': 'video/x-msvideo', '.wmv': 'video/x-ms-wmv',
  '.ts': 'video/mp2t', '.m2ts': 'video/mp2t', '.mpg': 'video/mpeg', '.mpeg': 'video/mpeg', '.flv': 'video/x-flv',
};

// ---------------------------------------------------------------- probing

const probeCache = new Map();
const TEXT_SUB_CODECS = new Set(['subrip', 'srt', 'ass', 'ssa', 'webvtt', 'mov_text', 'text']);

export async function probe(file) {
  const key = `${file.path}|${file.mtime}`;
  if (probeCache.has(key)) return probeCache.get(key);
  const ext = path.extname(file.path).toLowerCase();
  let info = { container: ext.slice(1), duration: null, video: null, audio: [], subtitles: [] };
  if (tools.ffprobe) {
    const out = await run(FFPROBE, ['-v', 'error', '-print_format', 'json', '-show_format', '-show_streams', file.path], 30000);
    try {
      const j = JSON.parse(out);
      const streams = j.streams ?? [];
      const v = streams.find((s) => s.codec_type === 'video' && !s.disposition?.attached_pic);
      let audioIndex = 0;
      let subIndex = 0;
      info = {
        container: j.format?.format_name ?? ext.slice(1),
        duration: Number(j.format?.duration) || null,
        bitrate: Number(j.format?.bit_rate) || null,
        video: v ? { codec: v.codec_name, profile: v.profile, width: v.width, height: v.height, pixFmt: v.pix_fmt } : null,
        audio: streams
          .filter((s) => s.codec_type === 'audio')
          .map((s) => ({
            index: audioIndex++,
            codec: s.codec_name,
            channels: s.channels,
            language: s.tags?.language ?? null,
            title: s.tags?.title ?? null,
            default: Boolean(s.disposition?.default),
          })),
        subtitles: streams
          .filter((s) => s.codec_type === 'subtitle')
          .map((s) => ({
            index: subIndex++,
            codec: s.codec_name,
            language: s.tags?.language ?? null,
            title: s.tags?.title ?? null,
            forced: Boolean(s.disposition?.forced),
            text: TEXT_SUB_CODECS.has(s.codec_name),
          })),
      };
    } catch {
      /* keep the extension-based guess */
    }
  }
  probeCache.set(key, info);
  return info;
}

function run(bin, args, timeout) {
  return new Promise((resolve) => {
    const child = spawn(bin, args, { stdio: ['ignore', 'pipe', 'ignore'] });
    let out = '';
    const timer = setTimeout(() => child.kill('SIGKILL'), timeout);
    child.stdout.on('data', (d) => (out += d));
    child.on('close', () => {
      clearTimeout(timer);
      resolve(out);
    });
    child.on('error', () => resolve(''));
  });
}

// ---------------------------------------------------------------- direct streaming

export function streamFile(req, res, file) {
  let stat;
  try {
    stat = fs.statSync(file.path);
  } catch {
    res.writeHead(404).end('File not found (is the drive connected?)');
    return;
  }
  const type = MIME[path.extname(file.path).toLowerCase()] || 'application/octet-stream';
  const range = req.headers.range;
  const headers = { 'Content-Type': type, 'Accept-Ranges': 'bytes', 'Cache-Control': 'no-store' };
  let start = 0;
  let end = stat.size - 1;
  if (range) {
    const m = /bytes=(\d*)-(\d*)/.exec(range);
    if (m) {
      if (m[1] === '' && m[2] !== '') {
        start = Math.max(0, stat.size - Number(m[2]));
      } else {
        start = Number(m[1] || 0);
        if (m[2]) end = Math.min(Number(m[2]), end);
      }
    }
    if (start > end || start >= stat.size) {
      res.writeHead(416, { 'Content-Range': `bytes */${stat.size}` }).end();
      return;
    }
    res.writeHead(206, { ...headers, 'Content-Range': `bytes ${start}-${end}/${stat.size}`, 'Content-Length': end - start + 1 });
  } else {
    res.writeHead(200, { ...headers, 'Content-Length': stat.size });
  }
  if (req.method === 'HEAD') return res.end();
  const stream = fs.createReadStream(file.path, { start, end });
  stream.pipe(res);
  res.on('close', () => stream.destroy());
}

// ---------------------------------------------------------------- conversion with ffmpeg

/**
 * Streams the file as fragmented MP4 that every browser plays, starting at `start` seconds.
 * video: 'copy' keeps the picture as-is (fast), 'h264' re-encodes it (needs a decent CPU).
 */
export function streamTranscode(req, res, file, { start = 0, video = 'copy', audioIndex = 0, burnSubtitle = null, maxHeight = 1080, sourceCodec = null }) {
  if (!tools.ffmpeg) {
    res.writeHead(501).end('ffmpeg is not installed');
    return;
  }
  const args = ['-hide_banner', '-loglevel', 'error', '-nostdin'];
  if (video === 'copy' && start > 0) {
    // Copying the picture: jump near the spot, then cut exactly at the keyframe the player asked for
    // (seeking straight there can land several seconds early in MKV files).
    const coarse = Math.max(0, start - 30);
    if (coarse > 0) args.push('-ss', String(coarse));
    args.push('-i', file.path, '-ss', String(start - coarse));
  } else {
    if (start > 0) args.push('-ss', String(start));
    args.push('-i', file.path);
  }
  if (video === 'copy') {
    args.push('-map', '0:v:0', '-c:v', 'copy');
    // Safari and Chrome only accept HEVC in MP4 when it is tagged "hvc1".
    if (sourceCodec === 'hevc') args.push('-tag:v', 'hvc1');
  } else {
    const scale = `scale=-2:'min(${maxHeight},ih)'`;
    if (burnSubtitle !== null) {
      // Picture-based subtitles (Blu-ray/DVD) can only be shown by drawing them onto the video.
      args.push('-filter_complex', `[0:v:0][0:s:${Number(burnSubtitle)}]overlay,${scale}[v]`, '-map', '[v]');
    } else {
      args.push('-map', '0:v:0', '-vf', scale);
    }
    args.push('-c:v', 'libx264', '-preset', 'veryfast', '-crf', '21', '-pix_fmt', 'yuv420p', '-profile:v', 'high');
  }
  args.push('-map', `0:a:${Number(audioIndex) || 0}?`);
  args.push(
    '-c:a', 'aac', '-ac', '2', '-b:a', '192k',
    '-sn', '-dn', '-map_metadata', '-1', '-map_chapters', '-1',
    '-movflags', 'frag_keyframe+empty_moov+default_base_moof',
    '-f', 'mp4', 'pipe:1',
  );
  const child = spawn(FFMPEG, args, { stdio: ['ignore', 'pipe', 'pipe'] });
  let stderr = '';
  child.stderr.on('data', (d) => (stderr = (stderr + d).slice(-2000)));
  res.writeHead(200, { 'Content-Type': 'video/mp4', 'Cache-Control': 'no-store' });
  if (req.method === 'HEAD') {
    child.kill('SIGKILL');
    return res.end();
  }
  child.stdout.pipe(res);
  const stop = () => child.kill('SIGKILL');
  res.on('close', stop);
  child.on('close', (code) => {
    if (code && code !== 255 && stderr) console.error(`ffmpeg: ${stderr.trim()}`);
  });
}

/**
 * When the picture is copied (not re-encoded), a stream can only start on a keyframe.
 * Returns the keyframe at or just before `t`, so the player knows exactly where the stream starts.
 */
export async function keyframeBefore(file, t) {
  if (!tools.ffprobe || t <= 0) return 0;
  const out = await run(FFPROBE, [
    '-v', 'error', '-select_streams', 'v:0', '-skip_frame', 'nokey',
    '-read_intervals', `${Math.max(0, t - 15)}%${t + 0.5}`,
    '-show_entries', 'frame=pts_time,best_effort_timestamp_time', '-of', 'csv=p=0', file.path,
  ], 20000);
  const times = out.split('\n').map((line) => Number(line.split(',').find((x) => x && x !== 'N/A'))).filter(Number.isFinite);
  const before = times.filter((x) => x <= t + 0.05);
  return before.length ? Math.max(...before) : times.length ? Math.min(...times) : t;
}

// ---------------------------------------------------------------- subtitles

function decodeText(buf) {
  try {
    return new TextDecoder('utf-8', { fatal: true }).decode(buf).replace(/^﻿/, '');
  } catch {
    return new TextDecoder('windows-1252').decode(buf);
  }
}

export function srtToVtt(srt) {
  const body = srt
    .replace(/\r\n?/g, '\n')
    .replace(/^[ \t]*\d+[ \t]*\n(?=[ \t]*\d{1,2}:\d{2})/gm, '')
    .replace(/(\d{1,2}:\d{2}:\d{2}),(\d{3})/g, '$1.$2')
    .replace(/\{\\[^}]*\}/g, '');
  return 'WEBVTT\n\n' + body.trim() + '\n';
}

/** Moves every cue earlier by `offset` seconds (used when playback was converted from a later start). */
export function shiftVtt(vtt, offset) {
  if (!offset) return vtt;
  const fmt = (t) => {
    const ms = Math.round(t * 1000);
    const h = Math.floor(ms / 3600000);
    const m = Math.floor((ms % 3600000) / 60000);
    const s = Math.floor((ms % 60000) / 1000);
    return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}.${String(ms % 1000).padStart(3, '0')}`;
  };
  const parse = (str) => {
    const p = str.split(':').map(Number);
    return p.length === 3 ? p[0] * 3600 + p[1] * 60 + p[2] : p[0] * 60 + p[1];
  };
  const lines = vtt.split('\n');
  const out = [];
  for (let i = 0; i < lines.length; i++) {
    const m = lines[i].match(/^((?:\d+:)?\d{2}:\d{2}\.\d{3})\s+-->\s+((?:\d+:)?\d{2}:\d{2}\.\d{3})(.*)$/);
    if (!m) {
      out.push(lines[i]);
      continue;
    }
    const a = parse(m[1]) - offset;
    const b = parse(m[2]) - offset;
    if (b <= 0) {
      // Drop the cue and its text.
      while (i + 1 < lines.length && lines[i + 1].trim() !== '') i++;
      continue;
    }
    out.push(`${fmt(Math.max(0, a))} --> ${fmt(b)}${m[3]}`);
  }
  return out.join('\n');
}

const subCacheDir = path.join(CACHE_DIR, 'subtitles');
fs.mkdirSync(subCacheDir, { recursive: true });

async function ffmpegToVtt(input, mapArgs, cacheName) {
  const cached = path.join(subCacheDir, cacheName);
  if (fs.existsSync(cached)) return fs.readFileSync(cached, 'utf8');
  if (!tools.ffmpeg) return null;
  const out = await run(FFMPEG, ['-hide_banner', '-loglevel', 'error', '-nostdin', '-i', input, ...mapArgs, '-f', 'webvtt', 'pipe:1'], 180000);
  if (!out.startsWith('WEBVTT')) return null;
  fs.writeFileSync(cached, out);
  return out;
}

export async function externalSubtitleVtt(sub, cacheKey) {
  const buf = fs.readFileSync(sub.path);
  if (sub.format === 'vtt') return decodeText(buf);
  if (sub.format === 'srt') return srtToVtt(decodeText(buf));
  return ffmpegToVtt(sub.path, [], `${cacheKey}.vtt`);
}

export function embeddedSubtitleVtt(file, index) {
  return ffmpegToVtt(file.path, ['-map', `0:s:${index}`], `${file.id}-${Math.round(file.mtime)}-${index}.vtt`);
}

// ---------------------------------------------------------------- opening in another app

export function openWithSystem(target, { reveal = false } = {}) {
  let cmd;
  let args;
  if (process.platform === 'win32') {
    cmd = reveal ? 'explorer.exe' : 'cmd';
    args = reveal ? [`/select,"${target}"`] : ['/c', 'start', '""', `"${target}"`];
  } else if (process.platform === 'darwin') {
    cmd = 'open';
    args = reveal ? ['-R', target] : [target];
  } else {
    cmd = 'xdg-open';
    args = [reveal ? path.dirname(target) : target];
  }
  const child = spawn(cmd, args, { detached: true, stdio: 'ignore', windowsVerbatimArguments: process.platform === 'win32' });
  child.on('error', () => {});
  child.unref();
}
