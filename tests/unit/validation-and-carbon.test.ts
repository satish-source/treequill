import { describe, expect, it } from 'vitest';
import {
  PLANT_CONDITION_LABELS,
  checkInSchema,
  plantingSchema,
  passwordSchema,
  profileUpdateSchema
} from '@/lib/validation/schemas';
import { estimateAnnualCo2Range } from '@/lib/carbon';
import { buildPlantingsCsv } from '@/lib/csv';
import { toSafeErrorMessage, UserFacingError } from '@/lib/errors';
import { generateTreeTagPdfBytes } from '@/lib/pdf';
import { buildRazorpayCheckoutUrl, buildStripeCheckoutUrl } from '@/lib/billing';
import { getEffectivePlan } from '@/lib/supabase';
import { validateImageFile } from '@/lib/image-upload';
import { SPECIES_GUIDES } from '@/data/species-guides';

describe('Validation, carbon math, CSV, and species catalog', () => {
  it('enforces strong password complexity rules', () => {
    expect(passwordSchema.safeParse('short').success).toBe(false);
    expect(passwordSchema.safeParse('alllowercase12').success).toBe(false);
    expect(passwordSchema.safeParse('NoNumberHereAtAll').success).toBe(false);
    expect(passwordSchema.safeParse('Treequill2026!').success).toBe(true);
  });

  it('requires either catalog speciesId or customSpeciesName on planting records', () => {
    const missingSpecies = plantingSchema.safeParse({
      condition: 'sapling',
      purpose: 'shade_cooling',
      treesCount: 3,
      plantingDate: '2026-12-01',
      latitude: 12.97,
      longitude: 77.59
    });
    expect(missingSpecies.success).toBe(false);

    const withCustom = plantingSchema.safeParse({
      customSpeciesName: 'Wild Fig',
      condition: 'sapling',
      purpose: 'wildlife_habitat',
      treesCount: 3,
      plantingDate: '2026-12-01',
      latitude: 12.97,
      longitude: 77.59
    });
    expect(withCustom.success).toBe(true);
  });

  it('validates public profile usernames strictly', () => {
    expect(
      profileUpdateSchema.safeParse({
        username: 'Bad Name!',
        displayName: 'Alice',
        isProfilePublic: true
      }).success
    ).toBe(false);

    expect(
      profileUpdateSchema.safeParse({
        username: 'alice_forest',
        displayName: 'Alice',
        isProfilePublic: true
      }).success
    ).toBe(true);
  });

  it('weights CO2 estimates conservatively by growth stage and includes disclaimer', () => {
    const seedling = estimateAnnualCo2Range(10, 'seedling', 10, 20);
    const mature = estimateAnnualCo2Range(10, 'mature_tree', 10, 20);
    expect(seedling.lowKgPerYear).toBeLessThan(mature.lowKgPerYear);
    expect(seedling.disclaimer.toLowerCase()).toContain('not a verified carbon offset');
  });

  it('neutralizes CSV spreadsheet formula prefixes', () => {
    const csv = buildPlantingsCsv([
      {
        id: '1',
        user_id: 'u1',
        organization_id: null,
        species_id: null,
        custom_species_name: '=CMD("evil")',
        condition: 'sapling',
        purpose: 'shade_cooling',
        trees_count: 2,
        planting_date: '2026-12-01',
        latitude: 12.0,
        longitude: 77.0,
        location_name: '+SiteA',
        notes: null,
        is_public: false,
        client_mutation_id: null,
        deleted_at: null,
        created_at: '2026-12-01T00:00:00Z',
        updated_at: '2026-12-01T00:00:00Z'
      }
    ]);
    expect(csv).toContain("'=CMD");
    expect(csv).toContain("'+SiteA");
  });

  it('never leaks raw internal Postgres messages to clients', () => {
    const msg = toSafeErrorMessage({ message: 'syntax error at or near SELECT * FROM auth.users' });
    expect(msg).not.toContain('auth.users');
    expect(toSafeErrorMessage({ message: 'PLAN_LIMIT_EXCEEDED: Free plan cap reached' })).toContain('Free plan cap');
  });

  it('ships 30 distinct species guides with <= 48 char SEO titles and <= 155 char descriptions', () => {
    expect(SPECIES_GUIDES).toHaveLength(30);
    const slugs = new Set(SPECIES_GUIDES.map((s) => s.slug));
    expect(slugs.size).toBe(30);
    for (const sp of SPECIES_GUIDES) {
      expect(sp.seoTitle.length).toBeLessThanOrEqual(48);
      expect(sp.metaDescription.length).toBeLessThanOrEqual(155);
      expect(sp.howToPlant.length).toBeGreaterThanOrEqual(4);
      expect(sp.faqs.length).toBeGreaterThanOrEqual(3);
    }
  });

  it('validates physical protection guards and incident loss causes', () => {
    const withGuard = plantingSchema.safeParse({
      customSpeciesName: 'Neem',
      condition: 'sapling',
      purpose: 'shade_cooling',
      protectionType: 'wire_cage',
      treesCount: 1,
      plantingDate: '2026-12-06',
      latitude: 12.97,
      longitude: 77.59
    });
    expect(withGuard.success).toBe(true);
    if (withGuard.success) expect(withGuard.data.protectionType).toBe('wire_cage');

    const badGuard = plantingSchema.safeParse({
      customSpeciesName: 'Neem',
      condition: 'sapling',
      purpose: 'shade_cooling',
      protectionType: 'force_field',
      treesCount: 1,
      plantingDate: '2026-12-06',
      latitude: 12.97,
      longitude: 77.59
    });
    expect(badGuard.success).toBe(false);

    const incident = checkInSchema.safeParse({
      checkedAt: '2026-12-06',
      status: 'dead',
      survivedCount: 0,
      lossCause: 'animal_grazing',
      notes: 'Goats broke through unfenced corner.'
    });
    expect(incident.success).toBe(true);
    if (incident.success) expect(incident.data.lossCause).toBe('animal_grazing');

    const stageUpdate = checkInSchema.safeParse({
      checkedAt: '2026-12-20',
      status: 'thriving',
      growthStage: 'young_tree',
      survivedCount: 1,
      heightCm: 145
    });
    expect(stageUpdate.success).toBe(true);
    if (stageUpdate.success) expect(stageUpdate.data.growthStage).toBe('young_tree');
    expect(PLANT_CONDITION_LABELS.young_tree).toBe('Young Tree');

    const badStage = checkInSchema.safeParse({
      checkedAt: '2026-12-20',
      status: 'thriving',
      growthStage: 'giant_beanstalk',
      survivedCount: 1
    });
    expect(badStage.success).toBe(false);
  });

  it('includes protection guard and generates printable QR stake tag PDF bytes', async () => {
    const csv = buildPlantingsCsv([
      {
        id: '11111111-1111-4111-8111-111111111111',
        user_id: 'u1',
        organization_id: null,
        species_id: null,
        custom_species_name: 'Moringa',
        condition: 'sapling',
        purpose: 'fruit_production',
        protection_type: 'bamboo_guard',
        site_status: 'lost_archived',
        replanted_from_id: null,
        trees_count: 1,
        planting_date: '2026-12-01',
        latitude: 12.97,
        longitude: 77.59,
        location_name: 'Park Gate',
        notes: null,
        is_public: false,
        client_mutation_id: null,
        deleted_at: null,
        created_at: '2026-12-01T00:00:00Z',
        updated_at: '2026-12-01T00:00:00Z'
      }
    ]);
    expect(csv).toContain('bamboo_guard');
    expect(csv).toContain('lost_archived');

    const pdfBytes = await generateTreeTagPdfBytes({
      plantingId: '11111111-1111-4111-8111-111111111111',
      speciesName: 'Neem Tree',
      scientificName: 'Azadirachta indica',
      treesCount: 1,
      plantingDate: '2026-12-06',
      protectionLabel: 'Wire Mesh Cage',
      locationName: 'North Park'
    });
    expect(pdfBytes.byteLength).toBeGreaterThan(1000);
    const header = new TextDecoder().decode(pdfBytes.slice(0, 5));
    expect(header).toBe('%PDF-');
  });

  it('resolves effective subscription plan including 1-year trialing launch pass and expiry fallback', () => {
    const now = Date.parse('2026-12-06T12:00:00Z');
    expect(getEffectivePlan(null, now)).toBe('free');
    expect(
      getEffectivePlan(
        {
          id: 's1',
          user_id: 'u1',
          organization_id: null,
          provider: 'stripe',
          plan: 'pro',
          status: 'trialing',
          trial_ends_at: '2027-12-06T12:00:00Z',
          current_period_end: '2027-12-06T12:00:00Z',
          cancel_at_period_end: true
        },
        now
      )
    ).toBe('pro');

    expect(
      getEffectivePlan(
        {
          id: 's1',
          user_id: 'u1',
          organization_id: null,
          provider: 'stripe',
          plan: 'pro',
          status: 'trialing',
          trial_ends_at: '2026-12-05T12:00:00Z',
          current_period_end: '2026-12-05T12:00:00Z',
          cancel_at_period_end: true
        },
        now
      )
    ).toBe('free');

    expect(
      getEffectivePlan(
        {
          id: 's1',
          user_id: 'u1',
          organization_id: null,
          provider: 'stripe',
          plan: 'pro',
          status: 'canceled',
          trial_ends_at: null,
          current_period_end: null,
          cancel_at_period_end: true
        },
        now
      )
    ).toBe('free');
  });

  it('validates camera & gallery image files cleanly before compression', () => {
    const okCameraJpeg = new File([new Uint8Array(1024)], 'camera.jpg', { type: 'image/jpeg' });
    const phoneNoMime = new File([new Uint8Array(512)], 'IMG_20261208.jpg', { type: '' });
    const emptyFile = new File([], 'empty.jpg', { type: 'image/jpeg' });
    const bigCameraJpeg = new File([new Uint8Array(1)], 'big.jpg', { type: 'image/jpeg' });
    Object.defineProperty(bigCameraJpeg, 'size', { value: 12 * 1024 * 1024 });
    const hugeFile = new File([new Uint8Array(1)], 'huge.jpg', { type: 'image/jpeg' });
    Object.defineProperty(hugeFile, 'size', { value: 25 * 1024 * 1024 });
    const badMime = new File([new Uint8Array(16)], 'doc.pdf', { type: 'application/pdf' });

    expect(validateImageFile(okCameraJpeg)).toBeNull();
    expect(validateImageFile(phoneNoMime)).toBeNull();
    expect(validateImageFile(emptyFile)).toContain('empty');
    expect(validateImageFile(bigCameraJpeg)).toBeNull();
    expect(validateImageFile(hugeFile)).toContain('20 MB');
    expect(validateImageFile(badMime)).toContain('allowed');
  });

  it('surfaces actionable safe errors for missing migrations, storage blocks, and user-facing photo errors', () => {
    const missingCol = toSafeErrorMessage({
      code: 'PGRST204',
      message: "Could not find the 'protection_type' column of 'plantings' in the schema cache"
    });
    expect(missingCol).toContain('SQL migrations (0006–0009)');
    expect(missingCol).not.toContain('protection_type');

    const storageUnauthorized = toSafeErrorMessage({
      statusCode: '403',
      error: 'Unauthorized',
      message: 'new row violates row-level security policy'
    });
    expect(storageUnauthorized).toContain('0009_photo_proof_verification.sql');

    const bucketMissing = toSafeErrorMessage({ message: 'Bucket not found' });
    expect(bucketMissing).toContain('0002_rls_and_limits.sql');

    const decodeErr = toSafeErrorMessage(
      new UserFacingError('Could not decode this photo format in your browser.')
    );
    expect(decodeErr).toContain('Could not decode');

    const mobileFileErr = toSafeErrorMessage({
      name: 'NotReadableError',
      message: 'The requested file could not be read'
    });
    expect(mobileFileErr).toContain('mobile browser');

    const safeRef = toSafeErrorMessage({
      code: '54000',
      message: 'internal limit reached'
    });
    expect(safeRef).toContain('(Ref: 54000)');
  });

  it('constructs safe Stripe and Razorpay checkout URLs with user attribution params', () => {
    const stripe = buildStripeCheckoutUrl(
      'https://buy.stripe.com/test_pro',
      'user-123',
      'steward@treequill.com'
    );
    expect(stripe).toContain('client_reference_id=user-123');
    expect(stripe).toContain('prefilled_email=steward%40treequill.com');

    const rzp = buildRazorpayCheckoutUrl(
      'https://rzp.io/l/treequill-team',
      'user-123',
      'steward@treequill.com',
      'team'
    );
    expect(rzp).toContain('notes%5Buser_id%5D=user-123');
    expect(rzp).toContain('notes%5Bplan%5D=team');
    expect(rzp).toContain('prefill%5Bemail%5D=steward%40treequill.com');

    expect(buildStripeCheckoutUrl('javascript:alert(1)', 'u1', 'a@b.com')).toBeNull();
    expect(buildRazorpayCheckoutUrl('', 'u1', 'a@b.com', 'pro')).toBeNull();
  });
});
