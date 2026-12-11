import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('server-only', () => ({}));

const USER = 'aaaaaaaa-1111-4111-8111-111111111111';
const SUCCESSOR = 'cccccccc-3333-4333-8333-333333333333';
const DOORBELL = 'dddddddd-4444-4444-8444-444444444444';
const DOORBELL2 = 'eeeeeeee-5555-4555-8555-555555555555';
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

import { POST as deletePOST } from './delete/route';
import { POST as cancelPOST } from './cancel-preparation/route';
import type { AccountDeletionPlan, DeleteAccountDeps } from '@/lib/account/delete-account';

const planOk: AccountDeletionPlan = {
  user_id: USER,
  can_delete: true,
  prepared: true,
  doorbells: [
    {
      doorbell_id: DOORBELL,
      // Telefone fixo de 8 dígitos no título: deve ser neutralizado.
      title: 'Casa 3232-1234',
      action: 'promote_and_reassign',
      successor_user_id: SUCCESSOR,
    },
    {
      doorbell_id: DOORBELL2,
      title: 'Portão',
      action: 'none',
      successor_user_id: null,
    },
  ],
};

const planBlocked: AccountDeletionPlan = {
  user_id: USER,
  can_delete: false,
  doorbells: [
    {
      doorbell_id: DOORBELL,
      title: 'Ligar (91) 98888-7777',
      action: 'blocked',
      successor_user_id: null,
    },
  ],
};

const INTERNAL_ERROR = {
  code: 'XX000',
  message: `select * from private.account_deletion_preparations where user_id='${USER}' token=eyJhbGciOiJIUzI1NiJ9.segredo`,
  details: `doorbell ${DOORBELL} successor ${SUCCESSOR} maria@exemplo.com +55 91 98888-7777`,
};

function makeDeps(overrides: Partial<DeleteAccountDeps> = {}): DeleteAccountDeps {
  return {
    preview: vi.fn(async () => ({ data: planOk, error: null })),
    prepare: vi.fn(async () => ({ data: planOk, error: null })),
    deleteAuthUser: vi.fn(async () => ({ error: null })),
    cancelPreparation: vi.fn(async () => ({ data: true, error: null })),
    // Nome do sucessor é um e-mail: deve virar fallback neutro.
    successorDisplayNames: vi.fn(async () => new Map([[SUCCESSOR, 'maria@exemplo.com']])),
    sleep: vi.fn(async () => {}),
    ...overrides,
  };
}

function req(body: unknown): Request {
  return new Request('http://localhost/api/account/delete', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify(body),
  });
}

/** Inspeciona status + JSON efetivamente retornado pelo handler. */
async function assertResponseSafe(res: Response, expectedStatus: number) {
  expect(res.status).toBe(expectedStatus);
  const text = await res.text();
  const json = JSON.parse(text) as Record<string, unknown>;
  for (const forbidden of [
    'doorbell_id',
    'successor_user_id',
    'user_id',
    USER,
    SUCCESSOR,
    DOORBELL,
    DOORBELL2,
    'maria@exemplo.com',
    '3232-1234',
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

beforeEach(() => {
  mocks.user = { id: USER };
  mocks.deps = makeDeps();
});

describe('handlers HTTP reais — POST /api/account/delete', () => {
  it('preview: 200 com DTO seguro, título-telefone neutralizado e nome neutro', async () => {
    const json = await assertResponseSafe(await deletePOST(req({ action: 'preview' })), 200);
    const plan = json.plan as { doorbells: Record<string, unknown>[] };
    expect(plan.doorbells[0]).toMatchObject({
      item_index: 0,
      title: 'Campainha',
      successor_display_name: 'Outro membro da campainha',
    });
    expect(plan.doorbells[1]).toMatchObject({ item_index: 1, title: 'Portão' });
  });

  it('exclusão/preparação bem-sucedida: 200 deleted sem dados internos', async () => {
    const json = await assertResponseSafe(
      await deletePOST(req({ action: 'delete', confirm: true })),
      200,
    );
    expect(json.deleted).toBe(true);
  });

  it('bloqueio: 409 com itens blocked sanitizados', async () => {
    mocks.deps = makeDeps({
      preview: vi.fn(async () => ({ data: planBlocked, error: null })),
    });
    const json = await assertResponseSafe(await deletePOST(req({ action: 'preview' })), 409);
    const blocked = json.blocked as Record<string, unknown>[];
    expect(blocked).toHaveLength(1);
    expect(blocked[0]).toMatchObject({ title: 'Campainha', blocked: true });
  });

  it('erro interno de preview: 500 genérico, sem mensagem do banco', async () => {
    mocks.deps = makeDeps({
      preview: vi.fn(async () => ({ data: null, error: INTERNAL_ERROR })),
    });
    const json = await assertResponseSafe(await deletePOST(req({ action: 'preview' })), 500);
    expect(json.error).toMatchObject({ code: 'INTERNAL' });
  });

  it('falha da Auth Admin API após prepare: 502 sem dados internos', async () => {
    mocks.deps = makeDeps({
      deleteAuthUser: vi.fn(async () => ({ error: INTERNAL_ERROR })),
    });
    const json = await assertResponseSafe(
      await deletePOST(req({ action: 'delete', confirm: true })),
      502,
    );
    expect(json.error).toMatchObject({ code: 'ACCOUNT_NOT_DELETED' });
    expect(json.retryable).toBe(true);
  });

  it('não autenticado: 401', async () => {
    mocks.user = null;
    await assertResponseSafe(await deletePOST(req({ action: 'preview' })), 401);
  });

  it('entrada inválida: 400, inclusive user_id enviado pelo navegador', async () => {
    await assertResponseSafe(await deletePOST(req({ action: 'preview', user_id: USER })), 400);
    await assertResponseSafe(await deletePOST(req({ action: 'delete' })), 400);
    await assertResponseSafe(
      await deletePOST(
        new Request('http://localhost/api/account/delete', {
          method: 'POST',
          body: 'não-json',
        }),
      ),
      400,
    );
  });
});

describe('handlers HTTP reais — POST /api/account/cancel-preparation', () => {
  it('cancelamento: 200 explicando que não desfaz transferências', async () => {
    const json = await assertResponseSafe(await cancelPOST(req({})), 200);
    expect(json.cancelled).toBe(true);
    expect(String(json.message)).toContain('não desfaz transferências');
  });

  it('cancelamento repetido/inexistente: 200 idempotente', async () => {
    mocks.deps = makeDeps({
      cancelPreparation: vi.fn(async () => ({ data: false, error: null })),
    });
    const json = await assertResponseSafe(await cancelPOST(req({})), 200);
    expect(json.cancelled).toBe(false);
  });

  it('RPC indisponível (0003 não aplicada): 503 seguro', async () => {
    mocks.deps = makeDeps({
      cancelPreparation: vi.fn(async () => ({
        data: null,
        error: {
          code: 'PGRST202',
          message: `Could not find the function public.toq_cancel_account_deletion_preparation(p_user) for ${USER}`,
        },
      })),
    });
    const json = await assertResponseSafe(await cancelPOST(req({})), 503);
    expect(json.error).toMatchObject({ code: 'UNAVAILABLE' });
  });

  it('erro interno: 500 genérico sem mensagem do banco', async () => {
    mocks.deps = makeDeps({
      cancelPreparation: vi.fn(async () => ({ data: null, error: INTERNAL_ERROR })),
    });
    await assertResponseSafe(await cancelPOST(req({})), 500);
  });

  it('não autenticado: 401; corpo com user_id: 400', async () => {
    mocks.user = null;
    await assertResponseSafe(await cancelPOST(req({})), 401);
    mocks.user = { id: USER };
    await assertResponseSafe(await cancelPOST(req({ user_id: USER })), 400);
  });
});
