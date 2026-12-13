import 'server-only';
import { createHash } from 'node:crypto';
import { ipSaltEnv } from './env';

/** IP do cliente a partir dos cabeçalhos do proxy (Vercel preenche x-real-ip). */
export function clientIp(headers: Headers): string {
  const real = headers.get('x-real-ip');
  if (real) return real.trim();
  const fwd = headers.get('x-forwarded-for');
  if (fwd) return fwd.split(',')[0]?.trim() || 'unknown';
  return 'unknown';
}

/** Hash com salt: serve para rate limit e auditoria sem guardar o IP. */
export function hashIp(ip: string): string {
  return createHash('sha256').update(`${ip}:${ipSaltEnv().IP_HASH_SALT}`).digest('hex');
}
