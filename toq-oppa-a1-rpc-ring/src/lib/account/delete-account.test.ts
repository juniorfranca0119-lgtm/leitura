import { describe, expect, it, vi } from 'vitest';

// delete-account.ts importa `server-only`, que lança erro fora do servidor.
vi.mock('server-only', () => ({}));
import {
  deleteAccount,
  previewAccountDeletion,
  type AccountDeletionPlan,
  type DeleteAccountDeps,
} from './delete-account';

const USER = 'aaaaaaaa-0000-0000-0000-000000000001';
const SUCCESSOR = 'cccccccc-0000-0000-0000-000000000003';

const transferable: AccountDeletionPlan = {
  user_id: USER,
  can_delete: true,
  doorbells: [
    {
      doorbell_id: 'dddddddd-0000-0000-0000-000000000004',
      title: 'Casa',
      action: 'promote_and_reassign',
      successor_user_id: SUCCESSOR,
    },
  ],
};

const blockedPlan: AccountDeletionPlan = {
  user_id: USER,
  can_delete: false,
  doorbells: [
    {
      doorbell_id: 'dddddddd-0000-0000-0000-000000000004',
      title: 'Casa',
      action: 'blocked',
      successor_user_id: null,
    },
  ],
};

function deps(overrides: Partial<DeleteAccountDeps> = {}): DeleteAccountDeps {
  return {
    preview: vi.fn(async () => ({ data: transferable, error: null })),
    prepare: vi.fn(async () => ({ data: { ...transferable, prepared: true }, error: null })),
    deleteAuthUser: vi.fn(async () => ({ error: null })),
    sleep: vi.fn(async () => undefined),
    ...overrides,
  };
}

describe('exclusão de conta com transferência de propriedade', () => {
  it('preview bloqueado lista campainhas e não prepara nem exclui', async () => {
    const d = deps({ preview: vi.fn(async () => ({ data: blockedPlan, error: null })) });
    const result = await deleteAccount(d, USER);
    expect(result.status).toBe('blocked');
    if (result.status === 'blocked') {
      expect(result.blocked).toHaveLength(1);
      expect(result.blocked[0]?.title).toBe('Casa');
    }
    expect(d.prepare).not.toHaveBeenCalled();
    expect(d.deleteAuthUser).not.toHaveBeenCalled();
  });

  it('sucesso: preview -> prepare -> excluir conta, nesta ordem', async () => {
    const order: string[] = [];
    const d = deps({
      preview: vi.fn(async () => { order.push('preview'); return { data: transferable, error: null }; }),
      prepare: vi.fn(async () => { order.push('prepare'); return { data: transferable, error: null }; }),
      deleteAuthUser: vi.fn(async () => { order.push('delete'); return { error: null }; }),
    });
    const result = await deleteAccount(d, USER);
    expect(result.status).toBe('deleted');
    expect(order).toEqual(['preview', 'prepare', 'delete']);
  });

  it('deadlock 40P01 no prepare repete e conclui', async () => {
    let calls = 0;
    const d = deps({
      prepare: vi.fn(async () => {
        calls++;
        return calls < 3
          ? { data: null, error: { code: '40P01', message: 'deadlock' } }
          : { data: transferable, error: null };
      }),
    });
    const result = await deleteAccount(d, USER);
    expect(result.status).toBe('deleted');
    expect(calls).toBe(3);
  });

  it('bloqueio surgido no prepare (corrida) não exclui a conta', async () => {
    const d = deps({
      prepare: vi.fn(async () => ({
        data: null,
        error: {
          code: '23514',
          message: 'exclusao de conta bloqueada',
          details: JSON.stringify(blockedPlan.doorbells),
        },
      })),
    });
    const result = await deleteAccount(d, USER);
    expect(result.status).toBe('blocked');
    expect(d.deleteAuthUser).not.toHaveBeenCalled();
  });

  it('falha da Admin API após transferência é repetível e não finge exclusão', async () => {
    const d = deps({
      deleteAuthUser: vi.fn(async () => ({ error: { message: 'indisponível' } })),
    });
    const result = await deleteAccount(d, USER);
    expect(result.status).toBe('prepared_but_account_not_deleted');
  });

  it('erro não repetível no prepare não exclui a conta', async () => {
    const d = deps({
      prepare: vi.fn(async () => ({ data: null, error: { code: '42501' } })),
    });
    const result = await deleteAccount(d, USER);
    expect(result).toEqual({ status: 'error', stage: 'prepare', retryable: false });
    expect(d.deleteAuthUser).not.toHaveBeenCalled();
  });

  it('preview isolado não altera nada', async () => {
    const d = deps();
    const result = await previewAccountDeletion(d, USER);
    expect(result.status).toBe('preview');
    expect(d.prepare).not.toHaveBeenCalled();
    expect(d.deleteAuthUser).not.toHaveBeenCalled();
  });
});
