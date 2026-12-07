# Image Credits & Asset Licensing Log

Every non-original image hosted in `public/images/` must be listed here with its source, author, original URL, and license.
Do **not** hotlink external URLs or use images from search results with unclear copyright.

| Local File | Type | Dimensions | Author / Creator | Source URL | License | Notes |
|---|---|---|---|---|---|---|
| `/images/brand/treequill-logo.svg` | Original SVG | 64x64 (vector) | Treequill project | Original work | Project proprietary / MIT | Wordmark emblem combining faceted leaf canopy, branches, golden seed breather eye, and quill nib |
| `/images/brand/favicon.svg` | Original SVG | 32x32 (vector) | Treequill project | Original work | Project proprietary / MIT | Simplified crisp browser tab icon derived from the Treequill emblem |
| `/images/brand/og-default.png` | Original raster | 1200x630 | Treequill project | Generated locally via Sharp | Project proprietary | Default Open Graph / social share card featuring Treequill emblem and `treequill.pages.dev` |
| `/images/icons/icon-192.png` | Original raster | 192x192 | Treequill project | Generated locally via Sharp | Project proprietary | PWA home screen icon generated from `treequill-logo.svg` |
| `/images/icons/icon-512.png` | Original raster | 512x512 | Treequill project | Generated locally via Sharp | Project proprietary | PWA splash/install icon generated from `treequill-logo.svg` |
| `/images/icons/icon-maskable-512.png` | Original raster | 512x512 | Treequill project | Generated locally via Sharp | Project proprietary | Adaptive maskable PWA icon with safe-zone padding generated from `treequill-logo.svg` |
| `/images/placeholders/hero-planting.webp` | Placeholder slot | 1200x800 | Treequill project | Generated SVG-to-WebP slot | Project proprietary | Legacy placeholder slot (superseded by `/images/original/hero-planting.webp`) |
| `/images/original/hero-planting.webp` | AI-generated photo (WebP) | 1200x800 | Generated for Treequill | Local project asset | Project proprietary | Homepage hero photograph showing tree planting with wooden stake and bamboo guard |
| `/images/original/growth-stage-day1.webp` | AI-generated photo (WebP) | 900x600 | Generated for Treequill | Local project asset | Project proprietary | 5-year example growth timeline: Day 1 newly planted sapling |
| `/images/original/growth-stage-year1.webp` | AI-generated photo (WebP) | 900x600 | Generated for Treequill | Local project asset | Project proprietary | 5-year example growth timeline: Year 1 established sapling |
| `/images/original/growth-stage-year3.webp` | AI-generated photo (WebP) | 900x600 | Generated for Treequill | Local project asset | Project proprietary | 5-year example growth timeline: Year 3 young tree |
| `/images/original/growth-stage-year5.webp` | AI-generated photo (WebP) | 900x600 | Generated for Treequill | Local project asset | Project proprietary | 5-year example growth timeline: Year 5 mature canopy tree |
| `/images/original/biome-tropical-grove.webp` | AI-generated photo (WebP) | 1200x675 | Generated for Treequill | Local project asset | Project proprietary | Habitat reference photograph for South Asia & tropical species planting guides |
| `/images/original/biome-arid-coastal.webp` | AI-generated photo (WebP) | 1200x675 | Generated for Treequill | Local project asset | Project proprietary | Habitat reference photograph for arid, savanna, Mediterranean & coastal species guides |
| `/images/original/biome-temperate-grove.webp` | AI-generated photo (WebP) | 1200x675 | Generated for Treequill | Local project asset | Project proprietary | Habitat reference photograph for temperate & woodland species guides |
| `/images/placeholders/founder-slot.webp` | Placeholder slot | 600x600 | Treequill project | Generated SVG-to-WebP slot | Project proprietary | Replace with founder portrait in `/public/images/original/` |
| `/images/placeholders/species-guide-slot.webp` | Placeholder slot | 1200x675 | Treequill project | Generated SVG-to-WebP slot | Project proprietary | Default species / guide OG card until real photos are added |
| `/images/original/coast-redwood.webp` (`-800.webp`) | Photograph (WebP) | 1200x675 & 800x450 | [REPLACE: Photographer / User upload] | [REPLACE: Source URL or personal photo] | [REPLACE: License / Original] | Coast Redwood (*Sequoia sempervirens*) canopy photo used on `/trees/redwood-tree-planting-guide` |

## Adding Your Own Photos
1. Place real photographs in `public/images/original/` (prefer `.webp` or `.avif` at `<= 250 KB`).
2. Update the image path in `src/config/site.ts` or the corresponding content markdown/JSON entry.
3. Add a row to the table above if the photo comes from Unsplash, Pexels, or Pixabay (include photographer name, photo URL, and license).
