import { describe, expect, it, vi } from 'vitest';

vi.mock('server-only', () => ({}));
import {
  cancelAccountDeletionPreparation,
  toSafeAccountDeletionPlan,
  type AccountDeletionPlan,
  type DeleteAccountDeps,
} from './delete-account';

const USER = 'aaaaaaaa-0000-0000-0000-000000000001';
const SUCCESSOR = 'cccccccc-0000-0000-0000-000000000003';
const DOORBELL = 'dddddddd-0000-0000-0000-000000000004';

const plan: AccountDeletionPlan = {
  user_id: USER,
  can_delete: true,
  prepared: true,
  doorbells: [
    {
      doorbell_id: DOORBELL,
      title: 'Casa',
      action: 'promote_and_reassign',
      successor_user_id: SUCCESSOR,
    },
    {
      doorbell_id: 'eeeeeeee-0000-0000-0000-000000000005',
      title: 'Sítio',
      action: 'blocked',
      successor_user_id: null,
    },
  ],
};

function assertNoPrivateData(json: string) {
  expect(json).not.toContain(SUCCESSOR);
  expect(json).not.toContain(USER);
  expect(json).not.toContain('successor_user_id');
  expect(json).not.toContain('user_id');
  expect(json).not.toMatch(/@|telefone|phone|token|service_role|eyJ/i);
}

describe('DTO seguro da exclusão de conta (privacidade)', () => {
  it('prévia/preparação: JSON completo sem UUID de sucessor nem dados privados', () => {
    const safe = toSafeAccountDeletionPlan(plan, new Map([[SUCCESSOR, 'Maria']]));
    const json = JSON.stringify({ ok: true, plan: safe });
    assertNoPrivateData(json);
    expect(safe.doorbells[0]?.successor_display_name).toBe('Maria');
    expect(safe.doorbells[0]?.title).toBe('Casa');
    expect(safe.doorbells[1]?.blocked).toBe(true);
    expect(safe.doorbells[1]?.successor_display_name).toBeNull();
  });

  it('sem nome de exibição usa identificação neutra, nunca UUID', () => {
    const safe = toSafeAccountDeletionPlan(plan);
    expect(safe.doorbells[0]?.successor_display_name).toBe('Outro membro da campainha');
    assertNoPrivateData(JSON.stringify(safe));
  });

  it('nome vazio/espaços também vira identificação neutra', () => {
    const safe = toSafeAccountDeletionPlan(plan, new Map([[SUCCESSOR, '   ']]));
    expect(safe.doorbells[0]?.successor_display_name).toBe('Outro membro da campainha');
  });
});

function deps(overrides: Partial<DeleteAccountDeps> = {}): DeleteAccountDeps {
  return {
    preview: vi.fn(async () => ({ data: plan, error: null })),
    prepare: vi.fn(async () => ({ data: plan, error: null })),
    deleteAuthUser: vi.fn(async () => ({ error: null })),
    cancelPreparation: vi.fn(async () => ({ data: true, error: null })),
    ...overrides,
  };
}

describe('cancelamento de preparação', () => {
  it('cancela preparação existente e explica que não desfaz transferência', async () => {
    const d = deps();
    const result = await cancelAccountDeletionPreparation(d, USER);
    expect(result.status).toBe('cancelled');
    expect(result.message).toContain('não desfaz transferências');
    expect(d.cancelPreparation).toHaveBeenCalledWith(USER);
    assertNoPrivateData(JSON.stringify(result));
  });

  it('inexistente/repetido é idempotente (not_found, sem efeito)', async () => {
    const d = deps({
      cancelPreparation: vi.fn(async () => ({ data: false, error: null })),
    });
    const first = await cancelAccountDeletionPreparation(d, USER);
    const second = await cancelAccountDeletionPreparation(d, USER);
    expect(first.status).toBe('not_found');
    expect(second.status).toBe('not_found');
  });

  it('RPC ausente (0003 não aplicada) falha de forma segura', async () => {
    const d = deps({
      cancelPreparation: vi.fn(async () => ({
        data: null,
        error: { code: 'PGRST202', message: 'Could not find the function public.toq_cancel...' },
      })),
    });
    const result = await cancelAccountDeletionPreparation(d, USER);
    expect(result.status).toBe('unavailable');
    expect(JSON.stringify(result)).not.toContain('PGRST202');
    expect(JSON.stringify(result)).not.toContain('toq_cancel');
  });

  it('falha de banco não vaza SQL nem detalhes internos', async () => {
    const d = deps({
      cancelPreparation: vi.fn(async () => ({
        data: null,
        error: { code: 'XX000', message: 'select * from private.secret_table' },
      })),
    });
    const result = await cancelAccountDeletionPreparation(d, USER);
    expect(result.status).toBe('error');
    expect(JSON.stringify(result)).not.toContain('private');
    expect(JSON.stringify(result)).not.toContain('select');
  });

  it('deadlock no cancelamento é sinalizado como repetível', async () => {
    const d = deps({
      cancelPreparation: vi.fn(async () => ({
        data: null,
        error: { code: '40P01', message: 'deadlock' },
      })),
    });
    const result = await cancelAccountDeletionPreparation(d, USER);
    expect(result).toMatchObject({ status: 'error', retryable: true });
  });
});
