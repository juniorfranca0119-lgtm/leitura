import { normalizeShortCode } from '@/lib/home-options';
import {
  parsePublicRole,
  toPublicDoorbellView,
  type PublicDoorbellRow,
} from '@/lib/public-doorbell';
import { supabaseAdmin } from '@/lib/supabase/admin';
import RingButton from './RingButton';

export const dynamic = 'force-dynamic';

export default async function PublicDoorbellPage({
  params,
  searchParams,
}: {
  params: Promise<{ code: string }>;
  searchParams: Promise<{ role?: string | string[] }>;
}) {
  const { code: rawCode } = await params;
  const code = normalizeShortCode(rawCode);
  const role = parsePublicRole((await searchParams).role);

  let view = null;
  if (/^[a-z0-9]{8}$/.test(code)) {
    const { data, error } = await supabaseAdmin().rpc('get_public_doorbell', { p_code: code });
    const row = !error && Array.isArray(data) ? (data[0] as PublicDoorbellRow | undefined) : undefined;
    view = row ? toPublicDoorbellView(row) : null;
  }

  if (!view) {
    return (
      <section className="card">
        <h1>Campainha não encontrada</h1>
        <p>Confira o código do QR Code e tente novamente.</p>
      </section>
    );
  }

  return (
    <section className="card">
      <p>
        <span className="badge">{role === 'courier' ? 'Entregador' : 'Visitante'}</span>
      </p>
      <h1>{view.title}</h1>
      <p>{view.addressLine}</p>
      {view.referenceNote ? <p className="hint">{view.referenceNote}</p> : null}
      {view.quickInstruction ? <p>{view.quickInstruction}</p> : null}
      {view.silent ? <p className="hint">Modo silencioso: seu toque será registrado sem alerta sonoro.</p> : null}
      {view.strictGeofence ? (
        <p className="hint">Esta campainha pede localização para confirmar que você está perto da porta.</p>
      ) : null}
      <RingButton code={code} role={role} />
    </section>
  );
}
