'use client';

import { useCallback, useState } from 'react';
import TurnstileWidget from './TurnstileWidget';
import type { PublicVisitorRole } from '@/lib/public-doorbell';

export default function RingButton({ code, role }: { code: string; role: PublicVisitorRole }) {
  const [state, setState] = useState<'idle' | 'locating' | 'ringing' | 'done' | 'error'>('idle');
  const [message, setMessage] = useState('');
  const [turnstileToken, setTurnstileToken] = useState<string | null>(null);
  const handleTurnstileToken = useCallback((token: string | null) => setTurnstileToken(token), []);

  async function ring(coords?: GeolocationCoordinates) {
    setState('ringing');
    try {
      const res = await fetch('/api/bell/ring', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          short_code: code,
          visitor_role: role,
          ...(turnstileToken ? { turnstile_token: turnstileToken } : {}),
          ...(coords
            ? { latitude: coords.latitude, longitude: coords.longitude, accuracy_m: coords.accuracy }
            : {}),
        }),
      });
      const data = (await res.json().catch(() => null)) as
        | { notified?: boolean; error?: { message?: string } }
        | null;
      if (!res.ok) {
        setState('error');
        setMessage(data?.error?.message ?? 'Não foi possível tocar agora. Tente novamente.');
        return;
      }
      setState('done');
      setMessage(data?.notified ? 'Toque enviado. Aguarde o morador responder.' : 'Toque registrado.');
    } catch {
      setState('error');
      setMessage('Sem conexão agora. Tente novamente.');
    }
  }

  function onClick() {
    setMessage('');
    if (!navigator.geolocation) {
      void ring();
      return;
    }
    setState('locating');
    navigator.geolocation.getCurrentPosition(
      (pos) => void ring(pos.coords),
      () => void ring(),
      { timeout: 8000, maximumAge: 30000 },
    );
  }

  return (
    <div>
      <button type="button" onClick={onClick} disabled={state === 'locating' || state === 'ringing' || state === 'done'}>
        {state === 'locating'
          ? 'Localizando…'
          : state === 'ringing'
            ? 'Tocando…'
            : state === 'done'
              ? 'Toque enviado'
              : role === 'courier'
                ? 'Tocar como entregador'
                : 'Tocar a campainha'}
      </button>
      {message ? (
        <p className={state === 'error' ? 'error' : 'success'} role="status">
          {message}
        </p>
      ) : null}
      <TurnstileWidget onToken={handleTurnstileToken} />
      <p className="hint">Sem conta e sem mostrar seu telefone. A localização, se permitida, só confirma que você está perto da porta.</p>
    </div>
  );
}
