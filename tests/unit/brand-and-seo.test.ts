import { describe, expect, it } from 'vitest';
import { siteConfig } from '@/config/site';
import { isValidSupabaseConfig } from '@/lib/supabase';
import {
  buildCanonicalUrl,
  formatPageTitle,
  organizationSchema,
  softwareApplicationSchema,
  webSiteSchema
} from '@/lib/seo';

describe('Treequill brand config & SEO helpers', () => {
  it('uses Treequill as the brand name and exact homepage title', () => {
    expect(siteConfig.brandName).toBe('Treequill');
    expect(siteConfig.fullTitle).toBe('Treequill: Tree Planting Tracker');
    expect(siteConfig.tagline).toBe('Record every tree you plant and follow how it grows.');
    expect(siteConfig.description.length).toBeLessThanOrEqual(155);
    expect(formatPageTitle()).toBe('Treequill: Tree Planting Tracker');
  });

  it('formats subpage titles under 60 characters with Treequill suffix', () => {
    const title = formatPageTitle('Pricing Plans');
    expect(title).toBe('Pricing Plans | Treequill');
    expect(title.length).toBeLessThanOrEqual(60);

    const longTitle = formatPageTitle('A Very Long Species Guide Page Topic That Exceeds Sixty Characters');
    expect(longTitle.endsWith(' | Treequill')).toBe(true);
    expect(longTitle.length).toBeLessThanOrEqual(60);
  });

  it('normalizes canonical URLs without trailing slashes on subpaths', () => {
    expect(buildCanonicalUrl('/')).toBe(`${siteConfig.siteUrl}/`);
    expect(buildCanonicalUrl('/trees/neem-tree-planting-guide/')).toBe(
      `${siteConfig.siteUrl}/trees/neem-tree-planting-guide`
    );
  });

  it('builds honest structured data with zero fake review stars', () => {
    const org = organizationSchema();
    const site = webSiteSchema();
    const app = softwareApplicationSchema();

    expect(org.name).toBe('Treequill');
    expect(site.name).toBe('Treequill');
    expect('aggregateRating' in app).toBe(false);
    expect(app.offers).toHaveLength(3);
  });

  it('rejects CI and template placeholder Supabase credentials', () => {
    expect(isValidSupabaseConfig('https://example.supabase.co', 'example-anon-key')).toBe(false);
    expect(isValidSupabaseConfig('https://your-project-ref.supabase.co', 'replace-with-key')).toBe(false);
    expect(isValidSupabaseConfig('', 'some-key')).toBe(false);
    expect(isValidSupabaseConfig('https://myproj.supabase.co', 'sb_publishable_12345')).toBe(true);
  });
});
