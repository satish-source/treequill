import { z } from 'zod';

export const passwordSchema = z
  .string()
  .min(10, 'Password must be at least 10 characters.')
  .max(128, 'Password cannot exceed 128 characters.')
  .regex(/[a-z]/, 'Include at least one lowercase letter.')
  .regex(/[A-Z]/, 'Include at least one uppercase letter.')
  .regex(/[0-9]/, 'Include at least one number.');

export const signupSchema = z.object({
  fullName: z.string().trim().min(2, 'Enter your name (at least 2 characters).').max(80),
  email: z.string().trim().email('Enter a valid email address.'),
  password: passwordSchema
});

export const loginSchema = z.object({
  email: z.string().trim().email('Enter a valid email address.'),
  password: z.string().min(1, 'Enter your password.')
});

export const PLANT_CONDITIONS = [
  { value: 'seed', label: 'Seed' },
  { value: 'seedling', label: 'Seedling' },
  { value: 'sapling', label: 'Sapling' },
  { value: 'young_tree', label: 'Young Tree' },
  { value: 'mature_tree', label: 'Mature Tree' },
  { value: 'old_growth', label: 'Old Growth' }
] as const;

export const PLANT_USES = [
  { value: 'shade_cooling', label: 'Shade & Cooling' },
  { value: 'fruit_production', label: 'Fruit & Food' },
  { value: 'wood_timber', label: 'Timber & Agroforestry' },
  { value: 'medicinal', label: 'Medicinal' },
  { value: 'ornamental', label: 'Ornamental' },
  { value: 'soil_conservation', label: 'Soil & Erosion Control' },
  { value: 'wildlife_habitat', label: 'Wildlife Habitat' },
  { value: 'estimated_carbon', label: 'Estimated Carbon Capture' },
  { value: 'other', label: 'Other' }
] as const;

export const CHECKIN_STATUSES = [
  { value: 'thriving', label: 'Thriving' },
  { value: 'healthy', label: 'Healthy' },
  { value: 'stressed', label: 'Stressed' },
  { value: 'damaged', label: 'Damaged' },
  { value: 'dead', label: 'Did not survive / Destroyed' }
] as const;

export const PROTECTION_TYPES = [
  { value: 'none', label: 'None (Exposed)' },
  { value: 'wire_cage', label: 'Wire Mesh Cage' },
  { value: 'bamboo_guard', label: 'Bamboo Guard' },
  { value: 'wooden_stake', label: 'Marker Stake' },
  { value: 'tree_shelter', label: 'Tree Shelter Tube' },
  { value: 'fenced_plot', label: 'Fenced Plot / Compound' },
  { value: 'thorny_brush', label: 'Thorny Brush Barrier' },
  { value: 'other', label: 'Other Guard' }
] as const;

export const LOSS_CAUSES = [
  { value: 'animal_grazing', label: 'Animal grazing / wildlife' },
  { value: 'mowed_cleared', label: 'Accidentally mowed / cleared' },
  { value: 'vandalism', label: 'Vandalism / intentional damage' },
  { value: 'construction', label: 'Construction / digging' },
  { value: 'uprooted_stolen', label: 'Uprooted or stolen' },
  { value: 'drought_heat', label: 'Drought / heat stress' },
  { value: 'flood_storm', label: 'Flood / storm' },
  { value: 'pest_disease', label: 'Pests or disease' },
  { value: 'other', label: 'Other / unknown' }
] as const;

export const SITE_STATUSES = [
  { value: 'active', label: 'Active' },
  { value: 'lost_archived', label: 'Archived loss' },
  { value: 'replanted', label: 'Replanted' }
] as const;

function buildLabelMap(items: ReadonlyArray<{ value: string; label: string }>): Record<string, string> {
  return Object.fromEntries(items.map((item) => [item.value, item.label]));
}

export const PLANT_CONDITION_LABELS = buildLabelMap(PLANT_CONDITIONS);
export const CHECKIN_STATUS_LABELS = buildLabelMap(CHECKIN_STATUSES);
export const PROTECTION_LABELS = buildLabelMap(PROTECTION_TYPES);
export const LOSS_CAUSE_LABELS = buildLabelMap(LOSS_CAUSES);
export const SITE_STATUS_LABELS = buildLabelMap(SITE_STATUSES);

export const plantingSchema = z
  .object({
    speciesId: z.string().uuid().nullable().optional(),
    customSpeciesName: z.string().trim().max(120).nullable().optional(),
    condition: z.enum(['seed', 'seedling', 'sapling', 'young_tree', 'mature_tree', 'old_growth']),
    purpose: z.enum([
      'shade_cooling',
      'fruit_production',
      'wood_timber',
      'medicinal',
      'ornamental',
      'soil_conservation',
      'wildlife_habitat',
      'estimated_carbon',
      'other'
    ]),
    protectionType: z
      .enum([
        'none',
        'wire_cage',
        'bamboo_guard',
        'wooden_stake',
        'tree_shelter',
        'fenced_plot',
        'thorny_brush',
        'other'
      ])
      .default('none'),
    treesCount: z.coerce.number().int().min(1, 'Plant at least 1 tree.').max(100000),
    plantingDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/, 'Use YYYY-MM-DD date format.'),
    latitude: z.coerce.number().min(-90, 'Latitude must be between -90 and 90.').max(90),
    longitude: z.coerce.number().min(-180, 'Longitude must be between -180 and 180.').max(180),
    locationName: z.string().trim().max(160).optional().nullable(),
    notes: z.string().trim().max(1500).optional().nullable(),
    isPublic: z.boolean().default(false),
    organizationId: z.string().uuid().nullable().optional(),
    replantedFromId: z.string().uuid().nullable().optional()
  })
  .refine(
    (data) => Boolean(data.speciesId) || Boolean(data.customSpeciesName && data.customSpeciesName.length >= 2),
    {
      message: 'Select a species from the list or enter a custom species name.',
      path: ['speciesId']
    }
  );

export const checkInSchema = z.object({
  checkedAt: z.string().regex(/^\d{4}-\d{2}-\d{2}$/),
  status: z.enum(['thriving', 'healthy', 'stressed', 'damaged', 'dead']),
  growthStage: z
    .enum(['seed', 'seedling', 'sapling', 'young_tree', 'mature_tree', 'old_growth'])
    .nullable()
    .optional(),
  survivedCount: z.coerce.number().int().min(0, 'Survived count cannot be negative.'),
  heightCm: z.union([z.coerce.number().min(0).max(15000), z.literal(''), z.null()]).optional(),
  lossCause: z
    .enum([
      'animal_grazing',
      'mowed_cleared',
      'vandalism',
      'construction',
      'drought_heat',
      'flood_storm',
      'pest_disease',
      'uprooted_stolen',
      'other'
    ])
    .nullable()
    .optional(),
  notes: z.string().trim().max(1000).optional().nullable()
});

export const reminderSchema = z.object({
  title: z.string().trim().min(2, 'Enter a reminder title.').max(160),
  type: z.enum(['watering', 'checkin', 'pruning', 'custom']),
  plantingId: z.string().uuid().nullable().optional(),
  scheduledFor: z.string().min(10, 'Pick a date and time.'),
  recurrenceDays: z.union([z.coerce.number().int().min(1).max(365), z.literal(''), z.null()]).optional(),
  notes: z.string().trim().max(500).optional().nullable()
});

export const profileUpdateSchema = z.object({
  username: z
    .string()
    .trim()
    .toLowerCase()
    .regex(/^[a-z0-9][a-z0-9_-]{2,29}$/, 'Username must be 3-30 lowercase letters, numbers, - or _.'),
  displayName: z.string().trim().min(1, 'Enter a display name.').max(80),
  bio: z.string().trim().max(400).optional().nullable(),
  location: z.string().trim().max(120).optional().nullable(),
  isProfilePublic: z.boolean()
});

export const organizationSchema = z.object({
  name: z.string().trim().min(2, 'Enter an organization name.').max(120),
  slug: z
    .string()
    .trim()
    .toLowerCase()
    .regex(/^[a-z0-9][a-z0-9-]{2,48}$/, 'Slug must use lowercase letters, numbers, and hyphens.'),
  description: z.string().trim().max(500).optional().nullable(),
  brandColor: z.string().regex(/^#[0-9A-Fa-f]{6}$/, 'Use a 6-digit hex color like #163020.')
});

export const contactSchema = z.object({
  name: z.string().trim().min(2, 'Enter your name.').max(100),
  email: z.string().trim().email('Enter a valid email address.'),
  topic: z.enum(['General question', 'Schools & NGOs', 'Billing & plans', 'Bug report', 'Privacy & data']),
  message: z.string().trim().min(10, 'Write at least 10 characters.').max(2000),
  website: z.string().max(0).optional() // honeypot
});
