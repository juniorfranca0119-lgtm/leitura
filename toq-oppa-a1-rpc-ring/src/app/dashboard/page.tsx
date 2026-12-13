import Link from 'next/link';
import { redirect } from 'next/navigation';
import { DOORBELL_LIST_COLUMNS, statusLabel, type Doorbell } from '@/lib/doorbells/validation';
import { supabaseServer } from '@/lib/supabase/server';
import LogoutButton from './LogoutButton';

export const dynamic = 'force-dynamic';

type DoorbellListItem = Omit<Doorbell, 'lat' | 'lng'>;

export default async function DashboardPage() {
  let userEmail: string | null = null;
  let doorbells: DoorbellListItem[] = [];
  let roles = new Map<string, string>();
  let loadError = false;

  try {
    const supabase = await supabaseServer();
    const {
      data: { user },
    } = await supabase.auth.getUser();
    if (!user) redirect('/login?next=/dashboard');
    userEmail = user.email ?? null;

    // RLS restringe às campainhas das quais o usuário é membro.
    const [doorbellRes, memberRes] = await Promise.all([
      supabase.from('doorbells').select(DOORBELL_LIST_COLUMNS).order('created_at'),
      supabase.from('doorbell_members').select('doorbell_id, role').eq('user_id', user.id),
    ]);
    if (doorbellRes.error || memberRes.error) loadError = true;
    doorbells = (doorbellRes.data ?? []) as unknown as DoorbellListItem[];
    roles = new Map(
      (memberRes.data ?? []).map((m) => [m.doorbell_id as string, m.role as string]),
    );
  } catch (err) {
    // redirect() lança por design; qualquer outro erro vira aviso na tela.
    if (err && typeof err === 'object' && 'digest' in err) throw err;
    loadError = true;
  }

  return (
    <>
      <div className="row">
        <h1>Minhas campainhas</h1>
        <LogoutButton />
      </div>
      {userEmail ? <p className="hint">Conectado como {userEmail}</p> : null}
      {loadError ? (
        <p className="error" role="alert">
          Não foi possível carregar suas campainhas agora. Tente recarregar a página.
        </p>
      ) : null}
      <p>
        <Link className="button" href="/dashboard/doorbells/new">
          Nova campainha
        </Link>
      </p>
      {doorbells.length === 0 && !loadError ? (
        <section className="card">
          <p>Você ainda não tem campainhas. Crie a primeira para obter o código da placa.</p>
        </section>
      ) : (
        <div className="grid">
          {doorbells.map((d) => (
            <article className="card" key={d.id}>
              <h2>
                <Link href={`/dashboard/doorbells/${d.id}`}>{d.title}</Link>
              </h2>
              <p>{d.address_line}</p>
              <p>
                <span className="badge">{statusLabel(d.status)}</span>{' '}
                <span className="badge">
                  {roles.get(d.id) === 'owner' ? 'Proprietário' : 'Membro'}
                </span>
              </p>
              <p>
                Código da placa: <code>{d.short_code}</code>
              </p>
            </article>
          ))}
        </div>
      )}
    </>
  );
}
