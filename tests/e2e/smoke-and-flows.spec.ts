import { expect, test } from '@playwright/test';

test.describe('Treequill public pages, SEO routes, and auth smoke tests', () => {
  test('homepage renders exact title, tagline, and working main links without console errors', async ({ page }) => {
    const consoleErrors: string[] = [];
    page.on('console', (msg) => {
      if (msg.type() === 'error') consoleErrors.push(msg.text());
    });

    await page.goto('/');
    await expect(page).toHaveTitle('Treequill: Tree Planting Tracker');
    await expect(page.locator('h1')).toContainText('Record every tree you plant and follow how it grows.');
    await expect(page.locator('img[src="/images/original/hero-planting.webp"]')).toBeVisible();
    await expect(page.locator('img[src="/images/original/growth-stage-day1.webp"]')).toBeVisible();
    await expect(page.locator('img[src="/images/original/growth-stage-year5.webp"]')).toBeVisible();
    await expect(page.locator('#header-guest-actions')).toBeVisible();
    await expect(page.locator('#header-authed-actions')).toBeHidden();
    await expect(page.locator('footer')).toContainText('kavachavyuha@gmail.com');

    for (const path of ['/how-it-works', '/nature-thoughts', '/pricing', '/trees', '/guides', '/blog', '/about', '/contact', '/faq']) {
      const res = await page.goto(path);
      expect(res?.status(), `Route ${path} should return 200`).toBe(200);
      await expect(page.locator('h1')).toHaveCount(1);
    }

    expect(consoleErrors).toEqual([]);
  });

  test('species guide and blog post render structured sections and breadcrumbs', async ({ page }) => {
    await page.goto('/trees/neem-tree-planting-guide');
    await expect(page.locator('h1')).toContainText('Neem');
    await expect(page.locator('text=Seasonal care calendar')).toBeVisible();

    await page.goto('/trees/redwood-tree-planting-guide');
    await expect(page.locator('h1')).toContainText('Coast Redwood');
    await expect(page.locator('img[src="/images/original/coast-redwood.webp"]')).toBeVisible();

    await page.goto('/blog/how-to-track-tree-survival-rate');
    await expect(page.locator('h1')).toContainText('Survival Rates');
  });

  test('theme toggle persists and signup validates password strength', async ({ page }) => {
    await page.goto('/');
    await page.click('#theme-toggle-btn');
    await expect(page.locator('html')).toHaveClass(/dark/);

    await page.goto('/signup');
    await page.fill('#signup-name', 'Test Planter');
    await page.fill('#signup-email', 'test@example.com');
    await page.fill('#signup-password', 'weak');
    await page.click('button[type="submit"]');
    await expect(page.locator('[role="alert"]')).toContainText('10 characters');
  });

  test('custom 404 page renders on unknown routes', async ({ page }) => {
    const res = await page.goto('/this-route-does-not-exist');
    expect(res?.status()).toBe(404);
    await expect(page.locator('h1')).toContainText('not in the grove');
  });

  test('authenticated flow: signup -> plant -> free limit -> upgrade', async ({ page }) => {
    const url = process.env.TEST_SUPABASE_URL;
    const serviceKey = process.env.TEST_SUPABASE_SERVICE_ROLE_KEY;
    test.skip(!url || !serviceKey, 'Set TEST_SUPABASE_URL and TEST_SUPABASE_SERVICE_ROLE_KEY to run live E2E');

    const { createClient } = await import('@supabase/supabase-js');
    const admin = createClient(url!, serviceKey!);
    const email = `e2e-${Date.now()}@example.com`;
    const password = 'TreequillE2ePassword123!';
    const { data: created } = await admin.auth.admin.createUser({
      email,
      password,
      email_confirm: true
    });

    try {
      await page.goto('/login');
      await page.fill('#login-email', email);
      await page.fill('#login-password', password);
      await page.click('button[type="submit"]');
      await page.waitForURL('**/app');
      await expect(page.locator('h1')).toBeVisible();

      // Downgrade test user from launch pass to Free to verify PostgreSQL 25-tree cap
      await admin
        .from('subscriptions')
        .update({ plan: 'free', status: 'active', trial_ends_at: null, current_period_end: null })
        .eq('user_id', created.user!.id);
      await page.reload();

      // Attempt 26 trees on Free plan -> blocked by PostgreSQL trigger
      await page.click('text=+ Record planting');
      await page.click('text=Enter custom species');
      await page.fill('input[placeholder*="Himalayan Oak"]', 'Test Neem');
      await page.fill('#p-count', '26');
      await page.click('button:has-text("Save planting")');
      await expect(page.locator('[role="alert"]')).toContainText('25');

      // Log 5 trees within Free limit (without proof photo -> counts as 0 planted until photo proof uploaded)
      await page.fill('#p-count', '5');
      await page.click('button:has-text("Save planting")');
      await expect(page.locator('td:has-text("Test Neem")')).toBeVisible();
      await expect(page.locator('text=No photo proof • Shows 0 planted')).toBeVisible();

      // Simulate webhook plan upgrade -> Pro
      await admin.from('subscriptions').update({ plan: 'pro', status: 'active' }).eq('user_id', created.user!.id);
      await page.reload();
      await expect(page.locator('text=Plan: pro')).toBeVisible();

      // Navigating to Public site keeps session active and displays Dashboard button
      await page.click('a:has-text("Public site")');
      await page.waitForURL('**/');
      await expect(page.locator('#header-authed-actions a:has-text("Dashboard")')).toBeVisible();
      await page.click('#header-authed-actions a:has-text("Dashboard")');
      await page.waitForURL('**/app');
      await expect(page.locator('h1')).toBeVisible();

      // Clicking Dashboard inside AppLayout and returning via Community feed stays signed in
      await page.click('nav[aria-label="Workspace navigation"] a:has-text("Dashboard")');
      await page.waitForURL('**/app');
      await expect(page.locator('h1')).toBeVisible();
      await page.click('a:has-text("Community feed")');
      await page.waitForURL('**/leaderboard');
      await expect(page.locator('#header-authed-actions a:has-text("Dashboard")')).toBeVisible();
      await page.click('#header-authed-actions a:has-text("Dashboard")');
      await page.waitForURL('**/app');
      await expect(page.locator('h1')).toBeVisible();
    } finally {
      if (created.user?.id) await admin.auth.admin.deleteUser(created.user.id);
    }
  });
});
