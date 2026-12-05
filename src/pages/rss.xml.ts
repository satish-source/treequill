import rss from '@astrojs/rss';
import { getCollection } from 'astro:content';
import { siteConfig } from '@/config/site';

export async function GET() {
  const posts = (await getCollection('blog')).sort(
    (a, b) => new Date(b.data.publishedAt).getTime() - new Date(a.data.publishedAt).getTime()
  );

  return rss({
    title: `${siteConfig.brandName} Journal`,
    description: siteConfig.description,
    site: siteConfig.siteUrl,
    items: posts.map((post) => ({
      title: post.data.title,
      pubDate: new Date(post.data.publishedAt),
      description: post.data.description,
      link: `/blog/${post.slug}`
    }))
  });
}
