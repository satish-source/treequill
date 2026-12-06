const rawSiteUrl =
  (typeof import.meta !== 'undefined' && import.meta.env?.PUBLIC_SITE_URL) ||
  (typeof process !== 'undefined' && process.env?.PUBLIC_SITE_URL) ||
  'https://treequill.pages.dev';

export const siteConfig = {
  brandName: 'Treequill',
  fullTitle: 'Treequill: Tree Planting Tracker',
  tagline: 'Record every tree you plant and follow how it grows.',
  description:
    'Record every tree you plant and follow how it grows. Map planting sites, track survival check-ins, and share verified reports for teams and schools.',
  domain: 'treequill.com',
  siteUrl: rawSiteUrl.replace(/\/+$/, ''),
  locale: 'en_US',
  language: 'en',
  themeColor: '#163020',
  googleSiteVerification: 'YpmdCWM_Avm8Omo8lYHze7GQWBo_KZ5gbqUBDCg6AWY',
  emails: {
    support: 'kavachavyuha@gmail.com',
    contact: 'hello@treequill.com',
    privacy: 'privacy@treequill.com'
  },
  social: {
    xHandle: '@treequill',
    xUrl: 'https://x.com/treequill',
    githubUrl: 'https://github.com/treequill',
    instagramUrl: 'https://instagram.com/treequill',
    linkedinUrl: 'https://linkedin.com/company/treequill'
  },
  founder: {
    name: '[REPLACE: Founder Full Name]',
    role: 'Founder, Treequill',
    bio: '[REPLACE: Two or three honest sentences about who built Treequill, where you are based, and why you maintain this software.]',
    photo: '/images/placeholders/founder-slot.webp',
    photoAlt: 'Portrait placeholder slot for the Treequill founder'
  },
  assets: {
    logoMark: '/images/brand/treequill-logo.svg',
    favicon: '/images/brand/favicon.svg',
    defaultOgImage: '/images/brand/og-default.png'
  },
  plans: {
    free: {
      id: 'free',
      name: 'Free',
      monthlyUsd: 0,
      yearlyUsd: 0,
      treeLimit: 25,
      summary: 'For individuals getting started with backyard or community planting.'
    },
    pro: {
      id: 'pro',
      name: 'Pro',
      monthlyUsd: 9,
      yearlyUsd: 79,
      trialDays: 14,
      summary: 'For dedicated growers tracking survival, growth photos, and certificates.'
    },
    team: {
      id: 'team',
      name: 'Team',
      monthlyUsd: 29,
      yearlyUsd: 249,
      trialDays: 14,
      includedSeats: 5,
      summary: 'For schools, NGOs, and companies running shared drives and branded reports.'
    }
  },
  nav: [
    { label: 'How it works', href: '/how-it-works' },
    { label: 'Species guides', href: '/trees' },
    { label: 'Planting guides', href: '/guides' },
    { label: 'Blog', href: '/blog' },
    { label: 'Pricing', href: '/pricing' }
  ],
  footer: {
    product: [
      { label: 'How it works', href: '/how-it-works' },
      { label: 'Community growth feed', href: '/leaderboard' },
      { label: 'Nature morals & 5-year example', href: '/nature-thoughts' },
      { label: 'Pricing', href: '/pricing' },
      { label: 'Species guides', href: '/trees' },
      { label: 'Planting guides', href: '/guides' },
      { label: 'CO2 & survival methodology', href: '/methodology' },
      { label: 'Changelog', href: '/changelog' }
    ],
    company: [
      { label: 'About', href: '/about' },
      { label: 'Blog', href: '/blog' },
      { label: 'FAQ', href: '/faq' },
      { label: 'Contact', href: '/contact' }
    ],
    legal: [
      { label: 'Privacy Policy', href: '/privacy' },
      { label: 'Terms of Service', href: '/terms' },
      { label: 'Refund Policy', href: '/refund-policy' },
      { label: 'Cookie Notice', href: '/cookies' }
    ]
  }
} as const;

export type SiteConfig = typeof siteConfig;
