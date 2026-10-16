#!/usr/bin/env node
/**
 * Generates `app/src/main/assets/rank-seed.json` — the app-bundled bootstrap ranking
 * (first ~200 works per kind, ordered by IMDb vote count).
 *
 * Recipe (all calls keyless through the unified proxy):
 *   (a) /api/tmdb/discover/{movie|tv} — popularity pages for the ids, Arabic titles and posters,
 *       restricted to Saudi flatrate catalogues and without animation.
 *   (b) /api/tmdb/{kind}/{id}/external_ids — the TMDB → IMDb id bridge per title.
 *   (c) /api/db/v1/titles?ids=… — rating + votes in batches of ≤50 ids.
 * Then every row is sorted by `votes` desc and ranked per kind.
 *
 * Usage: node scripts/gen-rank-seed.mjs [--pages 10] [--out app/src/main/assets/rank-seed.json]
 *
 * Note: TMDB discover serves 20 items per page, so `--pages 10` is what yields the ~200 works per
 * kind the seed is specified to carry (the recipe's `page=1..5` would only reach ~100).
 */

import { writeFile, mkdir } from "node:fs/promises";
import { dirname, resolve } from "node:path";

const BASE = "https://shownow.pages.dev/api";
const KINDS = ["movie", "tv"];
const DISCOVER_PAGES = 10; // 20 items/page × 10 → ~200 per kind
const TITLE_BATCH = 50; // /api/db/v1/titles accepts at most fifty ids per request
const CONCURRENCY = 4;

function argValue(flag, fallback) {
  const index = process.argv.indexOf(flag);
  return index >= 0 && process.argv[index + 1] ? process.argv[index + 1] : fallback;
}

const pages = Number(argValue("--pages", DISCOVER_PAGES));
const outPath = resolve(argValue("--out", "app/src/main/assets/rank-seed.json"));

async function getJson(url, attempt = 1) {
  try {
    const response = await fetch(url, { headers: { accept: "application/json" } });
    if (!response.ok) throw new Error(`${response.status} ${url}`);
    return await response.json();
  } catch (error) {
    // Transient TLS/network failures retry like HTTP errors (the proxy is behind Cloudflare).
    if (attempt < 4) {
      await new Promise((r) => setTimeout(r, 1500 * attempt));
      return getJson(url, attempt + 1);
    }
    throw error;
  }
}

/** Runs `worker` over `items` with a fixed fan-out, preserving order in the result. */
async function mapLimit(items, limit, worker) {
  const results = new Array(items.length);
  let cursor = 0;
  async function lane() {
    while (cursor < items.length) {
      const index = cursor++;
      results[index] = await worker(items[index], index);
    }
  }
  await Promise.all(Array.from({ length: Math.min(limit, items.length) }, lane));
  return results;
}

async function discoverKind(kind) {
  const rows = [];
  for (let page = 1; page <= pages; page += 1) {
    const url =
      `${BASE}/tmdb/discover/${kind}?sort_by=popularity.desc&language=ar&page=${page}` +
      `&without_genres=16&watch_region=SA&with_watch_monetization_types=flatrate`;
    const body = await getJson(url);
    for (const item of body.results ?? []) {
      if (!item?.id || item.adult === true) continue;
      rows.push({
        tmdbId: item.id,
        kind,
        title: item.title ?? item.name ?? item.original_title ?? item.original_name ?? null,
        posterPath: item.poster_path ?? null,
        year: yearOf(item.release_date ?? item.first_air_date),
      });
    }
    process.stdout.write(`\r discover ${kind}: page ${page}/${pages} (${rows.length} rows)`);
  }
  process.stdout.write("\n");
  // Guard against a title appearing on several pages.
  return [...new Map(rows.map((row) => [row.tmdbId, row])).values()];
}

function yearOf(date) {
  const parsed = Number(String(date ?? "").slice(0, 4));
  return Number.isFinite(parsed) && parsed > 0 ? parsed : null;
}

async function attachImdbId(row) {
  try {
    const body = await getJson(`${BASE}/tmdb/${row.kind}/${row.tmdbId}/external_ids`);
    return { ...row, imdbId: typeof body.imdb_id === "string" ? body.imdb_id : null };
  } catch {
    // One unreachable title only drops that row; the run keeps going.
    return { ...row, imdbId: null };
  }
}

async function attachStats(rows) {
  const withId = rows.filter((row) => row.imdbId);
  for (let offset = 0; offset < withId.length; offset += TITLE_BATCH) {
    const batch = withId.slice(offset, offset + TITLE_BATCH);
    const ids = batch.map((row) => row.imdbId).join(",");
    const body = await getJson(`${BASE}/db/v1/titles?ids=${ids}`);
    const byId = new Map((body.results ?? []).map((item) => [item.id, item.stats?.imdb ?? null]));
    for (const row of batch) {
      const stats = byId.get(row.imdbId);
      row.rating = typeof stats?.rating === "number" ? stats.rating : null;
      row.votes = typeof stats?.votes === "number" ? stats.votes : null;
    }
    process.stdout.write(`\r stats: ${Math.min(offset + TITLE_BATCH, withId.length)}/${withId.length}`);
  }
  process.stdout.write("\n");
  return rows;
}

function rankKind(rows) {
  const sorted = [...rows].sort(
    (a, b) => (b.votes ?? -1) - (a.votes ?? -1) || a.title.localeCompare(b.title),
  );
  return sorted.map((row, index) => ({
    imdbId: row.imdbId,
    tmdbId: row.tmdbId,
    kind: row.kind,
    title: row.title,
    posterPath: row.posterPath,
    year: row.year,
    rating: row.rating,
    votes: row.votes,
    rank: index + 1,
  }));
}

async function main() {
  const items = [];
  for (const kind of KINDS) {
    const discovered = await discoverKind(kind);
    const bridged = await mapLimit(discovered, CONCURRENCY, attachImdbId);
    const withImdb = bridged.filter((row) => row.imdbId);
    console.log(`${kind}: ${discovered.length} discovered, ${withImdb.length} with an IMDb id`);
    const rated = await attachStats(withImdb);
    items.push(...rankKind(rated));
  }

  const payload = {
    by: "votes",
    asOf: new Date().toISOString(),
    count: items.length,
    items,
  };
  await mkdir(dirname(outPath), { recursive: true });
  await writeFile(outPath, `${JSON.stringify(payload)}\n`, "utf8");
  console.log(`wrote ${items.length} ranked rows to ${outPath}`);
}

main().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
