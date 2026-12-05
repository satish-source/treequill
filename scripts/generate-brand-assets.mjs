import { mkdirSync } from 'node:fs';
import path from 'node:path';
import sharp from 'sharp';

const root = process.cwd();

async function generateAssets() {
  mkdirSync(path.join(root, 'public/images/brand'), { recursive: true });
  mkdirSync(path.join(root, 'public/images/placeholders'), { recursive: true });
  mkdirSync(path.join(root, 'public/images/icons'), { recursive: true });

  const iconSvg = `
  <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512" width="512" height="512">
    <rect width="512" height="512" rx="96" fill="#163020" />
    <path d="M368 112C260 118 178 190 156 292C148 328 130 360 108 386L131 406C156 378 175 347 185 312C265 324 350 258 368 112Z" fill="#74C69D" />
    <path d="M172 322C219 272 278 212 341 148" stroke="#163020" stroke-width="22" stroke-linecap="round" />
  </svg>`;

  await sharp(Buffer.from(iconSvg)).resize(192, 192).png().toFile(path.join(root, 'public/images/icons/icon-192.png'));
  await sharp(Buffer.from(iconSvg)).resize(512, 512).png().toFile(path.join(root, 'public/images/icons/icon-512.png'));
  await sharp(Buffer.from(iconSvg)).resize(512, 512).png().toFile(path.join(root, 'public/images/icons/icon-maskable-512.png'));
  const ogSvg = `
  <svg xmlns="http://www.w3.org/2000/svg" width="1200" height="630" viewBox="0 0 1200 630">
    <rect width="1200" height="630" fill="#163020" />
    <rect x="48" y="48" width="1104" height="534" rx="24" fill="#1c3b28" stroke="#2E6F40" stroke-width="2" />
    <rect x="96" y="108" width="76" height="76" rx="18" fill="#2E6F40" />
    <path d="M155 123C139 124 126.5 135 123 150.5C121.8 155.8 119 160.6 115.7 164.6L119.2 167.5C122.9 163.3 125.8 158.6 127.4 153.4C139.6 155.1 152.7 145.2 155 123Z" fill="#FAF9F6" />
    <text x="96" y="275" font-family="Georgia, serif" font-size="64" font-weight="700" fill="#FAF9F6">Treequill</text>
    <text x="96" y="340" font-family="Arial, sans-serif" font-size="34" fill="#D4E6D9">Tree Planting Tracker</text>
    <text x="96" y="415" font-family="Arial, sans-serif" font-size="26" fill="#A5C7B0">Record every tree you plant and follow how it grows.</text>
    <text x="96" y="520" font-family="Arial, sans-serif" font-size="22" fill="#74C69D">treequill.com</text>
  </svg>`;

  await sharp(Buffer.from(ogSvg))
    .png()
    .toFile(path.join(root, 'public/images/brand/og-default.png'));

  const heroSvg = `
  <svg xmlns="http://www.w3.org/2000/svg" width="1200" height="800" viewBox="0 0 1200 800">
    <rect width="1200" height="800" fill="#F2EFE8" />
    <rect x="36" y="36" width="1128" height="728" rx="24" fill="#E6F0E8" stroke="#2E6F40" stroke-width="2" stroke-dasharray="10 10" />
    <circle cx="600" cy="340" r="96" fill="#163020" />
    <path d="M645 275C602 278 570 307 561 347C558 360 551 373 542 383L551 391C561 380 568 368 572 355C604 359 638 333 645 275Z" fill="#74C69D" />
    <text x="600" y="505" text-anchor="middle" font-family="Georgia, serif" font-size="32" font-weight="700" fill="#163020">Photo Slot: hero-planting.webp</text>
    <text x="600" y="550" text-anchor="middle" font-family="Arial, sans-serif" font-size="20" fill="#4B584F">1200 x 800 px — Place your real planting photo in /public/images/original/</text>
  </svg>`;

  await sharp(Buffer.from(heroSvg))
    .webp({ quality: 88 })
    .toFile(path.join(root, 'public/images/placeholders/hero-planting.webp'));

  const founderSvg = `
  <svg xmlns="http://www.w3.org/2000/svg" width="600" height="600" viewBox="0 0 600 600">
    <rect width="600" height="600" fill="#F2EFE8" />
    <rect x="24" y="24" width="552" height="552" rx="20" fill="#E6F0E8" stroke="#2E6F40" stroke-width="2" stroke-dasharray="8 8" />
    <circle cx="300" cy="240" r="70" fill="#163020" opacity="0.85" />
    <path d="M180 430C180 365 232 325 300 325C368 325 420 365 420 430" fill="#163020" opacity="0.85" />
    <text x="300" y="500" text-anchor="middle" font-family="Arial, sans-serif" font-size="20" fill="#163020">Founder portrait slot (600x600)</text>
  </svg>`;

  await sharp(Buffer.from(founderSvg))
    .webp({ quality: 88 })
    .toFile(path.join(root, 'public/images/placeholders/founder-slot.webp'));

  const speciesSvg = `
  <svg xmlns="http://www.w3.org/2000/svg" width="1200" height="675" viewBox="0 0 1200 675">
    <rect width="1200" height="675" fill="#F2EFE8" />
    <rect x="32" y="32" width="1136" height="611" rx="20" fill="#E6F0E8" stroke="#2E6F40" stroke-width="2" stroke-dasharray="10 10" />
    <text x="600" y="320" text-anchor="middle" font-family="Georgia, serif" font-size="34" font-weight="700" fill="#163020">Species Guide Visual Slot (1200 x 675)</text>
    <text x="600" y="365" text-anchor="middle" font-family="Arial, sans-serif" font-size="20" fill="#4B584F">Replace with a verified species photo in /public/images/original/</text>
  </svg>`;

  await sharp(Buffer.from(speciesSvg))
    .webp({ quality: 88 })
    .toFile(path.join(root, 'public/images/placeholders/species-guide-slot.webp'));

  console.log('Generated brand and placeholder assets successfully.');
}

generateAssets().catch((err) => {
  console.error(err);
  process.exit(1);
});
