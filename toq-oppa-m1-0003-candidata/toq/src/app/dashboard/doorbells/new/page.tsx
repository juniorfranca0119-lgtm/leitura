'use client';

import Link from 'next/link';
import { useRouter } from 'next/navigation';
import { useRef, useState } from 'react';
import { createDoorbell, loadDoorbell, type DoorbellInsertClient } from '@/lib/doorbells/create';
import { supabaseBrowser } from '@/lib/supabase/client';
import DoorbellForm, { emptyFormState, type DoorbellFormState } from '../DoorbellForm';

export default function NewDoorbellPage() {
  const router = useRouter();
  const [state, setState] = useState<DoorbellFormState>(emptyFormState());
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notLoadedId, setNotLoadedId] = useState<string | null>(null);
  // F1: UUID gerado uma única vez por submissão e reutilizado em retries.
  const submissionId = useRef<string | null>(null);

  async function submit(event: React.FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const supabase = supabaseBrowser();
      const {
        data: { user },
      } = await supabase.auth.getUser();
      if (!user) {
        router.push('/login?next=/dashboard/doorbells/new');
        return;
      }
      submissionId.current ??= crypto.randomUUID();
      const result = await createDoorbell(supabase as unknown as DoorbellInsertClient, {
        id: submissionId.current,
        ownerId: user.id,
        input: {
          title: state.title,
          address_line: state.address_line,
          reference_note: state.reference_note,
          quick_instruction: state.quick_instruction,
          status: state.status as 'active' | 'silent' | 'delivery_mode',
          lat: state.lat,
          lng: state.lng,
          geofence_radius_m: state.geofence_radius_m,
          geofence_mode: state.geofence_mode as 'soft' | 'strict',
        },
      });
      if (result.status === 'created') {
        router.push(`/dashboard/doorbells/${result.doorbell.id}`);
        router.refresh();
      } else if (result.status === 'created_not_loaded') {
        setNotLoadedId(result.id);
        setError(result.message);
      } else {
        setError(result.message);
      }
    } catch {
      setError('Não foi possível criar a campainha. Verifique a conexão e tente novamente.');
    } finally {
      setBusy(false);
    }
  }

  async function retryLoad() {
    if (!notLoadedId) return;
    setBusy(true);
    try {
      const doorbell = await loadDoorbell(
        supabaseBrowser() as unknown as DoorbellInsertClient,
        notLoadedId,
      );
      if (doorbell) {
        router.push(`/dashboard/doorbells/${doorbell.id}`);
        router.refresh();
      } else {
        setError('A campainha foi criada, mas ainda não foi possível carregá-la. Veja a lista.');
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="card">
      <h1>Nova campainha</h1>
      <form onSubmit={submit}>
        <DoorbellForm state={state} onChange={setState} submitLabel="Criar campainha" busy={busy} />
      </form>
      {error ? (
        <p className="error" role="alert">
          {error}
        </p>
      ) : null}
      {notLoadedId ? (
        <p>
          <button type="button" className="secondary" onClick={retryLoad} disabled={busy}>
            Tentar carregar novamente
          </button>{' '}
          <Link href="/dashboard">Voltar à lista</Link>
        </p>
      ) : null}
    </section>
  );
}
