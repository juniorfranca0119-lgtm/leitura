import 'server-only';
import { Ratelimit } from '@upstash/ratelimit';
import { Redis } from '@upstash/redis';

type Window = Parameters<typeof Ratelimit.slidingWindow>[1];

const redis =
  process.env.UPSTASH_REDIS_REST_URL && process.env.UPSTASH_REDIS_REST_TOKEN
    ? Redis.fromEnv()
    : null;

function make(prefix: string, limit: number, window: Window): Ratelimit | null {
  if (!redis) return null;
  return new Ratelimit({
    redis,
    limiter: Ratelimit.slidingWindow(limit, window),
    prefix: `toq:${prefix}`,
    analytics: false,
  });
}

export const limiters = {
  ringPerIp: make('ring:ip', 10, '1 m'),
  ringPerBell: make('ring:bell', 8, '1 m'),
  ringCooldown: make('ring:cooldown', 1, '15 s'),
  messagePerSession: make('msg:session', 30, '10 m'),
  rtcPerSession: make('rtc:session', 5, '10 m'),
} as const;

export type LimitResult = { ok: true } | { ok: false; retryAfterSec: number };

/**
 * Verifica um limite. Em produção, sem Redis configurado, FALHA FECHADO
 * (nega), porque campainha pública sem rate limit vira alvo de spam.
 * Em desenvolvimento, sem Redis, libera.
 */
export async function check(limiter: Ratelimit | null, key: string): Promise<LimitResult> {
  if (!limiter) {
    if (process.env.NODE_ENV === 'production') {
      console.error('[ratelimit] Redis não configurado em produção: negando requisição');
      return { ok: false, retryAfterSec: 30 };
    }
    return { ok: true };
  }
  const res = await limiter.limit(key);
  if (res.success) return { ok: true };
  return { ok: false, retryAfterSec: Math.max(1, Math.ceil((res.reset - Date.now()) / 1000)) };
}
