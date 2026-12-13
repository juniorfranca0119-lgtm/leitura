/**
 * Aceita somente caminhos internos relativos como destino pós-login.
 * Bloqueia URLs absolutas, protocol-relative (//host) e barras invertidas,
 * evitando open redirect no callback de autenticação.
 */
export function safeNextPath(next: string | null | undefined, fallback = '/dashboard'): string {
  if (!next) return fallback;
  if (!next.startsWith('/') || next.startsWith('//') || next.includes('\\')) return fallback;
  if (/[\u0000-\u001f\u007f]/.test(next)) return fallback;
  return next;
}
