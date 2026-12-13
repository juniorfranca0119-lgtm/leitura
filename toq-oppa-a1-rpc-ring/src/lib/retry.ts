/**
 * Retry limitado apenas para erros transitórios de banco:
 * - 40P01 deadlock_detected
 * - 40001 serialization_failure
 *
 * Nesses dois casos a transação foi abortada e revertida integralmente
 * pelo PostgreSQL, portanto repetir a MESMA operação idempotente não
 * duplica efeito. Erros de autorização (42501), validação/regras de
 * negócio (23514, 23505 etc.), negação de RLS (0 linhas, sem erro) e
 * qualquer outro erro NUNCA são repetidos automaticamente.
 */

export interface DbErrorLike {
  code?: string;
  message?: string;
}

export function isTransientDbError(error: DbErrorLike | null | undefined): boolean {
  return error?.code === '40P01' || error?.code === '40001';
}

export interface RetryOptions {
  /** Total de tentativas, incluindo a primeira. Padrão 3, teto 5. */
  maxAttempts?: number;
  /** Atraso base do backoff exponencial, em ms. Padrão 100. */
  baseDelayMs?: number;
  /** Injetável para testes. */
  sleep?: (ms: number) => Promise<void>;
  /** Injetável para testes; deve devolver [0, 1). */
  random?: () => number;
}

export interface RetryOutcome<T> {
  result: T;
  attempts: number;
  /** true quando a última tentativa ainda falhou com erro transitório. */
  exhaustedTransient: boolean;
}

const HARD_MAX_ATTEMPTS = 5;

export async function withTransientRetry<T extends { error: DbErrorLike | null }>(
  operation: (attempt: number) => PromiseLike<T>,
  options: RetryOptions = {},
): Promise<RetryOutcome<T>> {
  const maxAttempts = Math.min(
    Math.max(1, Math.floor(options.maxAttempts ?? 3)),
    HARD_MAX_ATTEMPTS,
  );
  const baseDelayMs = options.baseDelayMs ?? 100;
  const sleep =
    options.sleep ?? ((ms: number) => new Promise<void>((r) => setTimeout(r, ms)));
  const random = options.random ?? Math.random;

  let result = await operation(1);
  let attempt = 1;
  while (attempt < maxAttempts && isTransientDbError(result.error)) {
    // Backoff exponencial curto com jitter: base * 2^(n-1) + jitter até base.
    const delay = baseDelayMs * 2 ** (attempt - 1) + Math.floor(random() * baseDelayMs);
    await sleep(delay);
    attempt += 1;
    result = await operation(attempt);
  }
  return {
    result,
    attempts: attempt,
    exhaustedTransient: isTransientDbError(result.error),
  };
}
