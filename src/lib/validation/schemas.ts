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
  { value: 'dead', label: 'Did not survive' }
] as const;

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
    treesCount: z.coerce.number().int().min(1, 'Plant at least 1 tree.').max(100000),
    plantingDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/, 'Use YYYY-MM-DD date format.'),
    latitude: z.coerce.number().min(-90, 'Latitude must be between -90 and 90.').max(90),
    longitude: z.coerce.number().min(-180, 'Longitude must be between -180 and 180.').max(180),
    locationName: z.string().trim().max(160).optional().nullable(),
    notes: z.string().trim().max(1500).optional().nullable(),
    isPublic: z.boolean().default(false),
    organizationId: z.string().uuid().nullable().optional()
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
  survivedCount: z.coerce.number().int().min(0, 'Survived count cannot be negative.'),
  heightCm: z.union([z.coerce.number().min(0).max(15000), z.literal(''), z.null()]).optional(),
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
