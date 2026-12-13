import Link from 'next/link';
import { notFound, redirect } from 'next/navigation';
import type { DoorbellMember } from '@/lib/doorbells/members';
import { facadeSignedUrl, type SignedUrlClient } from '@/lib/doorbells/photo';
import {
  DOORBELL_DETAIL_COLUMNS,
  statusLabel,
  type Doorbell,
} from '@/lib/doorbells/validation';
import { supabaseServer } from '@/lib/supabase/server';
import LogoutButton from '../../LogoutButton';
import DoorbellManager from './DoorbellManager';

export const dynamic = 'force-dynamic';

export default async function DoorbellPage({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;

  let doorbell: Doorbell | null = null;
  let members: DoorbellMember[] = [];
  let currentUserId = '';
  let photoUrl: string | null = null;

  try {
    const supabase = await supabaseServer();
    const {
      data: { user },
    } = await supabase.auth.getUser();
    if (!user) redirect(`/login?next=/dashboard/doorbells/${id}`);
    currentUserId = user.id;

    // RLS: quem não é membro (ou foi removido) recebe 0 linhas.
    const { data } = await supabase
      .from('doorbells')
      .select(DOORBELL_DETAIL_COLUMNS)
      .eq('id', id)
      .maybeSingle();
    doorbell = data as unknown as Doorbell | null;
    if (!doorbell) notFound();

    const { data: memberRows } = await supabase
      .from('doorbell_members')
      .select('doorbell_id, user_id, role, created_at')
      .eq('doorbell_id', id)
      .order('created_at');
    members = (memberRows ?? []) as DoorbellMember[];

    // URL assinada gerada no servidor, com a sessão do membro (RLS).
    photoUrl = await facadeSignedUrl(supabase as unknown as SignedUrlClient, {
      doorbellId: doorbell.id,
      path: doorbell.facade_photo_path,
    });
  } catch (err) {
    if (err && typeof err === 'object' && 'digest' in err) throw err;
    notFound();
  }

  if (!doorbell) notFound();

  return (
    <>
      <div className="row">
        <h1>{doorbell.title}</h1>
        <LogoutButton />
      </div>
      <p>
        <Link href="/dashboard">← Minhas campainhas</Link>
      </p>
      <p>
        <span className="badge">{statusLabel(doorbell.status)}</span> Código da placa:{' '}
        <code>{doorbell.short_code}</code>
      </p>
      <DoorbellManager
        doorbell={doorbell}
        members={members}
        currentUserId={currentUserId}
        photoUrl={photoUrl}
      />
    </>
  );
}
