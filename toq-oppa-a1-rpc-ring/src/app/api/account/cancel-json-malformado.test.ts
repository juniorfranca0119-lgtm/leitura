import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('server-only', () => ({}));

const USER = 'aaaaaaaa-1111-4111-8111-111111111111';
const UUID_RE = /[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/i;

const mocks = vi.hoisted(() => ({
  user: null as { id: string } | null,
  deps: null as unknown,
}));

vi.mock('@/lib/supabase/server', () => ({
  supabaseServer: async () => ({
    auth: { getUser: async () => ({ data: { user: mocks.user } }) },
  }),
}));

vi.mock('@/lib/account/server-deps', () => ({
  accountDeletionDeps: () => mocks.deps,
}));

import { POST as cancelPOST } from './cancel-preparation/route';
import type { DeleteAccountDeps } from '@/lib/account/delete-account';

const INTERNAL_ERROR = {
  code: 'XX000',
  message: `select * from private.account_deletion_preparations where user_id='${USER}' token=eyJhbGciOiJIUzI1NiJ9.segredo`,
  details: 'maria@exemplo.com +55 91 98888-7777',
};

function makeDeps(overrides: Partial<DeleteAccountDeps> = {}): DeleteAccountDeps {
  return {
    preview: vi.fn(async () => ({ data: null, error: null })),
    prepare: vi.fn(async () => ({ data: null, error: null })),
    deleteAuthUser: vi.fn(async () => ({ error: null })),
    cancelPreparation: vi.fn(async () => ({ data: true, error: null })),
    successorDisplayNames: vi.fn(async () => new Map()),
    sleep: vi.fn(async () => {}),
    ...overrides,
  } as DeleteAccountDeps;
}

function rawReq(body: string | null, contentType?: string): Request {
  return new Request('http://localhost/api/account/cancel-preparation', {
    method: 'POST',
    headers: contentType ? { 'content-type': contentType } : undefined,
    body: body ?? undefined,
  });
}

async function assertSafe(res: Response, status: number) {
  expect(res.status).toBe(status);
  const text = await res.text();
  const json = JSON.parse(text) as Record<string, unknown>;
  for (const forbidden of [
    'doorbell_id',
    'successor_user_id',
    'user_id',
    USER,
    'maria@exemplo.com',
    '98888-7777',
    'eyJ',
    'service_role',
    'private.',
    'select *',
  ]) {
    expect(text).not.toContain(forbidden);
  }
  expect(text).not.toMatch(UUID_RE);
  expect(text).not.toMatch(/[^\s@]+@[^\s@]+\.[^\s@]+/);
  return json;
}

function cancelSpy() {
  return (mocks.deps as DeleteAccountDeps).cancelPreparation as ReturnType<typeof vi.fn>;
}

beforeEach(() => {
  mocks.user = { id: USER };
  mocks.deps = makeDeps();
});

describe('cancel-preparation — JSON malformado e corpo da requisição', () => {
  it('JSON malformado: 400 e RPC não chamada', async () => {
    const json = await assertSafe(await cancelPOST(rawReq('{invalido', 'application/json')), 400);
    expect(json.error).toMatchObject({ code: 'INVALID_INPUT' });
    expect(cancelSpy()).not.toHaveBeenCalled();
  });

  it('JSON truncado e lixo após objeto: 400 e RPC não chamada', async () => {
    await assertSafe(await cancelPOST(rawReq('{"a":', 'application/json')), 400);
    await assertSafe(await cancelPOST(rawReq('{}lixo', 'application/json')), 400);
    await assertSafe(await cancelPOST(rawReq('não-json', 'application/json')), 400);
    expect(cancelSpy()).not.toHaveBeenCalled();
  });

  it('corpo vazio (sem bytes): aceito como {}, cancelamento válido', async () => {
    const json = await assertSafe(await cancelPOST(rawReq(null)), 200);
    expect(json.cancelled).toBe(true);
    expect(cancelSpy()).toHaveBeenCalledTimes(1);
    expect(cancelSpy()).toHaveBeenCalledWith(USER);
  });

  it('corpo só com espaços: aceito como vazio', async () => {
    const json = await assertSafe(await cancelPOST(rawReq('   ', 'application/json')), 200);
    expect(json.cancelled).toBe(true);
    expect(cancelSpy()).toHaveBeenCalledTimes(1);
  });

  it('content-type inválido com corpo: 400 e RPC não chamada', async () => {
    await assertSafe(await cancelPOST(rawReq('{}', 'text/plain')), 400);
    await assertSafe(
      await cancelPOST(rawReq('user_id=' + USER, 'application/x-www-form-urlencoded')),
      400,
    );
    expect(cancelSpy()).not.toHaveBeenCalled();
  });

  it('corpo válido {} com charset: cancelamento válido', async () => {
    const json = await assertSafe(
      await cancelPOST(rawReq('{}', 'application/json; charset=utf-8')),
      200,
    );
    expect(json.cancelled).toBe(true);
    expect(String(json.message)).toContain('não desfaz transferências');
    expect(cancelSpy()).toHaveBeenCalledTimes(1);
  });

  it('corpo válido com campos extras: 400 estrito e RPC não chamada', async () => {
    await assertSafe(
      await cancelPOST(rawReq(JSON.stringify({ user_id: USER }), 'application/json')),
      400,
    );
    await assertSafe(await cancelPOST(rawReq('[1,2]', 'application/json')), 400);
    await assertSafe(await cancelPOST(rawReq('null', 'application/json')), 400);
    expect(cancelSpy()).not.toHaveBeenCalled();
  });

  it('cancelamento repetido/idempotente: 200 cancelled false', async () => {
    mocks.deps = makeDeps({
      cancelPreparation: vi.fn(async () => ({ data: false, error: null })),
    });
    const json = await assertSafe(await cancelPOST(rawReq('{}', 'application/json')), 200);
    expect(json.cancelled).toBe(false);
  });

  it('não autenticado: 401 mesmo com JSON malformado, RPC não chamada', async () => {
    mocks.user = null;
    await assertSafe(await cancelPOST(rawReq('{invalido', 'application/json')), 401);
    await assertSafe(await cancelPOST(rawReq('{}', 'application/json')), 401);
    expect(cancelSpy()).not.toHaveBeenCalled();
  });

  it('RPC indisponível: 503 seguro', async () => {
    mocks.deps = makeDeps({
      cancelPreparation: vi.fn(async () => ({
        data: null,
        error: {
          code: 'PGRST202',
          message: `Could not find the function public.toq_cancel_account_deletion_preparation(p_user) for ${USER}`,
        },
      })),
    });
    const json = await assertSafe(await cancelPOST(rawReq('{}', 'application/json')), 503);
    expect(json.error).toMatchObject({ code: 'UNAVAILABLE' });
  });

  it('erro interno: 500 genérico sem mensagem do banco', async () => {
    mocks.deps = makeDeps({
      cancelPreparation: vi.fn(async () => ({ data: null, error: INTERNAL_ERROR })),
    });
    const json = await assertSafe(await cancelPOST(rawReq('{}', 'application/json')), 500);
    expect(json.error).toMatchObject({ code: 'INTERNAL' });
  });
});
