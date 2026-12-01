import { normalizeKey } from '../parser.js';

/** Picks the search result that best matches a parsed title/year. */
export function bestMatch(results, title, year, getTitle, getYear, getPopularity = () => 0) {
  const wanted = normalizeKey(title);
  let best = null;
  let bestScore = -Infinity;
  results.forEach((r, index) => {
    const names = [].concat(getTitle(r)).filter(Boolean).map(normalizeKey);
    const ry = getYear(r);
    let score = -index * 2; // providers already rank by relevance
    if (names.includes(wanted)) score += 50;
    else if (names.some((n) => n.startsWith(wanted) || wanted.startsWith(n))) score += 20;
    else score += similarity(wanted, names[0] || '') * 20;
    if (year && ry) {
      if (ry === year) score += 30;
      else if (Math.abs(ry - year) === 1) score += 15;
      else score -= 15;
    }
    score += Math.min(10, Math.log10(1 + getPopularity(r)) * 3);
    if (score > bestScore) {
      bestScore = score;
      best = r;
    }
  });
  return best;
}

function similarity(a, b) {
  const wa = new Set(a.split(' '));
  const wb = new Set(b.split(' '));
  const common = [...wa].filter((w) => wb.has(w)).length;
  return common / Math.max(wa.size, wb.size, 1);
}
