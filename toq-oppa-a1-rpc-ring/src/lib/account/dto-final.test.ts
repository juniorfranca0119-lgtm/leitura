import { describe, expect, it, vi } from 'vitest';

vi.mock('server-only', () => ({}));
import {
  cancelAccountDeletionPreparation,
  deleteAccount,
  previewAccountDeletion,
  resolveSuccessorDisplayNames,
  toSafeAccountDeletionPlan,
  type AccountDeletionPlan,
  type DeleteAccountDeps,
} from './delete-account';

const USER = 'aaaaaaaa-1111-4111-8111-111111111111';
const SUCCESSOR = 'cccccccc-3333-4333-8333-333333333333';
const DOORBELL = 'dddddddd-4444-4444-8444-444444444444';
const DOORBELL2 = 'eeeeeeee-5555-4555-8555-555555555555';
const UUID_RE = /[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/i;

const plan: AccountDeletionPlan = {
  user_id: USER,
  can_delete: false,
  prepared: true,
  doorbells: [
    {
      doorbell_id: DOORBELL,
      title: 'Casa',
      action: 'promote_and_reassign',
      successor_user_id: SUCCESSOR,
    },
    {
      doorbell_id: DOORBELL2,
      title: DOORBELL2,
      action: 'blocked',
      successor_user_id: null,
    },
  ],
};

function assertSerializedSafe(payload: unknown) {
  const json = JSON.stringify(payload);
  expect(json).not.toContain('doorbell_id');
  expect(json).not.toContain('successor_user_id');
  expect(json).not.toContain('user_id');
  expect(json).not.toContain(DOORBELL);
  expect(json).not.toContain(DOORBELL2);
  expect(json).not.toContain(USER);
  expect(json).not.toContain(SUCCESSOR);
  expect(json).not.toMatch(UUID_RE);
  expect(json).not.toMatch(/@|eyJ|service_role/i);
  return json;
}

function deps(overrides: Partial<DeleteAccountDeps> = {}): DeleteAccountDeps {
  return {
    preview: vi.fn(async () => ({ data: { ...plan, can_delete: true }, error: null })),
    prepare: vi.fn(async () => ({ data: { ...plan, can_delete: true }, error: null })),
    deleteAuthUser: vi.fn(async () => ({ error: null })),
    cancelPreparation: vi.fn(async () => ({ data: true, error: null })),
    successorDisplayNames: vi.fn(async () => new Map([[SUCCESSOR, 'maria@exemplo.com']])),
    sleep: vi.fn(async () => {}),
    ...overrides,
  };
}

describe('DTO final sem doorbell_id (serialização completa)', () => {
  it('preview serializado: só índice local, título, ação, bloqueio, nome neutro e mensagem', async () => {
    const d = deps();
    const result = await previewAccountDeletion(d, USER);
    if (result.status !== 'preview') throw new Error('esperava preview');
    const names = await resolveSuccessorDisplayNames(d, result.plan);
    const payload = { ok: true, plan: toSafeAccountDeletionPlan(result.plan, names) };
    assertSerializedSafe(payload);
    expect(payload.plan.doorbells.map((x) => x.item_index)).toEqual([0, 1]);
    expect(payload.plan.doorbells[0]).toEqual({
      item_index: 0,
      title: 'Casa',
      action: 'promote_and_reassign',
      blocked: false,
      successor_display_name: 'Outro membro da campainha',
      message: 'A propriedade será transferida antes da exclusão da conta.',
    });
    // Título que era o próprio UUID vira rótulo neutro.
    expect(payload.plan.doorbells[1]?.title).toBe('Campainha');
    expect(payload.plan.doorbells[1]?.blocked).toBe(true);
  });

  it('preparação/exclusão serializada sem UUID interno', async () => {
    const d = deps();
    const result = await deleteAccount(d, USER);
    if (result.status !== 'deleted') throw new Error('esperava deleted');
    const names = await resolveSuccessorDisplayNames(d, result.plan);
    assertSerializedSafe({
      ok: true,
      deleted: true,
      plan: toSafeAccountDeletionPlan(result.plan, names),
    });
  });

  it('bloqueio serializado (itens blocked) sem UUID interno', () => {
    const safe = toSafeAccountDeletionPlan(plan, new Map([[SUCCESSOR, '+55 91 98888-7777']]));
    assertSerializedSafe({
      error: { code: 'ACCOUNT_DELETION_BLOCKED', message: 'bloqueado' },
      blocked: safe.doorbells.filter((x) => x.blocked),
    });
    expect(safe.doorbells[0]?.successor_display_name).toBe('Outro membro da campainha');
  });

  it.each([
    'maria@exemplo.com',
    '+55 (91) 98888-7777',
    SUCCESSOR,
    'Nome '.repeat(30),
    '',
  ])('nome inválido %j continua no fallback neutro no JSON final', (bad) => {
    const safe = toSafeAccountDeletionPlan(plan, new Map([[SUCCESSOR, bad]]));
    assertSerializedSafe({ plan: safe });
    expect(safe.doorbells[0]?.successor_display_name).toBe('Outro membro da campainha');
  });

  it('nome válido preservado, ainda sem nenhum UUID', () => {
    const safe = toSafeAccountDeletionPlan(plan, new Map([[SUCCESSOR, 'Maria Clara']]));
    assertSerializedSafe({ plan: safe });
    expect(safe.doorbells[0]?.successor_display_name).toBe('Maria Clara');
  });

  it('cancelamento e erros serializados sem dados internos', async () => {
    const ok = await cancelAccountDeletionPreparation(deps(), USER);
    assertSerializedSafe({ ok: true, cancelled: true, message: ok.message });

    const failing = deps({
      cancelPreparation: vi.fn(async () => ({
        data: null,
        error: {
          code: 'XX000',
          message: `select * from private.x where id='${DOORBELL}'`,
          details: SUCCESSOR,
        },
      })),
    });
    const err = await cancelAccountDeletionPreparation(failing, USER);
    assertSerializedSafe({ error: { code: 'INTERNAL', message: err.message } });
    expect(JSON.stringify(err)).not.toContain('private');
  });

  it('erro de preview/preparação não carrega plano bruto nem UUID', async () => {
    const d = deps({
      preview: vi.fn(async () => ({
        data: null,
        error: { code: 'XX000', message: DOORBELL, details: USER },
      })),
    });
    const result = await previewAccountDeletion(d, USER);
    expect(result).toEqual({ status: 'error', stage: 'preview', retryable: true });
    assertSerializedSafe({
      error: { code: 'INTERNAL', message: 'Não foi possível concluir agora. Tente novamente.' },
      retryable: true,
    });
  });
});
