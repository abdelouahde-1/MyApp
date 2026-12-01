// fetch() with a timeout, retries on rate limits, and a simple concurrency cap per host.
const queues = new Map();

function limiter(host, max) {
  if (!queues.has(host)) queues.set(host, { active: 0, waiting: [], max });
  return queues.get(host);
}

async function withSlot(host, max, fn) {
  const q = limiter(host, max);
  if (q.active >= q.max) await new Promise((resolve) => q.waiting.push(resolve));
  q.active++;
  try {
    return await fn();
  } finally {
    q.active--;
    q.waiting.shift()?.();
  }
}

export class HttpError extends Error {
  constructor(status, url) {
    super(`HTTP ${status} for ${url.replace(/api_key=[^&]+/, 'api_key=***')}`);
    this.status = status;
  }
}

export async function getJson(url, { headers = {}, maxConcurrent = 4, retries = 3 } = {}) {
  const host = new URL(url).host;
  return withSlot(host, maxConcurrent, async () => {
    for (let attempt = 0; ; attempt++) {
      let res;
      try {
        res = await fetch(url, { headers: { Accept: 'application/json', ...headers }, signal: AbortSignal.timeout(15000) });
      } catch (err) {
        if (attempt >= retries) throw err;
        await sleep(800 * (attempt + 1));
        continue;
      }
      if (res.status === 429 && attempt < retries) {
        const wait = Number(res.headers.get('retry-after')) * 1000 || 2000 * (attempt + 1);
        await sleep(wait);
        continue;
      }
      if (res.status === 404) return null;
      if (!res.ok) throw new HttpError(res.status, url);
      return res.json();
    }
  });
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
