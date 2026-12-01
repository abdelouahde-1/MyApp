// Builds a fake media library on disk. With ffmpeg, the files are real playable videos.
import fs from 'node:fs';
import path from 'node:path';
import { spawnSync } from 'node:child_process';

const hasFfmpeg = spawnSync('ffmpeg', ['-version'], { stdio: 'ignore' }).status === 0;

function makeVideo(file, { seconds = 8, vcodec = 'libx264', acodec = 'aac', label = '' } = {}) {
  fs.mkdirSync(path.dirname(file), { recursive: true });
  if (!hasFfmpeg) {
    fs.writeFileSync(file, Buffer.alloc(1024));
    return;
  }
  const text = label.replace(/[':\\]/g, '');
  const r = spawnSync('ffmpeg', [
    '-y', '-loglevel', 'error',
    '-f', 'lavfi', '-i', `testsrc2=size=640x360:rate=24:duration=${seconds}`,
    '-f', 'lavfi', '-i', `sine=frequency=440:duration=${seconds}`,
    '-vf', `drawtext=text='${text}':fontsize=28:fontcolor=white:x=20:y=20:box=1:boxcolor=black@0.5`,
    '-c:v', vcodec, '-pix_fmt', 'yuv420p', '-c:a', acodec, '-shortest', file,
  ]);
  if (r.status !== 0) {
    // drawtext needs fontconfig; retry without the label.
    spawnSync('ffmpeg', [
      '-y', '-loglevel', 'error', '-f', 'lavfi', '-i', `testsrc2=size=640x360:rate=24:duration=${seconds}`,
      '-f', 'lavfi', '-i', `sine=frequency=440:duration=${seconds}`,
      '-c:v', vcodec, '-pix_fmt', 'yuv420p', '-c:a', acodec, '-shortest', file,
    ]);
  }
}

export function makeLibrary(root) {
  fs.rmSync(root, { recursive: true, force: true });
  const movies = path.join(root, 'Movies');
  const series = path.join(root, 'Series');
  const mixed = path.join(root, 'Downloads');

  makeVideo(path.join(movies, 'The Matrix (1999)', 'The.Matrix.1999.1080p.BluRay.x264-GRP.mp4'), { label: 'The Matrix' });
  fs.writeFileSync(path.join(movies, 'The Matrix (1999)', 'The.Matrix.1999.1080p.BluRay.x264-GRP.en.srt'), '1\n00:00:01,000 --> 00:00:04,000\nWake up, Neo...\n\n2\n00:00:05,000 --> 00:00:07,500\nFollow the white rabbit.\n');
  // MKV with AC3 sound: browsers can't play the sound, so it gets converted.
  makeVideo(path.join(movies, 'Inception.2010.720p.mkv'), { label: 'Inception', acodec: 'ac3' });
  makeVideo(path.join(movies, '[YTS.MX] Parasite (2019) [1080p]', 'Parasite.2019.mp4'), { label: 'Parasite' });
  makeVideo(path.join(movies, 'Kill Bill (2003)', 'Kill.Bill.Vol.1.CD1.mp4'), { label: 'Kill Bill part 1' });
  makeVideo(path.join(movies, 'Kill Bill (2003)', 'Kill.Bill.Vol.1.CD2.mp4'), { label: 'Kill Bill part 2' });
  makeVideo(path.join(movies, 'Home Video 2015.mp4'), { label: 'Home video' }); // won't be found online
  makeVideo(path.join(movies, 'The Matrix (1999)', 'Sample', 'sample.mp4'), { seconds: 1 }); // ignored

  const bb = path.join(series, 'Breaking Bad');
  for (const e of [1, 2, 3, 5, 6, 7]) makeVideo(path.join(bb, 'Season 1', `Breaking.Bad.S01E0${e}.720p.mp4`), { label: `BB S1E${e}` });
  makeVideo(path.join(bb, 'Season 2', 'Breaking Bad - 2x01 - Seven Thirty-Seven.mp4'), { label: 'BB S2E1' });
  makeVideo(path.join(bb, 'Season 2', '02 - Grilled.mp4'), { label: 'BB S2E2' });
  fs.writeFileSync(path.join(bb, 'poster.jpg'), Buffer.from([0xff, 0xd8, 0xff, 0xd9]));

  makeVideo(path.join(series, 'Night Shift Diaries', 'S01', 'night.shift.diaries.s01e01.mp4'), { label: 'NSD 1' });
  makeVideo(path.join(series, 'Night Shift Diaries', 'S01', 'night.shift.diaries.s01e02e03.mp4'), { label: 'NSD 2-3' });

  makeVideo(path.join(mixed, 'Dark.S01E01.Secrets.1080p.NF.WEB-DL.mkv'), { label: 'Dark 1' });
  makeVideo(path.join(mixed, 'Dark.S01E03.Past.and.Present.mkv'), { label: 'Dark 3' });
  makeVideo(path.join(mixed, 'the.matrix.reloaded.2003.mkv'), { label: 'Reloaded' });

  return {
    libraries: [
      { path: movies, type: 'movies' },
      { path: series, type: 'series' },
      { path: mixed, type: 'auto' },
    ],
  };
}

// Allow running directly: node test/fixtures/make-library.js <dir>
if (process.argv[1] && process.argv[1].endsWith('make-library.js')) {
  const dir = path.resolve(process.argv[2] || 'demo-media');
  console.log(JSON.stringify(makeLibrary(dir), null, 1));
}
