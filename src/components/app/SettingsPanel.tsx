import { useState, type SyntheticEvent } from 'react';
import { getSupabaseClient, type ProfileRow } from '@/lib/supabase';
import { profileUpdateSchema } from '@/lib/validation/schemas';
import { toSafeErrorMessage } from '@/lib/errors';
import { triggerFileDownload } from '@/lib/csv';

export function SettingsPanel({
  userId,
  userEmail,
  profile,
  onProfileUpdated
}: {
  userId: string;
  userEmail: string;
  profile: ProfileRow;
  onProfileUpdated: (next: ProfileRow) => void;
}) {
  const [username, setUsername] = useState(profile.username);
  const [displayName, setDisplayName] = useState(profile.display_name ?? '');
  const [bio, setBio] = useState(profile.bio ?? '');
  const [location, setLocation] = useState(profile.location ?? '');
  const [isPublic, setIsPublic] = useState(profile.is_profile_public);
  const [saving, setSaving] = useState(false);
  const [exporting, setExporting] = useState(false);
  const [deleting, setDeleting] = useState(false);
  const [deleteConfirm, setDeleteConfirm] = useState('');
  const [status, setStatus] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function handleSaveProfile(e: SyntheticEvent<HTMLFormElement>) {
    e.preventDefault();
    setStatus(null);
    setError(null);
    const parsed = profileUpdateSchema.safeParse({
      username,
      displayName,
      bio: bio || null,
      location: location || null,
      isProfilePublic: isPublic
    });
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message || 'Invalid profile input.');
      return;
    }

    setSaving(true);
    const { data, error: updErr } = await getSupabaseClient()
      .from('profiles')
      .update({
        username: parsed.data.username,
        display_name: parsed.data.displayName,
        bio: parsed.data.bio ?? null,
        location: parsed.data.location ?? null,
        is_profile_public: parsed.data.isProfilePublic
      })
      .eq('id', userId)
      .select('*')
      .single();
    setSaving(false);

    if (updErr) {
      setError(toSafeErrorMessage(updErr));
      return;
    }
    onProfileUpdated(data as ProfileRow);
    setStatus('Profile settings saved.');
  }

  async function handleExportData() {
    setExporting(true);
    setError(null);
    try {
      const supabase = getSupabaseClient();
      const [plantingsRes, checkInsRes, remindersRes, certsRes, badgesRes] = await Promise.all([
        supabase.from('plantings').select('*').eq('user_id', userId),
        supabase.from('growth_checkins').select('*').eq('user_id', userId),
        supabase.from('reminders').select('*').eq('user_id', userId),
        supabase.from('certificates').select('*').eq('user_id', userId),
        supabase.from('user_badges').select('*, badges(*)').eq('user_id', userId)
      ]);

      const bundle = {
        exportedAt: new Date().toISOString(),
        account: { id: userId, email: userEmail },
        profile,
        plantings: plantingsRes.data || [],
        growthCheckIns: checkInsRes.data || [],
        reminders: remindersRes.data || [],
        certificates: certsRes.data || [],
        badges: badgesRes.data || []
      };

      triggerFileDownload(
        `treequill-data-export-${new Date().toISOString().slice(0, 10)}.json`,
        JSON.stringify(bundle, null, 2),
        'application/json'
      );
    } catch (err) {
      setError(toSafeErrorMessage(err));
    } finally {
      setExporting(false);
    }
  }

  async function handleDeleteAccount() {
    if (deleteConfirm !== 'DELETE') {
      setError('Type DELETE in all caps to confirm account deletion.');
      return;
    }
    setDeleting(true);
    setError(null);
    try {
      const supabase = getSupabaseClient();
      const { error: fnErr } = await supabase.functions.invoke('delete-account', { method: 'POST' });
      if (fnErr) throw fnErr;
      await supabase.auth.signOut();
      window.location.replace('/');
    } catch (err) {
      setError(toSafeErrorMessage(err));
      setDeleting(false);
    }
  }

  return (
    <div className="space-y-6 max-w-2xl">
      <form onSubmit={handleSaveProfile} className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6 space-y-4">
        <h2 className="font-serif-display text-xl font-bold">Profile & public impact page</h2>
        <div className="grid gap-4 sm:grid-cols-2">
          <label className="text-xs font-medium">
            Username (for /u/profile URL)
            <input
              type="text"
              value={username}
              onChange={(e) => setUsername(e.target.value)}
              className="mt-1 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
            />
          </label>
          <label className="text-xs font-medium">
            Display name
            <input
              type="text"
              value={displayName}
              onChange={(e) => setDisplayName(e.target.value)}
              className="mt-1 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
            />
          </label>
        </div>

        <label className="block text-xs font-medium">
          City / Region
          <input
            type="text"
            value={location}
            onChange={(e) => setLocation(e.target.value)}
            className="mt-1 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
          />
        </label>

        <label className="block text-xs font-medium">
          Bio
          <textarea
            rows={2}
            value={bio}
            onChange={(e) => setBio(e.target.value)}
            className="mt-1 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
          />
        </label>

        <label className="flex items-start gap-2.5 text-sm">
          <input
            type="checkbox"
            checked={isPublic}
            onChange={(e) => setIsPublic(e.target.checked)}
            className="mt-1 rounded border-[var(--border-color)]"
          />
          <span>
            Enable my public impact profile & leaderboard entry (opt-in only; private emails and exact GPS coordinates are never shown).
          </span>
        </label>

        {isPublic && (
          <p className="text-xs text-[var(--text-secondary)]">
            Shareable link:{' '}
            <a href={`/u/${username}`} className="font-semibold text-[var(--accent-secondary)] underline">
              /u/{username}
            </a>
          </p>
        )}

        {status && <p role="status" className="text-sm text-[#2E6F40] dark:text-[#74C69D]">{status}</p>}
        {error && <p role="alert" className="text-sm text-red-700 dark:text-red-300">{error}</p>}

        <button
          type="submit"
          disabled={saving}
          className="rounded-md bg-[#163020] dark:bg-[#52b788] px-5 py-2 text-sm font-semibold text-white dark:text-[#0f1a13]"
        >
          {saving ? 'Saving...' : 'Save profile'}
        </button>
      </form>

      <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6 space-y-3">
        <h3 className="font-serif-display text-lg font-bold">Export your data</h3>
        <p className="text-sm text-[var(--text-secondary)]">
          Download a complete JSON copy of your profile, planting records, growth check-ins, reminders, and certificates.
        </p>
        <button
          type="button"
          onClick={handleExportData}
          disabled={exporting}
          className="rounded-md border border-[var(--border-color)] px-4 py-2 text-sm font-semibold hover:bg-[var(--bg-subtle)]"
        >
          {exporting ? 'Preparing JSON...' : 'Download my data (.json)'}
        </button>
      </div>

      <div className="rounded-xl border border-red-500/40 bg-red-500/5 p-6 space-y-3">
        <h3 className="font-serif-display text-lg font-bold text-red-700 dark:text-red-300">Delete account</h3>
        <p className="text-sm text-[var(--text-secondary)]">
          Permanently deletes your Treequill account, uploaded photos, planting records, and reminders. This action cannot be undone.
        </p>
        <div className="flex flex-wrap items-center gap-3">
          <input
            type="text"
            aria-label="Type DELETE to confirm"
            placeholder="Type DELETE"
            value={deleteConfirm}
            onChange={(e) => setDeleteConfirm(e.target.value)}
            className="rounded-md border border-red-500/40 bg-[var(--bg-page)] px-3 py-2 text-sm"
          />
          <button
            type="button"
            onClick={handleDeleteAccount}
            disabled={deleting}
            className="rounded-md bg-red-700 px-4 py-2 text-sm font-semibold text-white hover:bg-red-800"
          >
            {deleting ? 'Deleting...' : 'Delete my account'}
          </button>
        </div>
      </div>
    </div>
  );
}
