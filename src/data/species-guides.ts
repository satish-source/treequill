export interface SpeciesGuide {
  slug: string;
  commonName: string;
  scientificName: string;
  family: string;
  region: string;
  climateZones: string[];
  seoTitle: string; // <= 48 chars so "<seoTitle> | Treequill" <= 60
  metaDescription: string; // <= 155 chars
  overview: string;
  howToPlant: string[];
  bestSeason: string;
  soilAndWater: string;
  growthRate: string;
  commonProblems: string;
  uses: string[];
  spacing: string;
  recommendedGuard: string;
  imagePath: string;
  image800Path?: string;
  imageAlt: string;
  imageCaption: string;
  careCalendar: {
    spring: string;
    summer: string;
    autumn: string;
    winter: string;
  };
  faqs: Array<{ question: string; answer: string }>;
  relatedSlugs: string[];
  relatedGuideSlug: string;
}

interface RawSpeciesInput {
  slug: string;
  commonName: string;
  scientificName: string;
  family: string;
  region: string;
  climateZones: string[];
  bestSeason: string;
  soil: string;
  water: string;
  growthRate: string;
  spacing: string;
  commonProblems: string;
  uses: string[];
  relatedSlugs: string[];
  relatedGuideSlug: string;
  climateNote: string;
  imagePath?: string;
  image800Path?: string;
  imageAlt?: string;
  imageCaption?: string;
}

const RAW_SPECIES: RawSpeciesInput[] = [
  {
    slug: 'neem-tree-planting-guide',
    commonName: 'Neem',
    scientificName: 'Azadirachta indica',
    family: 'Meliaceae',
    region: 'South Asia',
    climateZones: ['Tropical', 'Subtropical', 'Semi-arid'],
    bestSeason: 'Onset of monsoon or early spring when soil is workable.',
    soil: 'Well-drained sandy loam to black cotton soil; tolerates poor rocky ground (pH 6.0-8.0).',
    water: 'Water deeply once or twice weekly in the first dry season; drought-hardy once established.',
    growthRate: 'Moderate to fast: roughly 1-1.5 m per year in favorable sun.',
    spacing: '5-7 m from buildings and neighboring canopy trees.',
    commonProblems: 'Waterlogging causes root rot; young shoots may see scale insects or frost damage below 4 C.',
    uses: ['Shade & Cooling', 'Medicinal', 'Soil Conservation', 'Windbreak'],
    relatedSlugs: ['peepal-tree-planting-guide', 'banyan-tree-planting-guide', 'moringa-tree-planting-guide'],
    relatedGuideSlug: 'monsoon-tropical-planting',
    climateNote: 'Requires full sun and frost-free winters for reliable year-one establishment.'
  },
  {
    slug: 'mango-tree-planting-guide',
    commonName: 'Mango',
    scientificName: 'Mangifera indica',
    family: 'Anacardiaceae',
    region: 'South & Southeast Asia',
    climateZones: ['Tropical', 'Subtropical'],
    bestSeason: 'Early monsoon or late spring after frost risk passes.',
    soil: 'Deep, well-drained alluvial or loamy soil (pH 5.5-7.5); avoid standing water.',
    water: 'Regular moisture every 5-7 days during year one; reduce irrigation before flowering.',
    growthRate: 'Moderate: 0.6-1.0 m per year depending on cultivar and rootstock.',
    spacing: '8-10 m for standard grafted cultivars.',
    commonProblems: 'Powdery mildew on panicles, anthracnose in humid summers, and mango hoppers.',
    uses: ['Fruit Production', 'Shade & Cooling', 'Backyard Orchards'],
    relatedSlugs: ['guava-tree-planting-guide', 'jamun-tree-planting-guide', 'amla-tree-planting-guide'],
    relatedGuideSlug: 'monsoon-tropical-planting',
    climateNote: 'Grafted saplings fruit sooner and stay easier to prune than seed-grown trees.'
  },
  {
    slug: 'banyan-tree-planting-guide',
    commonName: 'Banyan',
    scientificName: 'Ficus benghalensis',
    family: 'Moraceae',
    region: 'South Asia',
    climateZones: ['Tropical', 'Subtropical'],
    bestSeason: 'Start of rainy season.',
    soil: 'Adaptable across loamy, sandy, and clay soils if drained.',
    water: 'Keep soil evenly moist in year one; highly resilient once prop roots develop.',
    growthRate: 'Moderate early, spreading widely over decades.',
    spacing: 'At least 15-20 m clear of foundations, paved roads, and pipes.',
    commonProblems: 'Aggressive root spread near masonry; figs attract birds and bats.',
    uses: ['Shade & Cooling', 'Wildlife Habitat', 'Community Commons'],
    relatedSlugs: ['peepal-tree-planting-guide', 'neem-tree-planting-guide', 'tamarind-tree-planting-guide'],
    relatedGuideSlug: 'urban-shade-tree-planting',
    climateNote: 'Reserve for large parks, campuses, and village commons due to aerial prop roots.'
  },
  {
    slug: 'peepal-tree-planting-guide',
    commonName: 'Peepal',
    scientificName: 'Ficus religiosa',
    family: 'Moraceae',
    region: 'South Asia',
    climateZones: ['Tropical', 'Subtropical'],
    bestSeason: 'Early monsoon.',
    soil: 'Tolerates wide pH ranges and poor urban soils.',
    water: 'Moderate watering for the first 12 months; very drought tolerant after year two.',
    growthRate: 'Fast in warm humid climates: up to 1.2-1.8 m annually while young.',
    spacing: '12-15 m away from walls and drains.',
    commonProblems: 'Vigorous surface roots can lift sidewalks or infiltrate cracks.',
    uses: ['Wildlife Habitat', 'Shade & Cooling', 'Public Parks'],
    relatedSlugs: ['banyan-tree-planting-guide', 'neem-tree-planting-guide', 'jamun-tree-planting-guide'],
    relatedGuideSlug: 'school-tree-planting-guide',
    climateNote: 'Supports high local bird and pollinator activity throughout dry seasons.'
  },
  {
    slug: 'moringa-tree-planting-guide',
    commonName: 'Moringa',
    scientificName: 'Moringa oleifera',
    family: 'Moringaceae',
    region: 'South Asia & East Africa',
    climateZones: ['Tropical', 'Semi-arid'],
    bestSeason: 'Warm spring or early rainy season.',
    soil: 'Sandy or loamy well-drained soil; dislikes heavy clay and wet feet.',
    water: 'Light, regular moisture for 6-8 weeks; minimal water once taproot sets.',
    growthRate: 'Very fast: often 2-3 m in year one; pinch growing tip to encourage branching.',
    spacing: '3-4 m apart in kitchen gardens or agroforestry rows.',
    commonProblems: 'Root rot in soggy soil and caterpillars on tender leaves.',
    uses: ['Fruit & Food', 'Soil Conservation', 'Agroforestry'],
    relatedSlugs: ['neem-tree-planting-guide', 'amla-tree-planting-guide', 'acacia-tree-planting-guide'],
    relatedGuideSlug: 'school-tree-planting-guide',
    climateNote: 'Prune at 1.2-1.5 m height so pods and leaves remain easy to harvest.'
  },
  {
    slug: 'teak-tree-planting-guide',
    commonName: 'Teak',
    scientificName: 'Tectona grandis',
    family: 'Lamiaceae',
    region: 'South & Southeast Asia',
    climateZones: ['Tropical'],
    bestSeason: 'Beginning of monsoon rains.',
    soil: 'Deep, fertile, well-drained alluvium (pH 6.5-7.5).',
    water: 'Seasonal rainfall plus dry-season irrigation in year one.',
    growthRate: 'Fast straight trunk growth: 1.5-2 m per year on deep soils.',
    spacing: '3-4 m in woodlots with planned thinning.',
    commonProblems: 'Teak defoliator caterpillars and poor form in shallow compacted soils.',
    uses: ['Timber & Agroforestry', 'Long-term Farm Plots'],
    relatedSlugs: ['neem-tree-planting-guide', 'tamarind-tree-planting-guide', 'cedar-tree-planting-guide'],
    relatedGuideSlug: 'ngo-reforestation-tracking',
    climateNote: 'Best planted in mixed blocks rather than pure monocultures to support soil health.'
  },
  {
    slug: 'amla-tree-planting-guide',
    commonName: 'Amla',
    scientificName: 'Phyllanthus emblica',
    family: 'Phyllanthaceae',
    region: 'South Asia',
    climateZones: ['Tropical', 'Subtropical'],
    bestSeason: 'Monsoon (July-August) or early spring with irrigation.',
    soil: 'Sandy loam to slightly alkaline soils (pH 6.0-8.5).',
    water: 'Fortnightly watering in dry periods during the first two years.',
    growthRate: 'Moderate: 0.6-1.0 m per year.',
    spacing: '6-8 m apart.',
    commonProblems: 'Bark-eating caterpillars and fruit rust in humid pockets.',
    uses: ['Fruit Production', 'Medicinal', 'Agroforestry'],
    relatedSlugs: ['mango-tree-planting-guide', 'moringa-tree-planting-guide', 'jamun-tree-planting-guide'],
    relatedGuideSlug: 'monsoon-tropical-planting',
    climateNote: 'Hardy across dry upland farms where more demanding fruit trees fail.'
  },
  {
    slug: 'jamun-tree-planting-guide',
    commonName: 'Jamun',
    scientificName: 'Syzygium cumini',
    family: 'Myrtaceae',
    region: 'South & Southeast Asia',
    climateZones: ['Tropical', 'Subtropical'],
    bestSeason: 'Monsoon or spring.',
    soil: 'Deep loam; tolerates periodic waterlogging better than mango.',
    water: 'Weekly irrigation in dry weather for the first two summers.',
    growthRate: 'Moderate: dense evergreen crown forms within 4-5 years.',
    spacing: '8-10 m for avenues and orchards.',
    commonProblems: 'Leaf-eating caterpillars and whiteflies on shaded shoots.',
    uses: ['Fruit Production', 'Shade & Cooling', 'Wildlife Habitat'],
    relatedSlugs: ['mango-tree-planting-guide', 'amla-tree-planting-guide', 'neem-tree-planting-guide'],
    relatedGuideSlug: 'urban-shade-tree-planting',
    climateNote: 'Reliable avenue shade tree that feeds local birds and fruit bats.'
  },
  {
    slug: 'tamarind-tree-planting-guide',
    commonName: 'Tamarind',
    scientificName: 'Tamarindus indica',
    family: 'Fabaceae',
    region: 'Tropical Africa & South Asia',
    climateZones: ['Tropical', 'Semi-arid'],
    bestSeason: 'Start of rainy season.',
    soil: 'Deep sandy loam or red soil; avoids standing water.',
    water: 'Low water once established; irrigate weekly in year-one dry spells.',
    growthRate: 'Slow to moderate early, developing a long-lived spreading canopy.',
    spacing: '10-12 m apart.',
    commonProblems: 'Pod borers and powdery mildew on young leaves.',
    uses: ['Fruit Production', 'Shade & Cooling', 'Roadside Shelter'],
    relatedSlugs: ['neem-tree-planting-guide', 'baobab-tree-planting-guide', 'acacia-tree-planting-guide'],
    relatedGuideSlug: 'monsoon-tropical-planting',
    climateNote: 'Deep root system handles seasonal drought and strong winds.'
  },
  {
    slug: 'coconut-palm-planting-guide',
    commonName: 'Coconut Palm',
    scientificName: 'Cocos nucifera',
    family: 'Arecaceae',
    region: 'Coastal Tropics',
    climateZones: ['Tropical Coastal'],
    bestSeason: 'Before or during onset of coastal monsoon.',
    soil: 'Sandy coastal loam or well-drained laterite with organic mulch.',
    water: 'Consistent moisture year-round; mulch ring helps conserve water in dry months.',
    growthRate: 'Moderate: dwarf types fruit in 4-5 years, tall varieties in 6-8 years.',
    spacing: '7.5-8.5 m grid spacing.',
    commonProblems: 'Rhinoceros beetle and bud rot during heavy stagnant rains.',
    uses: ['Fruit Production', 'Coastal Windbreak', 'Agroforestry'],
    relatedSlugs: ['date-palm-planting-guide', 'mangrove-tree-planting-guide', 'mango-tree-planting-guide'],
    relatedGuideSlug: 'monsoon-tropical-planting',
    climateNote: 'Protect the central growing bud from beetles during establishment.'
  },
  {
    slug: 'mangrove-tree-planting-guide',
    commonName: 'Red Mangrove',
    scientificName: 'Rhizophora mangle',
    family: 'Rhizophoraceae',
    region: 'Tropical & Subtropical Coasts',
    climateZones: ['Tropical Coastal'],
    bestSeason: 'Calm tidal season away from peak storm swells.',
    soil: 'Intertidal mudflat or brackish silty sand; never dry upland soil.',
    water: 'Natural tidal inundation; do not plant above high-tide reach.',
    growthRate: 'Moderate: prop roots anchor sediment within 1-2 years.',
    spacing: '1-1.5 m in restoration zones.',
    commonProblems: 'High wave energy washing out propagules or algal smothering.',
    uses: ['Soil Conservation', 'Coastal Protection', 'Wildlife Habitat'],
    relatedSlugs: ['coconut-palm-planting-guide', 'willow-tree-planting-guide', 'baobab-tree-planting-guide'],
    relatedGuideSlug: 'ngo-reforestation-tracking',
    climateNote: 'Hydrology and tidal elevation determine survival more than fertilizer.'
  },
  {
    slug: 'baobab-tree-planting-guide',
    commonName: 'African Baobab',
    scientificName: 'Adansonia digitata',
    family: 'Malvaceae',
    region: 'Sub-Saharan Africa',
    climateZones: ['Semi-arid', 'Savanna'],
    bestSeason: 'Early rainy season.',
    soil: 'Deep sandy or rocky well-drained soils; zero tolerance for waterlogging.',
    water: 'Moderate watering in first dry season; thrives on seasonal rains thereafter.',
    growthRate: 'Moderate in good warmth; trunk thickens noticeably over years.',
    spacing: '15+ m clearance.',
    commonProblems: 'Livestock browsing young seedlings and frost injury.',
    uses: ['Fruit & Food', 'Wildlife Habitat', 'Community Landmark'],
    relatedSlugs: ['acacia-tree-planting-guide', 'shea-tree-planting-guide', 'tamarind-tree-planting-guide'],
    relatedGuideSlug: 'ngo-reforestation-tracking',
    climateNote: 'Guard young saplings from goats and cattle for the first 3-4 years.'
  },
  {
    slug: 'acacia-tree-planting-guide',
    commonName: 'Umbrella Acacia',
    scientificName: 'Vachellia tortilis',
    family: 'Fabaceae',
    region: 'Africa & Middle East',
    climateZones: ['Arid', 'Semi-arid'],
    bestSeason: 'After the first soaking seasonal rains.',
    soil: 'Sandy, gravelly, or alkaline arid soils.',
    water: 'Minimal supplemental water after first 3 months of establishment.',
    growthRate: 'Moderate: forms hardy thorny canopy even in low rainfall.',
    spacing: '6-8 m apart.',
    commonProblems: 'Browsing animals and bruchid beetles on seed pods.',
    uses: ['Soil Conservation', 'Shade & Cooling', 'Fodder'],
    relatedSlugs: ['baobab-tree-planting-guide', 'shea-tree-planting-guide', 'date-palm-planting-guide'],
    relatedGuideSlug: 'ngo-reforestation-tracking',
    climateNote: 'Fixes nitrogen and stabilizes dryland soils for companion grasses.'
  },
  {
    slug: 'shea-tree-planting-guide',
    commonName: 'Shea Tree',
    scientificName: 'Vitellaria paradoxa',
    family: 'Sapotaceae',
    region: 'West & Central Africa',
    climateZones: ['Savanna', 'Semi-arid'],
    bestSeason: 'Early rainy season with fresh seed or protected nursery seedling.',
    soil: 'Dry sandy-clay savanna soils without standing water.',
    water: 'Water only during prolonged dry spells in year one.',
    growthRate: 'Slow initial shoot growth while taproot anchors deeply.',
    spacing: '10-12 m in parkland agroforestry.',
    commonProblems: 'Taproot damage during transplanting and parasitic mistletoe later.',
    uses: ['Agroforestry', 'Soil Conservation', 'Community Livelihoods'],
    relatedSlugs: ['baobab-tree-planting-guide', 'acacia-tree-planting-guide', 'tamarind-tree-planting-guide'],
    relatedGuideSlug: 'ngo-reforestation-tracking',
    climateNote: 'Avoid bending the long taproot when moving seedlings from nursery bags.'
  },
  {
    slug: 'olive-tree-planting-guide',
    commonName: 'Olive',
    scientificName: 'Olea europaea',
    family: 'Oleaceae',
    region: 'Mediterranean',
    climateZones: ['Mediterranean', 'Warm Temperate'],
    bestSeason: 'Spring or mild autumn.',
    soil: 'Stony, calcareous, fast-draining loam (pH 6.5-8.0).',
    water: 'Deep infrequent watering during year-one summer; very drought hardy.',
    growthRate: 'Slow to moderate.',
    spacing: '5-7 m apart in full sun.',
    commonProblems: 'Peacock spot fungus in wet air and root rot in soggy clay.',
    uses: ['Fruit Production', 'Ornamental', 'Drought Landscaping'],
    relatedSlugs: ['date-palm-planting-guide', 'jacaranda-tree-planting-guide', 'oak-tree-planting-guide'],
    relatedGuideSlug: 'urban-shade-tree-planting',
    climateNote: 'Needs sharp drainage; raised mounds help if soil holds winter rain.'
  },
  {
    slug: 'date-palm-planting-guide',
    commonName: 'Date Palm',
    scientificName: 'Phoenix dactylifera',
    family: 'Arecaceae',
    region: 'North Africa & Middle East',
    climateZones: ['Arid', 'Subtropical'],
    bestSeason: 'Spring or early autumn in hot zones.',
    soil: 'Deep sandy loam; tolerates moderate salinity with drainage.',
    water: 'Deep basin irrigation during heat waves while roots establish.',
    growthRate: 'Moderate: produces offshoots around base within 3-5 years.',
    spacing: '7-9 m grid.',
    commonProblems: 'Red palm weevil and Bayoud fungus.',
    uses: ['Fruit Production', 'Oasis Agroforestry', 'Windbreak'],
    relatedSlugs: ['coconut-palm-planting-guide', 'olive-tree-planting-guide', 'acacia-tree-planting-guide'],
    relatedGuideSlug: 'monsoon-tropical-planting',
    climateNote: 'Requires both male and female palms for natural pollination and fruiting.'
  },
  {
    slug: 'eucalyptus-tree-planting-guide',
    commonName: 'Blue Gum Eucalyptus',
    scientificName: 'Eucalyptus globulus',
    family: 'Myrtaceae',
    region: 'Australia & Temperate Zones',
    climateZones: ['Temperate', 'Mediterranean'],
    bestSeason: 'Autumn in mild regions or spring after hard freezes.',
    soil: 'Well-drained loam; sensitive to heavy limestone.',
    water: 'Water until rooted in year one; avoid planting right next to shallow crops.',
    growthRate: 'Very fast: 2+ m per year in favorable sun.',
    spacing: '6-10 m away from homes and wells.',
    commonProblems: 'High water demand, brittle limbs in storms, and fire fuel management.',
    uses: ['Windbreak', 'Timber & Agroforestry'],
    relatedSlugs: ['pine-tree-planting-guide', 'cedar-tree-planting-guide', 'acacia-tree-planting-guide'],
    relatedGuideSlug: 'company-csr-tree-drives',
    climateNote: 'Check local native-species rules before planting outside its native range.'
  },
  {
    slug: 'jacaranda-tree-planting-guide',
    commonName: 'Blue Jacaranda',
    scientificName: 'Jacaranda mimosifolia',
    family: 'Bignoniaceae',
    region: 'South America & Subtropics',
    climateZones: ['Subtropical', 'Warm Temperate'],
    bestSeason: 'Spring.',
    soil: 'Sandy, well-drained soil (pH 6.0-7.5).',
    water: 'Regular summer moisture in year one; moderate thereafter.',
    growthRate: 'Moderate to fast: 1 m per year.',
    spacing: '7-9 m from overhead wires.',
    commonProblems: 'Frost damage on young wood and aphids on spring buds.',
    uses: ['Ornamental', 'Shade & Cooling'],
    relatedSlugs: ['olive-tree-planting-guide', 'cherry-blossom-planting-guide', 'guava-tree-planting-guide'],
    relatedGuideSlug: 'urban-shade-tree-planting',
    climateNote: 'Prune lightly in early years to build one strong central leader.'
  },
  {
    slug: 'guava-tree-planting-guide',
    commonName: 'Guava',
    scientificName: 'Psidium guajava',
    family: 'Myrtaceae',
    region: 'Americas & Tropics',
    climateZones: ['Tropical', 'Subtropical'],
    bestSeason: 'Early rainy season or warm spring.',
    soil: 'Wide tolerance from sandy loam to medium clay if drained.',
    water: 'Weekly irrigation during dry months improves fruit set.',
    growthRate: 'Fast: fruits often appear by year two or three.',
    spacing: '5-6 m apart.',
    commonProblems: 'Fruit flies and wilt disease in waterlogged pockets.',
    uses: ['Fruit Production', 'School Gardens', 'Backyard Orchards'],
    relatedSlugs: ['mango-tree-planting-guide', 'avocado-tree-planting-guide', 'amla-tree-planting-guide'],
    relatedGuideSlug: 'school-tree-planting-guide',
    climateNote: 'Compact size makes it ideal for school courtyards and small home plots.'
  },
  {
    slug: 'avocado-tree-planting-guide',
    commonName: 'Avocado',
    scientificName: 'Persea americana',
    family: 'Lauraceae',
    region: 'Central America & Subtropics',
    climateZones: ['Subtropical', 'Warm Temperate'],
    bestSeason: 'Spring once frost danger ends.',
    soil: 'Loose, high-organic, fast-draining loam; plant slightly proud in clay.',
    water: 'Even moisture without soggy roots; thick coarse mulch protects shallow feeder roots.',
    growthRate: 'Moderate.',
    spacing: '6-8 m apart.',
    commonProblems: 'Phytophthora root rot in saturated soil and sunburn on exposed young bark.',
    uses: ['Fruit Production', 'Shade & Cooling'],
    relatedSlugs: ['guava-tree-planting-guide', 'mango-tree-planting-guide', 'olive-tree-planting-guide'],
    relatedGuideSlug: 'urban-shade-tree-planting',
    climateNote: 'Never dig mulch directly against the trunk; leave a 10 cm bare ring.'
  },
  {
    slug: 'oak-tree-planting-guide',
    commonName: 'White Oak',
    scientificName: 'Quercus alba',
    family: 'Fagaceae',
    region: 'North America & Europe',
    climateZones: ['Temperate'],
    bestSeason: 'Mid-to-late autumn or early spring while dormant.',
    soil: 'Deep, slightly acidic, well-drained loam (pH 5.5-6.8).',
    water: 'Deep soaking once weekly during dry weeks in years one and two.',
    growthRate: 'Slow early as deep taproot builds; long-lived multi-century tree.',
    spacing: '12-15 m clearance.',
    commonProblems: 'Deer browsing, oak wilt if pruned in warm months, and chlorosis in high-pH soil.',
    uses: ['Wildlife Habitat', 'Shade & Cooling', 'Ecological Restoration'],
    relatedSlugs: ['maple-tree-planting-guide', 'walnut-tree-planting-guide', 'birch-tree-planting-guide'],
    relatedGuideSlug: 'temperate-autumn-planting',
    climateNote: 'Use tree tubes or wire cages where deer and rabbits browse winter shoots.'
  },
  {
    slug: 'maple-tree-planting-guide',
    commonName: 'Sugar Maple',
    scientificName: 'Acer saccharum',
    family: 'Sapindaceae',
    region: 'North America',
    climateZones: ['Temperate', 'Continental'],
    bestSeason: 'Early spring or autumn.',
    soil: 'Moist, fertile, well-drained loam; sensitive to compacted road salt.',
    water: 'Consistent moisture through first two summers; mulch 5-7 cm deep.',
    growthRate: 'Moderate: 30-50 cm per year.',
    spacing: '10-12 m away from tight street curbs.',
    commonProblems: 'Leaf scorch on dry compacted streets and Verticillium wilt.',
    uses: ['Shade & Cooling', 'Ornamental', 'Timber & Sap'],
    relatedSlugs: ['oak-tree-planting-guide', 'birch-tree-planting-guide', 'walnut-tree-planting-guide'],
    relatedGuideSlug: 'temperate-autumn-planting',
    climateNote: 'Thrives best in park lawns and yards rather than narrow concrete sidewalk pits.'
  },
  {
    slug: 'pine-tree-planting-guide',
    commonName: 'Scots Pine',
    scientificName: 'Pinus sylvestris',
    family: 'Pinaceae',
    region: 'Eurasia & Temperate North',
    climateZones: ['Temperate', 'Boreal'],
    bestSeason: 'Early spring before bud break or early autumn.',
    soil: 'Sandy, gravelly, acidic well-drained soils (pH 4.5-6.5).',
    water: 'Water during establishment drought; very hardy once rooted.',
    growthRate: 'Moderate: 30-60 cm per year.',
    spacing: '3-5 m in shelterbelts; 6-8 m as specimen.',
    commonProblems: 'Pine sawfly larvae and needle cast in stagnant damp sites.',
    uses: ['Windbreak', 'Timber & Agroforestry', 'Wildlife Habitat'],
    relatedSlugs: ['cedar-tree-planting-guide', 'redwood-tree-planting-guide', 'birch-tree-planting-guide'],
    relatedGuideSlug: 'temperate-autumn-planting',
    climateNote: 'Full sunlight is essential; bottom limbs drop naturally in shade.'
  },
  {
    slug: 'birch-tree-planting-guide',
    commonName: 'Silver Birch',
    scientificName: 'Betula pendula',
    family: 'Betulaceae',
    region: 'Europe & Northern Asia',
    climateZones: ['Temperate', 'Cool Temperate'],
    bestSeason: 'Dormant season (late autumn to early spring).',
    soil: 'Moist sandy loam; dislikes severe dry heat.',
    water: 'Needs reliable summer moisture in year one and two.',
    growthRate: 'Fast pioneer species: 50-80 cm per year.',
    spacing: '5-7 m apart.',
    commonProblems: 'Bronze birch borer when drought-stressed and aphids.',
    uses: ['Wildlife Habitat', 'Pioneer Reforestation', 'Ornamental'],
    relatedSlugs: ['oak-tree-planting-guide', 'maple-tree-planting-guide', 'willow-tree-planting-guide'],
    relatedGuideSlug: 'temperate-autumn-planting',
    climateNote: 'Mulch root zone to keep soil cool during warm summer spells.'
  },
  {
    slug: 'willow-tree-planting-guide',
    commonName: 'Weeping Willow',
    scientificName: 'Salix babylonica',
    family: 'Salicaceae',
    region: 'Temperate & Riparian',
    climateZones: ['Temperate'],
    bestSeason: 'Late winter or early spring.',
    soil: 'Moist riverbank or pond-edge loam.',
    water: 'High water demand; thrives near streams and wet depressions.',
    growthRate: 'Very fast: up to 1.5-2 m per year.',
    spacing: 'Keep 15+ m away from septic tanks, drains, and water lines.',
    commonProblems: 'Aggressive water-seeking roots and weak wood in heavy ice storms.',
    uses: ['Soil Conservation', 'Riparian Buffers', 'Ornamental'],
    relatedSlugs: ['birch-tree-planting-guide', 'mangrove-tree-planting-guide', 'oak-tree-planting-guide'],
    relatedGuideSlug: 'ngo-reforestation-tracking',
    climateNote: 'Excellent for stabilizing wet stream banks far from underground utilities.'
  },
  {
    slug: 'cedar-tree-planting-guide',
    commonName: 'Deodar Cedar',
    scientificName: 'Cedrus deodara',
    family: 'Pinaceae',
    region: 'Himalayas & Temperate',
    climateZones: ['Mountain Temperate', 'Temperate'],
    bestSeason: 'Autumn or early spring.',
    soil: 'Deep, well-drained upland loam.',
    water: 'Deep infrequent soaking during dry months in years one to three.',
    growthRate: 'Moderate: tall pyramidal evergreen.',
    spacing: '8-12 m clearance.',
    commonProblems: 'Poor drainage causes root decline; heavy wet snow can bend young leaders.',
    uses: ['Shade & Cooling', 'Timber & Agroforestry', 'Windbreak'],
    relatedSlugs: ['pine-tree-planting-guide', 'redwood-tree-planting-guide', 'teak-tree-planting-guide'],
    relatedGuideSlug: 'temperate-autumn-planting',
    climateNote: 'Avoid wet bottomlands; favors gentle slopes with good air movement.'
  },
  {
    slug: 'redwood-tree-planting-guide',
    commonName: 'Coast Redwood',
    scientificName: 'Sequoia sempervirens',
    family: 'Cupressaceae',
    region: 'Pacific Coast',
    climateZones: ['Temperate Coastal'],
    bestSeason: 'Late autumn through winter rains.',
    soil: 'Deep, moist, acidic loam rich in forest litter.',
    water: 'Regular summer moisture in regions lacking coastal summer fog.',
    growthRate: 'Fast in cool humid coastal zones: 0.8-1.5 m per year.',
    spacing: '10-15 m clearance.',
    commonProblems: 'Tip dieback in hot arid winds and shallow root competition on lawns.',
    uses: ['Ecological Restoration', 'Wildlife Habitat', 'Shade & Cooling'],
    relatedSlugs: ['cedar-tree-planting-guide', 'pine-tree-planting-guide', 'oak-tree-planting-guide'],
    relatedGuideSlug: 'temperate-autumn-planting',
    climateNote: 'Plant only in cool, humid maritime or irrigated regions suited to its foliage.',
    imagePath: '/images/original/coast-redwood.webp',
    image800Path: '/images/original/coast-redwood-800.webp',
    imageAlt: 'Tall Coast Redwood (Sequoia sempervirens) trunk rising through surrounding coastal forest canopy',
    imageCaption: 'Coast Redwood (Sequoia sempervirens), family Cupressaceae — self-hosted photograph.'
  },
  {
    slug: 'apple-tree-planting-guide',
    commonName: 'Apple',
    scientificName: 'Malus domestica',
    family: 'Rosaceae',
    region: 'Temperate Worldwide',
    climateZones: ['Temperate'],
    bestSeason: 'Dormant bare-root season (late autumn or early spring).',
    soil: 'Fertile, well-drained loam (pH 6.0-7.0).',
    water: 'Weekly deep watering in year one; avoid wetting foliage late in day.',
    growthRate: 'Moderate; size depends strongly on dwarf vs standard rootstock.',
    spacing: '3-6 m depending on rootstock.',
    commonProblems: 'Apple scab, codling moth, fire blight, and deer browse.',
    uses: ['Fruit Production', 'School Orchards', 'Backyard Food'],
    relatedSlugs: ['cherry-blossom-planting-guide', 'walnut-tree-planting-guide', 'guava-tree-planting-guide'],
    relatedGuideSlug: 'school-tree-planting-guide',
    climateNote: 'Plant two compatible cultivars nearby for reliable cross-pollination.'
  },
  {
    slug: 'walnut-tree-planting-guide',
    commonName: 'Black Walnut',
    scientificName: 'Juglans nigra',
    family: 'Juglandaceae',
    region: 'North America & Europe',
    climateZones: ['Temperate'],
    bestSeason: 'Early spring or late autumn.',
    soil: 'Deep, rich, well-drained bottomland soil (pH 6.0-7.5).',
    water: 'Deep weekly watering during dry year-one spells.',
    growthRate: 'Moderate to fast on deep fertile soils.',
    spacing: '12-15 m clearance; avoid planting near tomatoes, apples, or sensitive garden beds.',
    commonProblems: 'Produces juglone in roots that inhibits sensitive nearby plants; thousand cankers disease in some areas.',
    uses: ['Timber & Agroforestry', 'Fruit & Food', 'Wildlife Habitat'],
    relatedSlugs: ['oak-tree-planting-guide', 'maple-tree-planting-guide', 'apple-tree-planting-guide'],
    relatedGuideSlug: 'temperate-autumn-planting',
    climateNote: 'Keep away from vegetable beds and apple orchards because of natural juglone.'
  },
  {
    slug: 'cherry-blossom-planting-guide',
    commonName: 'Yoshino Cherry',
    scientificName: 'Prunus x yedoensis',
    family: 'Rosaceae',
    region: 'East Asia & Temperate',
    climateZones: ['Temperate'],
    bestSeason: 'Late autumn or early spring before buds swell.',
    soil: 'Moist, well-drained sandy or silty loam (pH 6.0-7.0).',
    water: 'Consistent moisture through first two summers without puddling.',
    growthRate: 'Moderate.',
    spacing: '6-8 m apart.',
    commonProblems: 'Shot-hole leaf spot, Japanese beetles, and gummosis from trunk wounds.',
    uses: ['Ornamental', 'Pollinator Forage', 'Community Parks'],
    relatedSlugs: ['apple-tree-planting-guide', 'jacaranda-tree-planting-guide', 'maple-tree-planting-guide'],
    relatedGuideSlug: 'urban-shade-tree-planting',
    climateNote: 'Protect thin bark from string trimmers using a wide mulch ring.'
  }
];

function trimDot(text: string): string {
  return text.trim().replace(/\.$/, '');
}

function lcFirst(text: string): string {
  const trimmed = trimDot(text);
  return trimmed ? trimmed.charAt(0).toLowerCase() + trimmed.slice(1) : trimmed;
}

function recommendGuard(item: RawSpeciesInput): string {
  if (item.slug === 'mangrove-tree-planting-guide') return 'Bamboo Guard / Stake (wave baffle)';
  if (
    ['neem-tree-planting-guide', 'moringa-tree-planting-guide', 'amla-tree-planting-guide', 'tamarind-tree-planting-guide', 'banyan-tree-planting-guide', 'peepal-tree-planting-guide', 'acacia-tree-planting-guide', 'baobab-tree-planting-guide', 'shea-tree-planting-guide', 'olive-tree-planting-guide', 'apple-tree-planting-guide', 'cherry-blossom-planting-guide'].includes(
      item.slug
    )
  ) {
    return 'Wire Mesh Cage + support stake';
  }
  if (item.climateZones.some((z) => z.includes('Temperate') || z.includes('Boreal') || z.includes('Continental'))) {
    return 'Tree Shelter Tube or Wire Mesh Cage';
  }
  return 'Bamboo Guard / Stake or Wire Mesh Cage';
}

function resolveSpeciesVisual(item: RawSpeciesInput): {
  imagePath: string;
  image800Path?: string;
  imageAlt: string;
  imageCaption: string;
} {
  if (item.imagePath) {
    return {
      imagePath: item.imagePath,
      image800Path: item.image800Path,
      imageAlt: item.imageAlt ?? `${item.commonName} (${item.scientificName}) canopy reference`,
      imageCaption: item.imageCaption ?? `${item.commonName} (${item.scientificName}) reference.`
    };
  }

  const isAridOrCoastal =
    item.climateZones.some((z) => ['Arid', 'Savanna', 'Mediterranean', 'Tropical Coastal'].includes(z));
  const isTemperate =
    !isAridOrCoastal &&
    item.climateZones.some((z) =>
      ['Temperate', 'Continental', 'Boreal', 'Cool Temperate', 'Mountain Temperate', 'Temperate Coastal'].includes(z)
    );

  if (isAridOrCoastal) {
    return {
      imagePath: '/images/original/biome-arid-coastal.webp',
      imageAlt: `${item.commonName} (${item.scientificName}) warm arid and coastal tree planting habitat reference`,
      imageCaption: `Family: ${item.family} • Reference habitat view for ${item.commonName} (${item.region}).`
    };
  }

  if (isTemperate) {
    return {
      imagePath: '/images/original/biome-temperate-grove.webp',
      imageAlt: `${item.commonName} (${item.scientificName}) temperate woodland planting habitat reference`,
      imageCaption: `Family: ${item.family} • Reference temperate grove habitat for ${item.commonName} (${item.region}).`
    };
  }

  return {
    imagePath: '/images/original/biome-tropical-grove.webp',
    imageAlt: `${item.commonName} (${item.scientificName}) tropical and subtropical community planting reference`,
    imageCaption: `Family: ${item.family} • Reference tropical and orchard grove view for ${item.commonName} (${item.region}).`
  };
}

function buildPlantingSteps(item: RawSpeciesInput, guard: string): string[] {
  if (item.slug === 'mangrove-tree-planting-guide') {
    return [
      `Site & timing: Plant during ${lcFirst(item.bestSeason)} across sheltered intertidal zones spaced ${trimDot(item.spacing)}.`,
      'Propagule check: Select mature, healthy mangrove propagules with intact growing tips and zero crab or borer scars.',
      `Substrate prep: Choose stable mud or silt (${lcFirst(item.soil)})—skip deep upland pits where tidal scour removes topsoil.`,
      'Tidal set depth: Press the wider lower third (~5-8 cm) firmly into soft mud so outgoing tides cannot uproot it.',
      `Wave & debris protection: Add ${guard.toLowerCase()} along exposed edges to reduce wake wash (${trimDot(item.climateNote)}).`,
      'Track & verify in Treequill: Save exact GPS pins and a Day 1 photo in Treequill, then verify root anchoring at Day 30 and Year 1.'
    ];
  }

  if (item.slug === 'coconut-palm-planting-guide' || item.slug === 'date-palm-planting-guide') {
    return [
      `Site & timing: Plant during ${lcFirst(item.bestSeason)} in open sunlight spaced ${trimDot(item.spacing)}.`,
      `Pit prep: Excavate a wide planting pit (60-90 cm across) suited to ${lcFirst(item.soil)} and blend compost into lower backfill.`,
      'Crown & heart level: Set the palm root ball level with surrounding grade—never bury the central growing heart (meristem).',
      `Soak & mulch ring: Water slowly after setting (${trimDot(item.water)}) and apply 5-7 cm coarse mulch 15 cm away from the trunk.`,
      `Guard & frond care: Shield young palms from grazing with a ${guard.toLowerCase()} and leave healthy green fronds unpruned (${trimDot(item.climateNote)}).`,
      'Track & verify in Treequill: Save GPS location, protection type, and Day 1 photo in Treequill, then log follow-up growth check-ins.'
    ];
  }

  return [
    `Site & timing: Plant during ${lcFirst(item.bestSeason)}, keeping ${trimDot(item.spacing)} clear of buildings, walls, and crowded canopies.`,
    `Pit & soil prep: Dig a pit twice as wide as the root ball and no deeper than the root flare in ${lcFirst(item.soil)}.`,
    'Root collar & backfill: Slip off the nursery bag cleanly, loosen circling roots, align the root collar level with the ground, and firm native soil by hand.',
    `Water & mulch donut: Soak thoroughly to settle air pockets (${trimDot(item.water)}) and lay a 5-7 cm organic mulch ring leaving 10 cm bare around the stem.`,
    `Guard & watch points: Install a ${guard.toLowerCase()} (${trimDot(item.climateNote)}) and watch early for ${lcFirst(item.commonProblems)}.`,
    'Track & verify in Treequill: Log GPS coordinates, planting stage, guard type, and Day 1 photo in Treequill to track Year 1 to Year 5 growth.'
  ];
}

function buildCareCalendar(item: RawSpeciesInput): SpeciesGuide['careCalendar'] {
  const isWarmZone = item.climateZones.some((z) =>
    ['Tropical', 'Subtropical', 'Semi-arid', 'Savanna', 'Arid', 'Tropical Coastal'].includes(z)
  );
  if (isWarmZone) {
    return {
      spring: 'Rebuild shallow water basins, top up a 5-7 cm organic mulch ring, and water slowly during pre-rain heat spikes.',
      summer: `Prevent waterlogging around roots during heavy rains, clear competing weeds, and inspect leaves for ${lcFirst(item.commonProblems)}.`,
      autumn: 'Repair stakes and tree guards after wind or monsoon squalls, and mulch while soil moisture stays warm.',
      winter: `Check moisture every 1-2 weeks (${trimDot(item.water)}), keep livestock out of cages, and log a Treequill growth check-in.`
    };
  }
  return {
    spring: 'Inspect mulch depth, check for frost heave or winter browse damage, and begin moisture checks as buds open.',
    summer: `Water deeply through dry spells (${trimDot(item.water)}) and monitor foliage early for ${lcFirst(item.commonProblems)}.`,
    autumn: 'Pause heavy nitrogen fertilizer, clear any infected fallen leaves, and tighten tree guards ahead of winter browsing.',
    winter: 'Prune dead or crossing wood only while fully dormant and check guy-wires or stakes after winter winds.'
  };
}

export const SPECIES_GUIDES: SpeciesGuide[] = RAW_SPECIES.map((item) => {
  const recommendedGuard = recommendGuard(item);
  const visual = resolveSpeciesVisual(item);
  return {
    slug: item.slug,
    commonName: item.commonName,
    scientificName: item.scientificName,
    family: item.family,
    region: item.region,
    climateZones: item.climateZones,
    seoTitle: `How to Plant & Care for ${item.commonName}`,
    metaDescription: `Planting guide for ${item.commonName} (${item.scientificName}): season, soil, watering, common issues, care calendar, and Treequill tracking.`,
    overview: `${item.commonName} (${item.scientificName}, family ${item.family}) is widely planted across ${item.region} for ${item.uses.join(', ').toLowerCase()}. ${item.climateNote}`,
    howToPlant: buildPlantingSteps(item, recommendedGuard),
    bestSeason: item.bestSeason,
    soilAndWater: `${item.soil} ${item.water}`,
    growthRate: item.growthRate,
    commonProblems: item.commonProblems,
    uses: item.uses,
    spacing: item.spacing,
    recommendedGuard,
    ...visual,
    careCalendar: buildCareCalendar(item),
    faqs: [
      {
        question: `How far apart should ${item.commonName} trees be planted?`,
        answer: `Allow ${item.spacing} so the canopy and root system have room without crowding nearby structures.`
      },
      {
        question: `When is the best time to plant ${item.commonName}?`,
        answer: item.bestSeason
      },
      {
        question: `How can I track ${item.commonName} survival after planting?`,
        answer: `Create a free Treequill account, pick ${item.commonName} from the species list, record its site coordinates, and schedule follow-up watering and survival check-ins.`
      }
    ],
    relatedSlugs: item.relatedSlugs,
    relatedGuideSlug: item.relatedGuideSlug
  };
});

export function getSpeciesBySlug(slug: string): SpeciesGuide | undefined {
  return SPECIES_GUIDES.find((s) => s.slug === slug);
}
