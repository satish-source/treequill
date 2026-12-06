export interface GrowthExampleStage {
  id: string;
  stageLabel: string;
  timeframe: string;
  heightExample: string;
  statusLabel: string;
  imagePath: string;
  imageAlt: string;
  caption: string;
}

export interface NatureMoralThought {
  id: string;
  theme: string;
  quote: string;
  reflection: string;
}

export const GROWTH_JOURNEY_EXAMPLES: GrowthExampleStage[] = [
  {
    id: 'day-1',
    stageLabel: 'Sapling planted',
    timeframe: 'Day 1',
    heightExample: '~35 cm tall',
    statusLabel: 'Staked & watered',
    imagePath: '/images/original/growth-stage-day1.webp',
    imageAlt: 'Day 1 freshly planted tree sapling in moist soil beside a stake and watering can',
    caption:
      'Pin the planting coordinates, fit a protective stake or bamboo guard, soak the root basin, and set your first check-in reminder.'
  },
  {
    id: 'year-1',
    stageLabel: 'Established sapling',
    timeframe: 'Year 1',
    heightExample: '~1.2 m tall',
    statusLabel: 'Thriving (roots set)',
    imagePath: '/images/original/growth-stage-year1.webp',
    imageAlt: 'Year 1 healthy tree sapling growing leafy branches beside a wooden stake',
    caption:
      'After surviving its first dry summer with regular watering check-ins, new leaves flush along a firm stem.'
  },
  {
    id: 'year-3',
    stageLabel: 'Young tree',
    timeframe: 'Year 3',
    heightExample: '~3.1 m tall',
    statusLabel: 'Independent trunk',
    imagePath: '/images/original/growth-stage-year3.webp',
    imageAlt: 'Year 3 strong young tree with light brown trunk casting dappled shade on grass',
    caption:
      'Support stakes are removed cleanly as the woody trunk thickens, casting early shade over the grass.'
  },
  {
    id: 'year-5',
    stageLabel: 'Mature canopy',
    timeframe: 'Year 5',
    heightExample: '~5.8 m tall',
    statusLabel: 'Full shade canopy',
    imagePath: '/images/original/growth-stage-year5.webp',
    imageAlt: 'Year 5 established canopy tree spreading cool green shade across a sunlit park',
    caption:
      'Five seasons of logged survival and care turn one tiny sapling into lasting cooling shade, bird shelter, and neighborhood pride.'
  }
];

export const NATURE_MORAL_THOUGHTS: NatureMoralThought[] = [
  {
    id: 'moral-shade',
    theme: 'Patience & Legacy',
    quote: 'Someone rests in cool shade today because another hand protected a fragile sapling years ago.',
    reflection:
      'Planting a tree rarely rewards you the same week. Care today becomes comfort for the next generation.'
  },
  {
    id: 'moral-care',
    theme: 'Responsibility Beyond Day One',
    quote: 'Planting a sapling takes ten minutes; guarding it through its first dry season turns hope into shade.',
    reflection:
      'Count survival, not just holes dug. A single followed-up tree beats ten forgotten saplings.'
  },
  {
    id: 'moral-roots',
    theme: 'Quiet Strength',
    quote: 'Nature never rushes — deep underground roots grow twice as strong before a crown rises toward the sky.',
    reflection:
      'Steady watering and patience during year one create resilience that lasts for decades.'
  },
  {
    id: 'moral-generosity',
    theme: 'Selfless Giving',
    quote: 'A tree does not ask who planted it or who passes beneath it; it offers clean air and shade to all alike.',
    reflection:
      'Every healthy tree becomes a living gift to neighbors, birds, soil, and the climate.'
  },
  {
    id: 'moral-replant',
    theme: 'Resilience After Loss',
    quote: 'Even if a young sapling is lost to carelessness or storm, replanting the exact same spot proves care outlasts damage.',
    reflection:
      'When a site fails once, stronger protection guards and a second try can still raise a lasting canopy.'
  },
  {
    id: 'moral-steward',
    theme: 'Shared Earth',
    quote: 'We do not inherit healthy soil and green streets from our elders alone — we borrow them from our children.',
    reflection:
      'Recording and caring for local trees leaves honest proof of stewardship behind.'
  },
  {
    id: 'moral-water',
    theme: 'Quiet Promise',
    quote: 'Every bucket of water carried to a thirsty sapling in summer is a quiet promise kept to the earth.',
    reflection:
      'Consistent small acts of care during hot months decide whether a young tree reaches its second rainy season.'
  },
  {
    id: 'moral-guard',
    theme: 'Shielding the Vulnerable',
    quote: 'True kindness protects what cannot defend itself — a simple guard gives a young stem time to stand tall.',
    reflection:
      'Saplings face grazing livestock, mowers, and fierce winds long before their bark grows thick enough to endure.'
  },
  {
    id: 'moral-habitat',
    theme: 'Living Neighborhood',
    quote: 'When you raise one native tree, you do not plant wood alone — you build a home for birds, bees, shade, and rain.',
    reflection:
      'Each surviving canopy stitches back broken corridors of pollination, shelter, and living topsoil.'
  },
  {
    id: 'moral-native',
    theme: 'Respect for Place',
    quote: 'The wisest canopy belongs to the soil it grows in; native trees know local rains and droughts better than any blueprint.',
    reflection:
      'Choosing regionally adapted species reduces summer water stress and nourishes local ecosystems naturally.'
  },
  {
    id: 'moral-community',
    theme: 'Shared Hands',
    quote: 'One planter begins a tree line, but a neighborhood that checks on its saplings turns bare roads into living avenues.',
    reflection:
      'Schools, families, and community groups keeping simple care notes keep young groves alive year after year.'
  },
  {
    id: 'moral-gratitude',
    theme: 'Living Gratitude',
    quote: 'Gratitude toward nature is not spoken only in words — it is written in living leaves, guarded trunks, and cooler soil.',
    reflection:
      'Leaving a street corner greener and cooler than we found it is a lasting gift anyone can help grow.'
  }
];
