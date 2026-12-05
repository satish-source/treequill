export const BLOG_CATEGORIES = [
  { name: 'Tree Care', slug: 'tree-care' },
  { name: 'Planting Guides', slug: 'planting-guides' },
  { name: 'Schools & NGOs', slug: 'schools-and-ngos' },
  { name: 'Product Updates', slug: 'product-updates' }
] as const;

export function categoryToSlug(category: string): string {
  const found = BLOG_CATEGORIES.find((c) => c.name === category);
  if (found) return found.slug;
  return category.toLowerCase().replace(/&/g, 'and').replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');
}
