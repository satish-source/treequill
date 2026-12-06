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

export interface HindiShayari {
  id: string;
  title: string;
  lines: [string, string];
  meaning: string;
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
  }
];

export const HINDI_NATURE_SHAYARI: HindiShayari[] = [
  {
    id: 'shayari-saaya',
    title: 'धूप और साया',
    lines: [
      'धूप में जो सबके लिए साया बन जाए,',
      'काश हर हाथ वैसा एक दरख़्त लगाए।'
    ],
    meaning: 'May every hand plant a tree that grows into cool shade for everyone walking under the blazing sun.'
  },
  {
    id: 'shayari-paudha',
    title: 'नन्हा पौधा',
    lines: [
      'आज नन्हा सा पौधा जो मिट्टी में सँवारा है,',
      'कल यही थके मुसाफ़िर का सबसे सच्चा सहारा है।'
    ],
    meaning: 'The tiny sapling we nurture in soil today becomes a weary traveler’s truest shelter tomorrow.'
  },
  {
    id: 'shayari-hariyali',
    title: 'हरियाली का पैग़ाम',
    lines: [
      'पत्तों से सरसराती हवा ये पैग़ाम लाती है,',
      'जहाँ हरियाली ज़िंदा रहे, वहीं ज़िंदगी मुस्कुराती है।'
    ],
    meaning: 'The wind rustling through green leaves whispers one truth — wherever greenery thrives, life itself smiles.'
  },
  {
    id: 'shayari-saans',
    title: 'पानी और हिफ़ाज़त',
    lines: [
      'एक बूंद पानी और थोड़ी सी हिफ़ाज़त दे दो इन्हें,',
      'ये बेज़ुबान पेड़ सदियों तक तुम्हारी नस्लों को साँस देंगे।'
    ],
    meaning: 'Offer these silent trees a drop of water and gentle protection today, and they will gift breath to generations.'
  },
  {
    id: 'shayari-irada',
    title: 'बोने वाले का इरादा',
    lines: [
      'कुल्हाड़ी से ज़्यादा ताक़तवर होता है बोने वाले का इरादा,',
      'एक बीज भी उजड़े मैदान को जंगल बनाने का रखता है वादा।'
    ],
    meaning: 'Stronger than any axe is the resolve of a planter — even a single seed holds the promise of a living forest.'
  },
  {
    id: 'shayari-jaden',
    title: 'गहरी जड़ें',
    lines: [
      'जड़ें गहरी हों तो आँधियाँ भी सिर झुका देती हैं,',
      'सब्र से सींचा गया दरख़्त हर मौसम में जीवन बचा लेता है।'
    ],
    meaning: 'When roots grow deep, even fierce storms bow; a tree watered with patience shelters life in every season.'
  }
];
