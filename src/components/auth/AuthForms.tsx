import { useEffect, useState, type SyntheticEvent } from 'react';
import { getSupabaseClient, isSupabaseConfigured, resolveActiveSession } from '@/lib/supabase';
import { loginSchema, passwordSchema, signupSchema } from '@/lib/validation/schemas';
import { toSafeErrorMessage } from '@/lib/errors';

function SetupNotice() {
  return (
    <div className="rounded-lg border border-amber-500/40 bg-amber-500/10 p-4 text-sm text-[var(--text-primary)]">
      <p className="font-semibold">Supabase is not connected yet</p>
      <p className="mt-1 text-[var(--text-secondary)]">
        Add <code className="font-mono text-xs">PUBLIC_SUPABASE_URL</code> and{' '}
        <code className="font-mono text-xs">PUBLIC_SUPABASE_ANON_KEY</code> in <code className="font-mono text-xs">.env</code>{' '}
        (see <code className="font-mono text-xs">docs/SUPABASE_SETUP.md</code>).
      </p>
    </div>
  );
}

function PasswordChecklist({ password }: { password: string }) {
  const rules = [
    { label: 'At least 10 characters', ok: password.length >= 10 },
    { label: 'One lowercase letter', ok: /[a-z]/.test(password) },
    { label: 'One uppercase letter', ok: /[A-Z]/.test(password) },
    { label: 'One number', ok: /[0-9]/.test(password) }
  ];
  return (
    <ul className="mt-2 grid grid-cols-2 gap-1 text-xs text-[var(--text-secondary)]" aria-label="Password requirements">
      {rules.map((r) => (
        <li key={r.label} className={r.ok ? 'text-[#2E6F40] dark:text-[#74C69D] font-medium' : ''}>
          {r.ok ? '✓ ' : '• '}
          {r.label}
        </li>
      ))}
    </ul>
  );
}

type OAuthProvider = 'google' | 'github' | 'azure' | 'apple';

const OAUTH_LABELS: Record<OAuthProvider, string> = {
  google: 'Continue with Google',
  github: 'Continue with GitHub',
  azure: 'Continue with Microsoft',
  apple: 'Continue with Apple'
};

function getEnabledOAuthProviders(): OAuthProvider[] {
  const raw = (import.meta.env.PUBLIC_OAUTH_PROVIDERS as string | undefined) || 'google';
  const allowed: OAuthProvider[] = ['google', 'github', 'azure', 'apple'];
  const parsed = raw
    .split(',')
    .map((s) => s.trim().toLowerCase())
    .filter((s): s is OAuthProvider => allowed.includes(s as OAuthProvider));
  return parsed.length > 0 ? parsed : ['google'];
}

function OAuthButtons({
  disabled,
  configured,
  onError
}: {
  disabled: boolean;
  configured: boolean;
  onError: (msg: string) => void;
}) {
  const providers = getEnabledOAuthProviders();

  async function handleOAuth(provider: OAuthProvider) {
    if (!configured) {
      onError('Supabase is not configured in .env yet.');
      return;
    }
    onError('');
    const { error: oauthErr } = await getSupabaseClient().auth.signInWithOAuth({
      provider,
      options: { redirectTo: `${window.location.origin}/verify-email` }
    });
    if (oauthErr) onError(toSafeErrorMessage(oauthErr));
  }

  return (
    <div className="space-y-2.5">
      {providers.map((provider) => (
        <button
          key={provider}
          type="button"
          onClick={() => handleOAuth(provider)}
          disabled={disabled}
          className="w-full flex items-center justify-center gap-2.5 rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-4 py-2.5 text-sm font-semibold text-[var(--text-primary)] hover:bg-[var(--bg-subtle)] transition-colors disabled:opacity-50"
        >
          {provider === 'google' && (
            <svg width="18" height="18" viewBox="0 0 24 24" aria-hidden="true">
              <path fill="#4285F4" d="M23.745 12.27c0-.7-.06-1.4-.19-2.07H12v4.51h6.6c-.29 1.52-1.14 2.82-2.4 3.68v3.05h3.88c2.27-2.09 3.665-5.17 3.665-9.17z" />
              <path fill="#34A853" d="M12 24c3.24 0 5.95-1.08 7.93-2.91l-3.88-3.05c-1.08.72-2.45 1.16-4.05 1.16-3.12 0-5.77-2.11-6.72-4.96H1.29v3.14C3.26 21.3 7.31 24 12 24z" />
              <path fill="#FBBC05" d="M5.28 14.24c-.24-.72-.38-1.49-.38-2.24s.14-1.52.38-2.24V6.62H1.29C.47 8.24 0 10.06 0 12s.47 3.76 1.29 5.38l3.99-3.14z" />
              <path fill="#EA4335" d="M12 4.75c1.77 0 3.35.61 4.6 1.8l3.42-3.42C17.95 1.19 15.24 0 12 0 7.31 0 3.26 2.7 1.29 6.62l3.99 3.14c.95-2.85 3.6-4.96 6.72-4.96z" />
            </svg>
          )}
          <span>{OAUTH_LABELS[provider]}</span>
        </button>
      ))}
    </div>
  );
}

function useRedirectAuthenticatedToApp(configured: boolean) {
  useEffect(() => {
    if (!configured) return;
    let active = true;
    resolveActiveSession().then((session) => {
      if (active && session) window.location.replace('/app');
    });
    return () => {
      active = false;
    };
  }, [configured]);
}

export function LoginForm() {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);
  const [needsVerify, setNeedsVerify] = useState(false);
  const configured = isSupabaseConfigured();

  useRedirectAuthenticatedToApp(configured);

  async function handleLogin(e: SyntheticEvent<HTMLFormElement>) {
    e.preventDefault();
    setError(null);
    setInfo(null);
    setNeedsVerify(false);

    const parsed = loginSchema.safeParse({ email, password });
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message || 'Check your inputs.');
      return;
    }
    if (!configured) {
      setError('Supabase is not configured in .env yet.');
      return;
    }

    setLoading(true);
    try {
      const supabase = getSupabaseClient();
      const { error: authErr } = await supabase.auth.signInWithPassword({
        email: parsed.data.email,
        password: parsed.data.password
      });
      if (authErr) {
        if (authErr.message.includes('Email not confirmed')) setNeedsVerify(true);
        setError(toSafeErrorMessage(authErr));
        return;
      }
      window.location.replace('/app');
    } catch (err) {
      setError(toSafeErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }

  async function resendConfirmation() {
    if (!email || !configured) return;
    setLoading(true);
    const { error: resendErr } = await getSupabaseClient().auth.resend({
      type: 'signup',
      email,
      options: { emailRedirectTo: `${window.location.origin}/verify-email` }
    });
    setLoading(false);
    if (resendErr) setError(toSafeErrorMessage(resendErr));
    else setInfo('Verification email sent. Check your inbox and spam folder.');
  }

  return (
    <div className="space-y-5">
      {!configured && <SetupNotice />}

      <OAuthButtons
        disabled={loading}
        configured={configured}
        onError={(msg) => setError(msg || null)}
      />

      <div className="relative flex items-center py-1">
        <div className="grow border-t border-[var(--border-color)]" />
        <span className="mx-3 text-xs uppercase tracking-wider text-[var(--text-secondary)]">or</span>
        <div className="grow border-t border-[var(--border-color)]" />
      </div>

      <form onSubmit={handleLogin} className="space-y-4" noValidate>
        <div>
          <label htmlFor="login-email" className="block text-sm font-medium text-[var(--text-primary)]">
            Email address
          </label>
          <input
            id="login-email"
            type="email"
            autoComplete="email"
            required
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            className="mt-1.5 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm text-[var(--text-primary)]"
          />
        </div>

        <div>
          <div className="flex items-center justify-between">
            <label htmlFor="login-password" className="block text-sm font-medium text-[var(--text-primary)]">
              Password
            </label>
            <a href="/forgot-password" className="text-xs text-[var(--accent-secondary)] hover:underline">
              Forgot password?
            </a>
          </div>
          <input
            id="login-password"
            type="password"
            autoComplete="current-password"
            required
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            className="mt-1.5 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm text-[var(--text-primary)]"
          />
        </div>

        {error && (
          <div role="alert" className="rounded-md border border-red-500/40 bg-red-500/10 px-3 py-2 text-sm text-red-700 dark:text-red-300">
            {error}
            {needsVerify && (
              <button
                type="button"
                onClick={resendConfirmation}
                className="mt-2 block text-xs font-semibold underline"
              >
                Resend verification email
              </button>
            )}
          </div>
        )}

        {info && (
          <div role="status" className="rounded-md border border-[#2E6F40]/40 bg-[#2E6F40]/10 px-3 py-2 text-sm text-[#163020] dark:text-[#74C69D]">
            {info}
          </div>
        )}

        <button
          type="submit"
          disabled={loading}
          className="w-full rounded-md bg-[#163020] dark:bg-[#52b788] px-4 py-2.5 text-sm font-semibold text-white dark:text-[#0f1a13] hover:bg-[#0f2417] dark:hover:bg-[#74c69d] transition-colors disabled:opacity-50"
        >
          {loading ? 'Signing in...' : 'Sign in'}
        </button>
      </form>

      <p className="text-center text-sm text-[var(--text-secondary)]">
        New to Treequill?{' '}
        <a href="/signup" className="font-semibold text-[var(--accent-secondary)] hover:underline">
          Create a free account
        </a>
      </p>
    </div>
  );
}

export function SignupForm() {
  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState(false);
  const configured = isSupabaseConfigured();

  useRedirectAuthenticatedToApp(configured);

  async function handleSignup(e: SyntheticEvent<HTMLFormElement>) {
    e.preventDefault();
    setError(null);
    const parsed = signupSchema.safeParse({ fullName, email, password });
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message || 'Check your inputs.');
      return;
    }
    if (!configured) {
      setError('Supabase is not configured in .env yet.');
      return;
    }

    setLoading(true);
    try {
      const { error: signErr } = await getSupabaseClient().auth.signUp({
        email: parsed.data.email,
        password: parsed.data.password,
        options: {
          data: { full_name: parsed.data.fullName },
          emailRedirectTo: `${window.location.origin}/verify-email`
        }
      });
      if (signErr) {
        setError(toSafeErrorMessage(signErr));
        return;
      }
      setDone(true);
    } catch (err) {
      setError(toSafeErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }

  if (done) {
    return (
      <div role="status" className="space-y-4 rounded-lg border border-[#2E6F40]/40 bg-[#2E6F40]/10 p-5 text-sm">
        <h2 className="font-serif-display text-xl font-bold text-[var(--text-primary)]">Verify your email</h2>
        <p className="text-[var(--text-secondary)]">
          We sent a verification link to <strong>{email}</strong>. Click the link in that email to activate your Treequill account.
        </p>
        <a href="/login" className="inline-block font-semibold text-[var(--accent-secondary)] underline">
          Return to sign in
        </a>
      </div>
    );
  }

  return (
    <div className="space-y-5">
      {!configured && <SetupNotice />}

      <OAuthButtons
        disabled={loading}
        configured={configured}
        onError={(msg) => setError(msg || null)}
      />

      <div className="relative flex items-center py-1">
        <div className="grow border-t border-[var(--border-color)]" />
        <span className="mx-3 text-xs uppercase tracking-wider text-[var(--text-secondary)]">or</span>
        <div className="grow border-t border-[var(--border-color)]" />
      </div>

      <form onSubmit={handleSignup} className="space-y-4" noValidate>
        <div>
          <label htmlFor="signup-name" className="block text-sm font-medium text-[var(--text-primary)]">
            Full name
          </label>
          <input
            id="signup-name"
            type="text"
            autoComplete="name"
            required
            value={fullName}
            onChange={(e) => setFullName(e.target.value)}
            className="mt-1.5 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm text-[var(--text-primary)]"
          />
        </div>

        <div>
          <label htmlFor="signup-email" className="block text-sm font-medium text-[var(--text-primary)]">
            Email address
          </label>
          <input
            id="signup-email"
            type="email"
            autoComplete="email"
            required
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            className="mt-1.5 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm text-[var(--text-primary)]"
          />
        </div>

        <div>
          <label htmlFor="signup-password" className="block text-sm font-medium text-[var(--text-primary)]">
            Password
          </label>
          <input
            id="signup-password"
            type="password"
            autoComplete="new-password"
            required
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            className="mt-1.5 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm text-[var(--text-primary)]"
          />
          <PasswordChecklist password={password} />
        </div>

        {error && (
          <div role="alert" className="rounded-md border border-red-500/40 bg-red-500/10 px-3 py-2 text-sm text-red-700 dark:text-red-300">
            {error}
          </div>
        )}

        <button
          type="submit"
          disabled={loading}
          className="w-full rounded-md bg-[#163020] dark:bg-[#52b788] px-4 py-2.5 text-sm font-semibold text-white dark:text-[#0f1a13] hover:bg-[#0f2417] dark:hover:bg-[#74c69d] transition-colors disabled:opacity-50"
        >
          {loading ? 'Creating account...' : 'Create free account'}
        </button>

        <p className="text-xs text-[var(--text-secondary)]">
          By creating an account, you agree to the <a href="/terms" className="underline">Terms</a> and{' '}
          <a href="/privacy" className="underline">Privacy Policy</a>.
        </p>
      </form>

      <p className="text-center text-sm text-[var(--text-secondary)]">
        Already have an account?{' '}
        <a href="/login" className="font-semibold text-[var(--accent-secondary)] hover:underline">
          Sign in
        </a>
      </p>
    </div>
  );
}

const attemptedCodes = new Set<string>();

export function VerifyEmailView() {
  const [status, setStatus] = useState<'checking' | 'verified' | 'error'>('checking');
  const [message, setMessage] = useState('Confirming your session...');

  useEffect(() => {
    if (!isSupabaseConfigured()) {
      setStatus('error');
      setMessage('Supabase is not configured in .env yet.');
      return;
    }

    const params = new URLSearchParams(window.location.search);
    const urlError = params.get('error_description') || params.get('error');
    if (urlError) {
      setStatus('error');
      setMessage(urlError);
      return;
    }

    const supabase = getSupabaseClient();
    const code = params.get('code');
    let cancelled = false;

    const finishSuccess = () => {
      if (cancelled) return;
      setStatus('verified');
      setMessage('Signed in. Redirecting to your Treequill workspace...');
      setTimeout(() => window.location.replace('/app'), 600);
    };

    const { data: sub } = supabase.auth.onAuthStateChange((_event, session) => {
      if (session) finishSuccess();
    });

    const run = async () => {
      // Wait briefly for detectSessionInUrl: true to finish automatic PKCE/hash exchange
      const firstCheck = await supabase.auth.getSession();
      if (firstCheck.data.session) {
        finishSuccess();
        return;
      }

      if (code && !attemptedCodes.has(code)) {
        attemptedCodes.add(code);
        const { data: exchanged, error } = await supabase.auth.exchangeCodeForSession(code);
        if (exchanged.session) {
          finishSuccess();
          return;
        }
        // Re-check session in case detectSessionInUrl completed concurrently
        const retryCheck = await supabase.auth.getSession();
        if (retryCheck.data.session) {
          finishSuccess();
          return;
        }
        if (error && !cancelled) {
          setStatus('error');
          setMessage(toSafeErrorMessage(error));
          return;
        }
      }

      if (!cancelled) {
        setStatus('error');
        setMessage('No active verification session found. Try signing in again.');
      }
    };

    run();
    return () => {
      cancelled = true;
      sub.subscription.unsubscribe();
    };
  }, []);

  return (
    <div className="space-y-4 text-sm">
      <p className={status === 'error' ? 'text-red-700 dark:text-red-300' : 'text-[var(--text-primary)]'}>
        {message}
      </p>
      <div className="flex gap-3">
        <a href="/app" className="font-semibold text-[var(--accent-secondary)] underline">
          Go to dashboard
        </a>
        <a href="/login" className="text-[var(--text-secondary)] underline">
          Sign in
        </a>
      </div>
    </div>
  );
}

export function ForgotPasswordForm() {
  const [email, setEmail] = useState('');
  const [loading, setLoading] = useState(false);
  const [sent, setSent] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function handleSubmit(e: SyntheticEvent<HTMLFormElement>) {
    e.preventDefault();
    setError(null);
    if (!email.includes('@')) {
      setError('Enter a valid email address.');
      return;
    }
    if (!isSupabaseConfigured()) {
      setError('Supabase is not configured in .env yet.');
      return;
    }
    setLoading(true);
    const { error: resetErr } = await getSupabaseClient().auth.resetPasswordForEmail(email.trim(), {
      redirectTo: `${window.location.origin}/reset-password`
    });
    setLoading(false);
    if (resetErr) setError(toSafeErrorMessage(resetErr));
    else setSent(true);
  }

  if (sent) {
    return (
      <div role="status" className="space-y-3 text-sm">
        <p className="text-[var(--text-primary)]">
          If an account exists for <strong>{email}</strong>, a password reset link has been sent.
        </p>
        <a href="/login" className="inline-block font-semibold text-[var(--accent-secondary)] underline">
          Return to sign in
        </a>
      </div>
    );
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-4" noValidate>
      <div>
        <label htmlFor="forgot-email" className="block text-sm font-medium text-[var(--text-primary)]">
          Account email
        </label>
        <input
          id="forgot-email"
          type="email"
          required
          value={email}
          onChange={(e) => setEmail(e.target.value)}
          className="mt-1.5 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm text-[var(--text-primary)]"
        />
      </div>
      {error && (
        <p role="alert" className="text-sm text-red-700 dark:text-red-300">
          {error}
        </p>
      )}
      <button
        type="submit"
        disabled={loading}
        className="w-full rounded-md bg-[#163020] dark:bg-[#52b788] px-4 py-2.5 text-sm font-semibold text-white dark:text-[#0f1a13]"
      >
        {loading ? 'Sending link...' : 'Send reset link'}
      </button>
    </form>
  );
}

export function ResetPasswordForm() {
  const [password, setPassword] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState(false);

  async function handleSubmit(e: SyntheticEvent<HTMLFormElement>) {
    e.preventDefault();
    setError(null);
    const parsed = passwordSchema.safeParse(password);
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message || 'Choose a stronger password.');
      return;
    }
    if (!isSupabaseConfigured()) {
      setError('Supabase is not configured in .env yet.');
      return;
    }
    setLoading(true);
    const { error: updErr } = await getSupabaseClient().auth.updateUser({ password: parsed.data });
    setLoading(false);
    if (updErr) setError(toSafeErrorMessage(updErr));
    else {
      setDone(true);
      setTimeout(() => window.location.replace('/app'), 1000);
    }
  }

  if (done) {
    return <p className="text-sm text-[#2E6F40] dark:text-[#74C69D]">Password updated. Redirecting to dashboard...</p>;
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-4" noValidate>
      <div>
        <label htmlFor="reset-password" className="block text-sm font-medium text-[var(--text-primary)]">
          New password
        </label>
        <input
          id="reset-password"
          type="password"
          required
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          className="mt-1.5 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm text-[var(--text-primary)]"
        />
        <PasswordChecklist password={password} />
      </div>
      {error && (
        <p role="alert" className="text-sm text-red-700 dark:text-red-300">
          {error}
        </p>
      )}
      <button
        type="submit"
        disabled={loading}
        className="w-full rounded-md bg-[#163020] dark:bg-[#52b788] px-4 py-2.5 text-sm font-semibold text-white dark:text-[#0f1a13]"
      >
        {loading ? 'Updating...' : 'Update password'}
      </button>
    </form>
  );
}
