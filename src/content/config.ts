import { defineCollection, z } from 'astro:content';

const blog = defineCollection({
  type: 'content',
  schema: z.object({
    title: z.string().max(90),
    seoTitle: z.string().max(48),
    description: z.string().max(155),
    category: z.enum(['Tree Care', 'Planting Guides', 'Schools & NGOs', 'Product Updates']),
    authorName: z.string(),
    authorBio: z.string(),
    publishedAt: z.string(),
    updatedAt: z.string(),
    readingMinutes: z.number().int().min(1),
    relatedSlugs: z.array(z.string()).default([])
  })
});

const guides = defineCollection({
  type: 'content',
  schema: z.object({
    title: z.string().max(80),
    seoTitle: z.string().max(48),
    description: z.string().max(155),
    audience: z.string(),
    updatedAt: z.string(),
    relatedSpeciesSlugs: z.array(z.string()).default([])
  })
});

const changelog = defineCollection({
  type: 'content',
  schema: z.object({
    version: z.string(),
    title: z.string(),
    date: z.string()
  })
});

export const collections = { blog, guides, changelog };
