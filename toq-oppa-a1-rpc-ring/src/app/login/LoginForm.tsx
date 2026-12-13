'use client';

import { useState } from 'react';
import { safeNextPath } from '@/lib/auth/redirect';
import { supabaseBrowser, supabaseConfigured } from '@/lib/supabase/client';

export default function LoginForm({ next }: { next: string }) {
  const [email, setEmail] = useState('');
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const configured = supabaseConfigured();
  const destination = safeNextPath(next);

  function callbackUrl(): string {
    return `${window.location.origin}/auth/callback?next=${encodeURIComponent(destination)}`;
  }

  async function magicLink(event: React.FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    setMessage(null);
    try {
      const { error: err } = await supabaseBrowser().auth.signInWithOtp({
        email: email.trim(),
        options: { emailRedirectTo: callbackUrl() },
      });
      if (err) throw err;
      setMessage('Enviamos um link de acesso para o seu e-mail. Abra o link para entrar.');
    } catch {
      setError('Não foi possível enviar o link. Confira o e-mail e tente novamente.');
    } finally {
      setBusy(false);
    }
  }

  async function google() {
    setBusy(true);
    setError(null);
    try {
      const { error: err } = await supabaseBrowser().auth.signInWithOAuth({
        provider: 'google',
        options: { redirectTo: callbackUrl() },
      });
      if (err) throw err;
    } catch {
      setError(
        'Não foi possível iniciar o login com Google. Se o provedor ainda não estiver ' +
          'habilitado no Supabase, use o link por e-mail.',
      );
      setBusy(false);
    }
  }

  if (!configured) {
    return (
      <p className="error" role="alert">
        O acesso ainda não está configurado neste ambiente (variáveis públicas do
        Supabase ausentes).
      </p>
    );
  }

  return (
    <>
      <form onSubmit={magicLink}>
        <label htmlFor="email">E-mail</label>
        <input
          id="email"
          name="email"
          type="email"
          autoComplete="email"
          required
          value={email}
          onChange={(e) => setEmail(e.target.value)}
          placeholder="voce@exemplo.com"
        />
        <p className="hint">Enviamos um link de acesso (Magic Link), sem senha.</p>
        <button type="submit" disabled={busy}>
          {busy ? 'Enviando…' : 'Enviar link de acesso'}
        </button>
      </form>
      <p>
        <button type="button" className="secondary" onClick={google} disabled={busy}>
          Entrar com Google
        </button>
      </p>
      {message ? (
        <p className="success" role="status">
          {message}
        </p>
      ) : null}
      {error ? (
        <p className="error" role="alert">
          {error}
        </p>
      ) : null}
    </>
  );
}
