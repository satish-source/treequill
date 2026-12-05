import { useState, type SyntheticEvent } from 'react';
import { getSupabaseClient, isSupabaseConfigured } from '@/lib/supabase';
import { contactSchema } from '@/lib/validation/schemas';
import { siteConfig } from '@/config/site';

export function ContactForm() {
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [topic, setTopic] = useState<'General question' | 'Schools & NGOs' | 'Billing & plans' | 'Bug report' | 'Privacy & data'>('General question');
  const [message, setMessage] = useState('');
  const [website, setWebsite] = useState(''); // honeypot
  const [sending, setSending] = useState(false);
  const [sent, setSent] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function handleSubmit(e: SyntheticEvent<HTMLFormElement>) {
    e.preventDefault();
    setError(null);

    const parsed = contactSchema.safeParse({ name, email, topic, message, website });
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message || 'Please check all fields.');
      return;
    }

    if (!isSupabaseConfigured()) {
      setError(`Backend not connected yet. Email us directly at ${siteConfig.emails.support}.`);
      return;
    }

    setSending(true);
    const { data, error: fnErr } = await getSupabaseClient().functions.invoke('contact-form', {
      body: parsed.data
    });
    setSending(false);

    if (fnErr || data?.error) {
      setError(`Unable to send right now. Email us directly at ${siteConfig.emails.support}.`);
      return;
    }
    setSent(true);
  }

  if (sent) {
    return (
      <div role="status" className="rounded-xl border border-[#2E6F40]/40 bg-[#2E6F40]/10 p-6 text-sm">
        <h2 className="font-serif-display text-xl font-bold">Message received</h2>
        <p className="mt-1 text-[var(--text-secondary)]">
          Thank you for writing. We reply to all support and school/NGO inquiries via {siteConfig.emails.support}.
        </p>
      </div>
    );
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-4 rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6">
      <div className="hidden" aria-hidden="true">
        <label>
          Leave this field blank
          <input type="text" tabIndex={-1} autoComplete="off" value={website} onChange={(e) => setWebsite(e.target.value)} />
        </label>
      </div>

      <div className="grid gap-4 sm:grid-cols-2">
        <label className="text-sm font-medium">
          Your name
          <input
            type="text"
            required
            value={name}
            onChange={(e) => setName(e.target.value)}
            className="mt-1.5 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
          />
        </label>
        <label className="text-sm font-medium">
          Email address
          <input
            type="email"
            required
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            className="mt-1.5 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
          />
        </label>
      </div>

      <label className="block text-sm font-medium">
        Topic
        <select
          value={topic}
          onChange={(e) => setTopic(e.target.value as typeof topic)}
          className="mt-1.5 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
        >
          <option value="General question">General question</option>
          <option value="Schools & NGOs">Schools & NGOs</option>
          <option value="Billing & plans">Billing & plans</option>
          <option value="Bug report">Bug report</option>
          <option value="Privacy & data">Privacy & data</option>
        </select>
      </label>

      <label className="block text-sm font-medium">
        Message
        <textarea
          rows={5}
          required
          value={message}
          onChange={(e) => setMessage(e.target.value)}
          className="mt-1.5 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
        />
      </label>

      {error && (
        <p role="alert" className="text-sm text-red-700 dark:text-red-300">
          {error}
        </p>
      )}

      <button
        type="submit"
        disabled={sending}
        className="rounded-md bg-[#163020] dark:bg-[#52b788] px-6 py-2.5 text-sm font-semibold text-white dark:text-[#0f1a13]"
      >
        {sending ? 'Sending...' : 'Send message'}
      </button>
    </form>
  );
}
