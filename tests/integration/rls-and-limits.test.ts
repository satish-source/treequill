import { createClient, type SupabaseClient } from '@supabase/supabase-js';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';

const TEST_URL = process.env.TEST_SUPABASE_URL;
const TEST_ANON = process.env.TEST_SUPABASE_ANON_KEY;
const TEST_SERVICE = process.env.TEST_SUPABASE_SERVICE_ROLE_KEY;
const hasLiveTestSupabase = Boolean(TEST_URL && TEST_ANON && TEST_SERVICE);

describe.skipIf(!hasLiveTestSupabase)('Supabase RLS & Database-Enforced Plan Limits', () => {
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const admin: SupabaseClient<any> | null = hasLiveTestSupabase ? createClient<any>(TEST_URL!, TEST_SERVICE!) : null;
  let userAId = '';
  let userBId = '';
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  let clientA: SupabaseClient<any>;
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  let clientB: SupabaseClient<any>;
  let plantingAId = '';

  beforeAll(async () => {
    if (!admin) return;
    const suffix = Date.now();
    const emailA = `rls-a-${suffix}@example.com`;
    const emailB = `rls-b-${suffix}@example.com`;
    const password = 'TreequillTestPassword123!';

    const resA = await admin.auth.admin.createUser({ email: emailA, password, email_confirm: true });
    const resB = await admin.auth.admin.createUser({ email: emailB, password, email_confirm: true });
    userAId = resA.data.user!.id;
    userBId = resB.data.user!.id;

    clientA = createClient<any>(TEST_URL!, TEST_ANON!);
    clientB = createClient<any>(TEST_URL!, TEST_ANON!);
    await clientA.auth.signInWithPassword({ email: emailA, password });
    await clientB.auth.signInWithPassword({ email: emailB, password });
  });

  afterAll(async () => {
    if (!admin) return;
    if (userAId) await admin.auth.admin.deleteUser(userAId);
    if (userBId) await admin.auth.admin.deleteUser(userBId);
  });

  it('blocks user B from reading or mutating user A plantings', async () => {
    const { data: created, error: insErr } = await clientA
      .from('plantings')
      .insert({
        custom_species_name: 'Neem Test',
        condition: 'sapling',
        purpose: 'shade_cooling',
        trees_count: 10,
        planting_date: '2026-12-01',
        latitude: 12.97,
        longitude: 77.59
      })
      .select('id')
      .single();

    expect(insErr).toBeNull();
    plantingAId = created!.id;

    const { data: readByB } = await clientB.from('plantings').select('*').eq('id', plantingAId);
    expect(readByB).toHaveLength(0);

    const { data: updatedByB } = await clientB
      .from('plantings')
      .update({ trees_count: 1 })
      .eq('id', plantingAId)
      .select('id');
    expect(updatedByB).toHaveLength(0);
  });

  it('enforces the 25-tree Free plan limit inside PostgreSQL', async () => {
    await admin!.from('subscriptions')
      .update({ plan: 'free', status: 'active', trial_ends_at: null, current_period_end: null })
      .eq('user_id', userAId);

    // User A already has 10 trees; inserting 16 more (total 26) must fail in DB
    const { error: limitErr } = await clientA.from('plantings').insert({
      custom_species_name: 'Oak Limit Test',
      condition: 'seedling',
      purpose: 'shade_cooling',
      trees_count: 16,
      planting_date: '2026-12-02',
      latitude: 13.0,
      longitude: 77.6
    });
    expect(limitErr).not.toBeNull();
    expect(limitErr!.message).toContain('PLAN_LIMIT_EXCEEDED');
  });

  it('prevents users from self-escalating profile role or subscription plan', async () => {
    const { error: roleErr } = await clientA
      .from('profiles')
      .update({ role: 'admin' })
      .eq('id', userAId);
    expect(roleErr).not.toBeNull();

    const { error: subErr } = await clientA
      .from('subscriptions')
      .update({ plan: 'team' })
      .eq('user_id', userAId);
    expect(subErr).not.toBeNull();
  });
});
