import 'server-only';
import webpush from 'web-push';
import { vapidEnv } from './env';
import { supabaseAdmin } from './supabase/admin';

export type RingPushPayload = {
  ringId: string;
  doorbellTitle: string;
  visitorRole: 'courier' | 'food_delivery' | 'visitor' | 'service';
};

/**
 * Estado do envio de Push. `accepted` significa que o serviço aceitou as
 * solicitações, sem afirmar recebimento no dispositivo.
 */
export type PushStatus = 'accepted' | 'partial' | 'no_recipients' | 'not_configured' | 'error';

export type RingPushResult = {
  sent: number;
  failed: number;
  status: PushStatus;
  reason?: string;
};

const ROLE_LABEL: Record<RingPushPayload['visitorRole'], string> = {
  courier: 'Entregador',
  food_delivery: 'Entrega de comida',
  visitor: 'Visita',
  service: 'Prestador de serviço',
};

let configured = false;
let pushDisabled = false;
function configure() {
  if (configured) return;
  try {
    const e = vapidEnv();
    webpush.setVapidDetails(e.VAPID_SUBJECT, e.NEXT_PUBLIC_VAPID_PUBLIC_KEY, e.VAPID_PRIVATE_KEY);
    configured = true;
  } catch (err) {
    // Sem VAPID, o push não pode ser enviado. Em produção isso é falha
    // fechada: registra e lança, para que notifyDoorbellMembers() informe
    // a falha sem derrubar o registro do toque. Em dev, apenas desativa
    // o push com aviso, sem lançar.
    if (process.env.NODE_ENV === 'production') throw err;
    console.error('[push] VAPID não configurado em desenvolvimento: push desativado');
    pushDisabled = true;
    configured = true;
  }
}

/**
 * Envia push a todos os dispositivos de todos os membros da campainha.
 * Remove assinaturas expiradas (404/410). Nunca lança: falha de push
 * não pode derrubar o registro do toque.
 */
export async function notifyDoorbellMembers(
  doorbellId: string,
  p: RingPushPayload,
): Promise<RingPushResult> {
  try {
    try {
      configure();
    } catch {
      // VAPID ausente em produção: configure() lança. Registra de forma
      // explícita e retorna o estado, sem derrubar o registro do toque.
      console.error('[push] VAPID não configurado: push desativado');
      return { sent: 0, failed: 0, status: 'not_configured', reason: 'VAPID_NOT_CONFIGURED' };
    }
    if (pushDisabled) {
      return { sent: 0, failed: 0, status: 'not_configured', reason: 'VAPID_NOT_CONFIGURED' };
    }
    const db = supabaseAdmin();

    const { data: members } = await db
      .from('doorbell_members')
      .select('user_id')
      .eq('doorbell_id', doorbellId);
    const userIds = (members ?? []).map((m) => m.user_id as string);
    if (userIds.length === 0) return { sent: 0, failed: 0, status: 'no_recipients' };

    const { data: subs } = await db
      .from('push_subscriptions')
      .select('id, endpoint, p256dh, auth')
      .in('user_id', userIds);
    if (!subs || subs.length === 0) return { sent: 0, failed: 0, status: 'no_recipients' };

    const payload = JSON.stringify({
      title: 'Alguém está na sua porta',
      body: `${ROLE_LABEL[p.visitorRole]} · ${p.doorbellTitle}`,
      url: `/dashboard/rings/${p.ringId}`,
      tag: `ring-${p.ringId}`,
    });

    const expired: string[] = [];
    let sent = 0;
    let failed = 0;

    await Promise.allSettled(
      subs.map(async (s) => {
        try {
          await webpush.sendNotification(
            { endpoint: s.endpoint, keys: { p256dh: s.p256dh, auth: s.auth } },
            payload,
            { TTL: 60, urgency: 'high' },
          );
          sent += 1;
        } catch (err) {
          failed += 1;
          const status = (err as { statusCode?: number }).statusCode;
          if (status === 404 || status === 410) expired.push(s.id as string);
        }
      }),
    );

    if (expired.length > 0) {
      await db.from('push_subscriptions').delete().in('id', expired);
    }
    if (failed === 0) return { sent, failed, status: 'accepted' };
    if (sent > 0) {
      return { sent, failed, status: 'partial', reason: 'PUSH_PARTIAL_FAILURE' };
    }
    return { sent, failed, status: 'error', reason: 'PUSH_SEND_FAILED' };
  } catch (err) {
    console.error('[push] erro inesperado', err);
    return { sent: 0, failed: 0, status: 'error', reason: 'PUSH_UNEXPECTED_ERROR' };
  }
}
