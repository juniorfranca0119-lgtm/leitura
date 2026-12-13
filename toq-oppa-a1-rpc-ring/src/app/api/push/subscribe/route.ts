import { NextResponse } from 'next/server';
import { z } from 'zod';
import { supabaseAdmin } from '@/lib/supabase/admin';
import { supabaseServer } from '@/lib/supabase/server';

export const runtime = 'nodejs';
export const dynamic = 'force-dynamic';

const subscribeSchema = z.object({
  endpoint: z
    .string()
    .url()
    .max(2048)
    .refine((u) => u.startsWith('https://'), 'endpoint precisa ser https'),
  keys: z.object({
    p256dh: z.string().min(1).max(256),
    auth: z.string().min(1).max(64),
  }),
  user_agent: z.string().max(300).optional(),
});

const unsubscribeSchema = z.object({ endpoint: z.string().url().max(2048) });

const unauthorized = () =>
  NextResponse.json(
    { error: { code: 'UNAUTHORIZED', message: 'Entre na sua conta para continuar.' } },
    { status: 401 },
  );

const invalid = () =>
  NextResponse.json(
    { error: { code: 'INVALID_INPUT', message: 'Dados inválidos.' } },
    { status: 400 },
  );

/** Registra (ou atualiza) o dispositivo do morador autenticado. */
export async function POST(req: Request) {
  const supabase = await supabaseServer();
  const {
    data: { user },
  } = await supabase.auth.getUser();
  if (!user) return unauthorized();

  const parsed = subscribeSchema.safeParse(await req.json().catch(() => null));
  if (!parsed.success) return invalid();
  const { endpoint, keys, user_agent } = parsed.data;

  // Service role porque `endpoint` é único entre usuários: se o aparelho trocou
  // de dono, a assinatura passa para o usuário autenticado agora.
  const { error } = await supabaseAdmin()
    .from('push_subscriptions')
    .upsert(
      {
        user_id: user.id,
        endpoint,
        p256dh: keys.p256dh,
        auth: keys.auth,
        user_agent: user_agent ?? null,
        failed_count: 0,
        last_seen_at: new Date().toISOString(),
      },
      { onConflict: 'endpoint' },
    );

  if (error) {
    console.error('[push/subscribe]', error.message);
    return NextResponse.json(
      { error: { code: 'INTERNAL', message: 'Não foi possível ativar as notificações.' } },
      { status: 500 },
    );
  }
  return NextResponse.json({ ok: true });
}

/** Remove o dispositivo (usuário desativou notificações). */
export async function DELETE(req: Request) {
  const supabase = await supabaseServer();
  const {
    data: { user },
  } = await supabase.auth.getUser();
  if (!user) return unauthorized();

  const parsed = unsubscribeSchema.safeParse(await req.json().catch(() => null));
  if (!parsed.success) return invalid();

  // RLS: o usuário só apaga a própria assinatura
  const { error } = await supabase
    .from('push_subscriptions')
    .delete()
    .eq('endpoint', parsed.data.endpoint);

  if (error) {
    return NextResponse.json(
      { error: { code: 'INTERNAL', message: 'Não foi possível desativar.' } },
      { status: 500 },
    );
  }
  return NextResponse.json({ ok: true });
}
