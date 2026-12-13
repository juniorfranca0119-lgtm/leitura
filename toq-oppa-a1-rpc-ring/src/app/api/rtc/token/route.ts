import { AccessToken } from 'livekit-server-sdk';
import { NextResponse } from 'next/server';
import { z } from 'zod';
import { livekitEnv } from '@/lib/env';
import { check, limiters } from '@/lib/ratelimit';
import { supabaseAdmin } from '@/lib/supabase/admin';
import { supabaseServer } from '@/lib/supabase/server';
import { verifySessionToken } from '@/lib/tokens';

export const runtime = 'nodejs';
export const dynamic = 'force-dynamic';

const bodySchema = z.object({
  ring_id: z.string().uuid(),
  // Visitante envia o session_token; morador usa o cookie de sessão.
  session_token: z.string().max(200).optional(),
});

/** Validade do token para ENTRAR na sala (não é a duração da chamada). */
const JOIN_TTL_SECONDS = 600;

const fail = (code: string, message: string, status: number, headers?: Record<string, string>) =>
  NextResponse.json({ error: { code, message } }, { status, headers });

export async function POST(req: Request) {
  const parsed = bodySchema.safeParse(await req.json().catch(() => null));
  if (!parsed.success) return fail('INVALID_INPUT', 'Dados inválidos.', 400);
  const { ring_id, session_token } = parsed.data;

  const db = supabaseAdmin();
  const { data: ring } = await db
    .from('ring_events')
    .select('id, doorbell_id, session_token_hash, status, expires_at')
    .eq('id', ring_id)
    .maybeSingle();

  // Mesma resposta para inexistente e para token errado: não confirma que o toque existe.
  if (!ring) return fail('NOT_FOUND', 'Atendimento não encontrado.', 404);

  if (new Date(ring.expires_at).getTime() <= Date.now()) {
    return fail('SESSION_EXPIRED', 'Este atendimento expirou.', 410);
  }
  if (ring.status !== 'ringing' && ring.status !== 'answered') {
    return fail('SESSION_CLOSED', 'Este atendimento já foi encerrado.', 409);
  }

  // Quem está pedindo?
  let identity: string;
  let who: 'visitor' | 'resident';

  if (session_token) {
    if (!verifySessionToken(session_token, ring.session_token_hash)) {
      return fail('NOT_FOUND', 'Atendimento não encontrado.', 404);
    }
    who = 'visitor';
    identity = `visitor-${ring.id}`;
  } else {
    const supabase = await supabaseServer();
    const {
      data: { user },
    } = await supabase.auth.getUser();
    if (!user) return fail('UNAUTHORIZED', 'Entre na sua conta para continuar.', 401);

    const { data: membership } = await db
      .from('doorbell_members')
      .select('user_id')
      .eq('doorbell_id', ring.doorbell_id)
      .eq('user_id', user.id)
      .maybeSingle();
    if (!membership) return fail('NOT_FOUND', 'Atendimento não encontrado.', 404);

    who = 'resident';
    identity = `resident-${user.id}`;
  }

  const limit = await check(limiters.rtcPerSession, `${ring.id}:${who}`);
  if (!limit.ok) {
    return fail('RATE_LIMITED', 'Muitas tentativas de chamada.', 429, {
      'Retry-After': String(limit.retryAfterSec),
    });
  }

  // LiveKit é validado somente aqui, na geração efetiva do token.
  // Toque inexistente/expirado, sessão inválida e rate limit já foram
  // resolvidos acima sem exigir LiveKit.
  const e = livekitEnv();
  const room = `ring-${ring.id}`;

  const at = new AccessToken(e.LIVEKIT_API_KEY, e.LIVEKIT_API_SECRET, {
    identity,
    ttl: JOIN_TTL_SECONDS,
  });
  // TODO (M5): restringir a áudio com canPublishSources: [TrackSource.MICROPHONE]
  // (enum vem de @livekit/protocol) e encerrar a sala aos 120 s no servidor
  // (RoomServiceClient.deleteRoom disparado por mensagem atrasada, ex.: Upstash QStash).
  at.addGrant({
    roomJoin: true,
    room,
    canPublish: true,
    canSubscribe: true,
    canPublishData: false,
  });

  return NextResponse.json(
    {
      url: e.NEXT_PUBLIC_LIVEKIT_URL,
      token: await at.toJwt(),
      room,
      expires_in: JOIN_TTL_SECONDS,
    },
    { headers: { 'Cache-Control': 'no-store' } },
  );
}
