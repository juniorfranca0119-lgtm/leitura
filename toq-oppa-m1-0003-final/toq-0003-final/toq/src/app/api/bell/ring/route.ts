import { after, NextResponse } from 'next/server';
import { z } from 'zod';
import { evaluateGeofence } from '@/lib/geo';
import { clientIp, hashIp } from '@/lib/ip';
import { notifyDoorbellMembers } from '@/lib/push';
import { check, limiters } from '@/lib/ratelimit';
import { supabaseAdmin } from '@/lib/supabase/admin';
import { hashToken, newSessionToken } from '@/lib/tokens';
import { verifyTurnstile } from '@/lib/turnstile';

export const runtime = 'nodejs';
export const dynamic = 'force-dynamic';

const bodySchema = z
  .object({
    short_code: z
      .string()
      .trim()
      .toLowerCase()
      .regex(/^[a-z0-9]{6,12}$/),
    visitor_role: z.enum(['courier', 'food_delivery', 'visitor', 'service']),
    latitude: z.number().min(-90).max(90).optional(),
    longitude: z.number().min(-180).max(180).optional(),
    accuracy_m: z.number().min(0).max(100_000).optional(),
    turnstile_token: z.string().max(2048).optional(),
  })
  .refine((b) => (b.latitude === undefined) === (b.longitude === undefined), {
    message: 'latitude e longitude devem vir juntas',
  });

const NO_STORE = { 'Cache-Control': 'no-store' };

function fail(
  code: string,
  message: string,
  status: number,
  extraHeaders: Record<string, string> = {},
) {
  return NextResponse.json(
    { error: { code, message } },
    { status, headers: { ...NO_STORE, ...extraHeaders } },
  );
}

function rateLimited(retryAfterSec: number) {
  return fail('RATE_LIMITED', 'Muitas tentativas. Aguarde um instante e toque de novo.', 429, {
    'Retry-After': String(retryAfterSec),
  });
}

export async function POST(req: Request) {
  // 1. Entrada
  let json: unknown;
  try {
    json = await req.json();
  } catch {
    return fail('INVALID_INPUT', 'Requisição inválida.', 400);
  }
  const parsed = bodySchema.safeParse(json);
  if (!parsed.success) return fail('INVALID_INPUT', 'Dados inválidos.', 400);
  const b = parsed.data;

  // 2. Limite por IP (conta toda tentativa, inclusive as bloqueadas)
  const ip = clientIp(req.headers);
  const ipHash = hashIp(ip);
  const ipLimit = await check(limiters.ringPerIp, ipHash);
  if (!ipLimit.ok) return rateLimited(ipLimit.retryAfterSec);

  // 3. Campainha (service role: precisa de lat/lng, que nunca saem daqui)
  const db = supabaseAdmin();
  const { data: bell, error: bellErr } = await db
    .from('doorbells')
    .select('id, title, status, lat, lng, geofence_radius_m, geofence_mode')
    .eq('short_code', b.short_code)
    .maybeSingle();

  if (bellErr) {
    console.error('[ring] erro ao buscar campainha', bellErr.message);
    return fail('INTERNAL', 'Não foi possível tocar agora. Tente novamente.', 500);
  }
  if (!bell) return fail('NOT_FOUND', 'Campainha não encontrada.', 404);

  // 4. Geofence
  // Importante: NÃO devolver a distância ao visitante. Com distâncias exatas
  // dá para triangular as coordenadas privadas da campainha.
  let distanceM: number | null = null;
  let locationVerified = false;

  if (b.latitude !== undefined && b.longitude !== undefined) {
    const decision = evaluateGeofence({
      bell: { lat: bell.lat, lng: bell.lng },
      visitor: { lat: b.latitude, lng: b.longitude },
      radiusM: bell.geofence_radius_m,
      accuracyM: b.accuracy_m ?? null,
    });
    if (!decision.ok) {
      return decision.reason === 'LOW_ACCURACY'
        ? fail('LOW_ACCURACY', 'Sinal de GPS fraco. Vá para um local aberto e tente de novo.', 403)
        : fail('OUT_OF_RANGE', 'Você precisa estar mais perto da porta para tocar.', 403);
    }
    distanceM = decision.distanceM;
    locationVerified = true;
  } else {
    if (bell.geofence_mode === 'strict') {
      return fail('LOCATION_REQUIRED', 'Permita a localização para tocar esta campainha.', 403);
    }
    // Sem localização (modo soft): exige prova de que é humano
    const human = await verifyTurnstile(b.turnstile_token, ip);
    if (!human) return fail('CAPTCHA_REQUIRED', 'Confirme que você não é um robô.', 403);
  }

  // 5. Limites por campainha (só consomem quem passou na validação)
  const bellLimit = await check(limiters.ringPerBell, bell.id);
  if (!bellLimit.ok) return rateLimited(bellLimit.retryAfterSec);
  const cooldown = await check(limiters.ringCooldown, `${bell.id}:${ipHash}`);
  if (!cooldown.ok) {
    return fail('ALREADY_RINGING', 'Você acabou de tocar. Aguarde alguns segundos.', 429, {
      'Retry-After': String(cooldown.retryAfterSec),
    });
  }

  // 6. Registra o toque (só o hash do token vai ao banco)
  const sessionToken = newSessionToken();
  const { data: ring, error: ringErr } = await db
    .from('ring_events')
    .insert({
      doorbell_id: bell.id,
      session_token_hash: hashToken(sessionToken),
      visitor_role: b.visitor_role,
      location_verified: locationVerified,
      distance_m: distanceM,
      ip_hash: ipHash,
    })
    .select('id, expires_at')
    .single();

  if (ringErr || !ring) {
    console.error('[ring] erro ao registrar toque', ringErr?.message);
    return fail('INTERNAL', 'Não foi possível tocar agora. Tente novamente.', 500);
  }

  // 7. Notifica depois de responder (não atrasa o visitante).
  //    Modo silencioso: registra o toque e deixa o visitante mandar mensagem, sem push.
  const notified = bell.status !== 'silent';
  if (notified) {
    after(async () => {
      const result = await notifyDoorbellMembers(bell.id, {
        ringId: ring.id,
        doorbellTitle: bell.title,
        visitorRole: b.visitor_role,
      });
      if (result.status === 'not_configured' || result.status === 'error') {
        console.error('[ring] push não enviado', {
          ringId: ring.id,
          doorbellId: bell.id,
          status: result.status,
          reason: result.reason,
          sent: result.sent,
          failed: result.failed,
        });
      }
    });
  }

  return NextResponse.json(
    {
      ring_id: ring.id,
      session_token: sessionToken,
      expires_at: ring.expires_at,
      notified,
      location_verified: locationVerified,
    },
    { headers: NO_STORE },
  );
}
