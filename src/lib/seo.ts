import { siteConfig } from '@/config/site';

export interface BreadcrumbItem {
  name: string;
  href: string;
}

export interface FaqEntry {
  question: string;
  answer: string;
}

export function buildCanonicalUrl(pathname: string): string {
  const cleanPath = pathname === '/' ? '/' : `/${pathname.replace(/^\/+|\/+$/g, '')}`;
  return `${siteConfig.siteUrl}${cleanPath === '/' ? '/' : cleanPath}`;
}

export function formatPageTitle(topic?: string): string {
  if (!topic) return siteConfig.fullTitle;
  const suffix = ` | ${siteConfig.brandName}`;
  const full = `${topic}${suffix}`;
  if (full.length <= 60) return full;
  // Keep titles <= 60 chars cleanly if a subpage passes a long topic
  const maxTopicLen = 60 - suffix.length;
  return `${topic.slice(0, maxTopicLen - 1).trimEnd()}…${suffix}`;
}

export function organizationSchema() {
  return {
    '@context': 'https://schema.org',
    '@type': 'Organization',
    name: siteConfig.brandName,
    url: siteConfig.siteUrl,
    logo: `${siteConfig.siteUrl}${siteConfig.assets.logoMark}`,
    email: siteConfig.emails.contact,
    sameAs: [
      siteConfig.social.xUrl,
      siteConfig.social.githubUrl,
      siteConfig.social.instagramUrl,
      siteConfig.social.linkedinUrl
    ]
  };
}

export function webSiteSchema() {
  return {
    '@context': 'https://schema.org',
    '@type': 'WebSite',
    name: siteConfig.brandName,
    alternateName: siteConfig.fullTitle,
    url: siteConfig.siteUrl,
    description: siteConfig.tagline
  };
}

export function breadcrumbSchema(items: BreadcrumbItem[]) {
  return {
    '@context': 'https://schema.org',
    '@type': 'BreadcrumbList',
    itemListElement: items.map((item, idx) => ({
      '@type': 'ListItem',
      position: idx + 1,
      name: item.name,
      item: buildCanonicalUrl(item.href)
    }))
  };
}

export function articleSchema(input: {
  title: string;
  description: string;
  pathname: string;
  imagePath: string;
  publishedAt: string;
  updatedAt?: string;
  authorName: string;
  type?: 'Article' | 'BlogPosting';
}) {
  return {
    '@context': 'https://schema.org',
    '@type': input.type ?? 'BlogPosting',
    headline: input.title,
    description: input.description,
    mainEntityOfPage: buildCanonicalUrl(input.pathname),
    image: [`${siteConfig.siteUrl}${input.imagePath}`],
    datePublished: input.publishedAt,
    dateModified: input.updatedAt ?? input.publishedAt,
    author: {
      '@type': 'Person',
      name: input.authorName
    },
    publisher: {
      '@type': 'Organization',
      name: siteConfig.brandName,
      logo: {
        '@type': 'ImageObject',
        url: `${siteConfig.siteUrl}${siteConfig.assets.logoMark}`
      }
    }
  };
}

export function faqSchema(entries: FaqEntry[]) {
  return {
    '@context': 'https://schema.org',
    '@type': 'FAQPage',
    mainEntity: entries.map((entry) => ({
      '@type': 'Question',
      name: entry.question,
      acceptedAnswer: {
        '@type': 'Answer',
        text: entry.answer
      }
    }))
  };
}

export function softwareApplicationSchema() {
  return {
    '@context': 'https://schema.org',
    '@type': 'SoftwareApplication',
    name: siteConfig.fullTitle,
    applicationCategory: 'LifestyleApplication',
    operatingSystem: 'Web',
    url: siteConfig.siteUrl,
    description: siteConfig.description,
    offers: [
      {
        '@type': 'Offer',
        name: siteConfig.plans.free.name,
        price: String(siteConfig.plans.free.monthlyUsd),
        priceCurrency: 'USD'
      },
      {
        '@type': 'Offer',
        name: `${siteConfig.plans.pro.name} (Monthly)`,
        price: String(siteConfig.plans.pro.monthlyUsd),
        priceCurrency: 'USD'
      },
      {
        '@type': 'Offer',
        name: `${siteConfig.plans.team.name} (Monthly)`,
        price: String(siteConfig.plans.team.monthlyUsd),
        priceCurrency: 'USD'
      }
    ]
  };
}
