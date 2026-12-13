import 'server-only';
import { createHash, randomBytes, timingSafeEqual } from 'node:crypto';

/** Token de sessão do visitante: 256 bits, URL-safe. Só o hash vai ao banco. */
export function newSessionToken(): string {
  return randomBytes(32).toString('base64url');
}

export function hashToken(token: string): string {
  return createHash('sha256').update(token).digest('hex');
}

/** Compara o token recebido com o hash salvo, em tempo constante. */
export function verifySessionToken(token: string | null | undefined, storedHash: string): boolean {
  if (!token || token.length > 200) return false;
  const a = Buffer.from(hashToken(token), 'hex');
  const b = Buffer.from(storedHash, 'hex');
  return a.length === b.length && timingSafeEqual(a, b);
}
