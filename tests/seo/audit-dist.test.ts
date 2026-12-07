import { existsSync, readdirSync, readFileSync, statSync } from 'node:fs';
import path from 'node:path';
import * as cheerio from 'cheerio';
import { describe, expect, it } from 'vitest';

const ROOT = process.cwd();
const DIST_DIR = path.join(ROOT, 'dist');
const SRC_DIR = path.join(ROOT, 'src');

function walkFiles(dir: string, exts: string[]): string[] {
  if (!existsSync(dir)) return [];
  const results: string[] = [];
  for (const entry of readdirSync(dir)) {
    const full = path.join(dir, entry);
    const st = statSync(full);
    if (st.isDirectory()) {
      results.push(...walkFiles(full, exts));
    } else if (exts.some((ext) => full.endsWith(ext))) {
      results.push(full);
    }
  }
  return results;
}

const NON_INDEXABLE_PREFIXES = [
  '/app',
  '/login',
  '/signup',
  '/verify-email',
  '/forgot-password',
  '/reset-password',
  '/u',
  '/verify',
  '/leaderboard',
  '/offline',
  '/404'
];

function routeFromDistHtml(filePath: string): string {
  const rel = path.relative(DIST_DIR, filePath).replace(/\\/g, '/');
  if (rel === 'index.html') return '/';
  if (rel.endsWith('/index.html')) return `/${rel.slice(0, -'/index.html'.length)}`;
  return `/${rel.replace(/\.html$/, '')}`;
}

describe('Built static site SEO & brand verification', () => {
  const htmlFiles = walkFiles(DIST_DIR, ['.html']);

  it('has built static HTML pages in dist/', () => {
    expect(htmlFiles.length).toBeGreaterThan(0);
    expect(existsSync(path.join(DIST_DIR, 'robots.txt'))).toBe(true);
    expect(existsSync(path.join(DIST_DIR, 'sitemap-index.xml'))).toBe(true);
  });

  it('enforces title <= 60, description <= 155, canonical, single H1, valid JSON-LD, and robots/sitemap hygiene', () => {
    const sitemap0Path = path.join(DIST_DIR, 'sitemap-0.xml');
    const sitemapXml = existsSync(sitemap0Path) ? readFileSync(sitemap0Path, 'utf8') : '';
    const sitemapPaths = sitemapXml
      ? cheerio
          .load(sitemapXml, { xmlMode: true })('url > loc')
          .map((_, el) => {
            const rawLoc = cheerio.load(el).text().trim();
            const pathname = new URL(rawLoc).pathname.replace(/\/+$/, '');
            return pathname === '' ? '/' : pathname;
          })
          .get()
      : [];

    for (const file of htmlFiles) {
      const route = routeFromDistHtml(file);
      const html = readFileSync(file, 'utf8');
      const $ = cheerio.load(html);

      const title = $('title').text().trim();
      const description = $('meta[name="description"]').attr('content')?.trim() ?? '';
      const canonical = $('link[rel="canonical"]').attr('href')?.trim() ?? '';
      const robots = $('meta[name="robots"]').attr('content')?.trim() ?? '';
      const h1Count = $('h1').length;

      expect(title.length, `${route}: missing or >60 char title (${title})`).toBeGreaterThan(0);
      expect(title.length, `${route}: title exceeds 60 chars (${title})`).toBeLessThanOrEqual(60);
      expect(description.length, `${route}: missing description`).toBeGreaterThan(0);
      expect(description.length, `${route}: description exceeds 155 chars`).toBeLessThanOrEqual(155);
      expect(canonical, `${route}: missing canonical link`).toMatch(/^https?:\/\//);

      // Validate all JSON-LD scripts parse cleanly
      $('script[type="application/ld+json"]').each((_, el) => {
        const raw = $(el).html() || '';
        expect(() => JSON.parse(raw), `${route}: invalid JSON-LD`).not.toThrow();
      });

      const isNonIndexable = NON_INDEXABLE_PREFIXES.some(
        (prefix) => route === prefix || route.startsWith(`${prefix}/`)
      );

      if (isNonIndexable) {
        expect(robots, `${route}: non-indexable route must set noindex`).toContain('noindex');
        expect(sitemapPaths, `${route}: non-indexable route leaked into sitemap`).not.toContain(route);
      } else {
        expect(h1Count, `${route}: expected exactly 1 H1 in static HTML, found ${h1Count}`).toBe(1);
        expect(robots, `${route}: public route must be indexable`).toContain('index');
        expect(sitemapPaths, `${route}: public route missing from sitemap-0.xml`).toContain(route);
      }
    }
  });

  it('ensures old name "Tree Planting Tracker" appears only in the allowed full title, never as standalone brand', () => {
    const checkDirs = [
      SRC_DIR,
      path.join(ROOT, 'public'),
      path.join(ROOT, 'supabase')
    ];
    const sourceFiles = checkDirs.flatMap((dir) =>
      walkFiles(dir, ['.ts', '.tsx', '.astro', '.mdx', '.json', '.sql', '.webmanifest'])
    );
    for (const file of sourceFiles) {
      const text = readFileSync(file, 'utf8');
      const matches = text.match(/Tree Planting Tracker/gi) ?? [];
      if (matches.length > 0) {
        // Every occurrence must be part of "Treequill: Tree Planting Tracker"
        const sanitized = text.replace(/Treequill:\s*Tree Planting Tracker/g, '');
        expect(
          sanitized,
          `Found standalone "Tree Planting Tracker" outside "Treequill: Tree Planting Tracker" in ${path.relative(ROOT, file)}`
        ).not.toMatch(/Tree Planting Tracker/i);
      }
    }
  });
});
