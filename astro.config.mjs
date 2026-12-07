import { defineConfig } from 'astro/config';
import react from '@astrojs/react';
import mdx from '@astrojs/mdx';
import sitemap from '@astrojs/sitemap';
import tailwindcss from '@tailwindcss/vite';

const siteUrl = (process.env.PUBLIC_SITE_URL || 'https://treequill.pages.dev').replace(/\/+$/, '');

const NON_INDEXABLE_PATHS = [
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

export default defineConfig({
  site: siteUrl,
  output: 'static',
  trailingSlash: 'never',
  build: {
    format: 'directory'
  },
  integrations: [
    react(),
    mdx(),
    sitemap({
      filter: (page) => {
        const pathname = new URL(page).pathname.replace(/\/+$/, '') || '/';
        return !NON_INDEXABLE_PATHS.some(
          (blocked) => pathname === blocked || pathname.startsWith(`${blocked}/`)
        );
      },
      serialize: (item) => ({
        ...item,
        lastmod: new Date().toISOString()
      })
    })
  ],
  vite: {
    plugins: [tailwindcss()]
  }
});
