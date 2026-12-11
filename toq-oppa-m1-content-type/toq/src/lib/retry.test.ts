import { describe, expect, it, vi } from 'vitest';
import { isTransientDbError, withTransientRetry } from './retry';

const noSleep = vi.fn(async () => undefined);
const zeroRandom = () => 0;

describe('withTransientRetry', () => {
  it('sucesso na primeira tentativa, sem espera', async () => {
    const op = vi.fn(async () => ({ error: null, count: 1 }));
    const out = await withTransientRetry(op, { sleep: noSleep, random: zeroRandom });
    expect(out.attempts).toBe(1);
    expect(out.exhaustedTransient).toBe(false);
    expect(op).toHaveBeenCalledTimes(1);
  });

  it('deadlock 40P01 seguido de sucesso', async () => {
    let calls = 0;
    const op = vi.fn(async () => {
      calls += 1;
      return calls < 3
        ? { error: { code: '40P01', message: 'deadlock' }, count: null }
        : { error: null, count: 1 };
    });
    const out = await withTransientRetry(op, { sleep: noSleep, random: zeroRandom });
    expect(out.attempts).toBe(3);
    expect(out.result.count).toBe(1);
  });

  it('serialization failure 40001 seguido de sucesso', async () => {
    let calls = 0;
    const op = vi.fn(async () => {
      calls += 1;
      return calls === 1
        ? { error: { code: '40001', message: 'serialization' }, count: null }
        : { error: null, count: 1 };
    });
    const out = await withTransientRetry(op, { sleep: noSleep, random: zeroRandom });
    expect(out.attempts).toBe(2);
    expect(out.result.error).toBeNull();
  });

  it('esgotamento: para no máximo e sinaliza transitório', async () => {
    const op = vi.fn(async () => ({ error: { code: '40P01' }, count: null }));
    const out = await withTransientRetry(op, {
      maxAttempts: 3,
      sleep: noSleep,
      random: zeroRandom,
    });
    expect(out.attempts).toBe(3);
    expect(op).toHaveBeenCalledTimes(3);
    expect(out.exhaustedTransient).toBe(true);
  });

  it('teto rígido de tentativas mesmo se pedirem mais', async () => {
    const op = vi.fn(async () => ({ error: { code: '40P01' }, count: null }));
    const out = await withTransientRetry(op, {
      maxAttempts: 99,
      sleep: noSleep,
      random: zeroRandom,
    });
    expect(out.attempts).toBe(5);
  });

  it('erro de autorização 42501 sem retry', async () => {
    const op = vi.fn(async () => ({ error: { code: '42501' }, count: null }));
    const out = await withTransientRetry(op, { sleep: noSleep, random: zeroRandom });
    expect(out.attempts).toBe(1);
    expect(out.exhaustedTransient).toBe(false);
  });

  it('erro de validação/regra 23514 sem retry', async () => {
    const op = vi.fn(async () => ({ error: { code: '23514' }, count: null }));
    const out = await withTransientRetry(op, { sleep: noSleep, random: zeroRandom });
    expect(out.attempts).toBe(1);
  });

  it('backoff exponencial com jitter injetável', async () => {
    const delays: number[] = [];
    const op = vi.fn(async () => ({ error: { code: '40P01' }, count: null }));
    await withTransientRetry(op, {
      maxAttempts: 3,
      baseDelayMs: 100,
      sleep: async (ms) => {
        delays.push(ms);
      },
      random: () => 0.5,
    });
    expect(delays).toEqual([150, 250]);
  });

  it('isTransientDbError só aceita 40P01/40001', () => {
    expect(isTransientDbError({ code: '40P01' })).toBe(true);
    expect(isTransientDbError({ code: '40001' })).toBe(true);
    expect(isTransientDbError({ code: '42501' })).toBe(false);
    expect(isTransientDbError(null)).toBe(false);
    expect(isTransientDbError(undefined)).toBe(false);
  });
});
