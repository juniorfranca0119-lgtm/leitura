import { describe, expect, it, vi } from 'vitest';
import { deleteDoorbellWithPhoto, type DoorbellDeleteClient } from './delete';
import {
  removeMember,
  type DoorbellMember,
  type MemberDeleteClient,
} from './members';

const ID = '11111111-2222-3333-4444-555555555555';
const retry = { sleep: vi.fn(async () => undefined), random: () => 0 };

function doorbellClient(errors: (string | null)[]) {
  const state = { present: true, deletes: 0 };
  const client: DoorbellDeleteClient = {
    storage: {
      from: () => ({
        remove: async () => ({ data: [], error: null }),
        list: async () => ({ data: [], error: null }),
      }),
    },
    from: () => ({
      delete: () => ({
        eq: async () => {
          state.deletes += 1;
          const code = errors[state.deletes - 1] ?? null;
          if (code) return { error: { code, message: 'db' }, count: null };
          if (!state.present) return { error: null, count: 0 };
          state.present = false;
          return { error: null, count: 1 };
        },
      }),
      update: () => ({ eq: async () => ({ error: null, count: 1 }) }),
    }),
  };
  return { client, state };
}

describe('retry na exclusão de campainha', () => {
  it('deadlock seguido de sucesso, sem duplicar exclusão', async () => {
    const { client, state } = doorbellClient(['40P01', null]);
    const result = await deleteDoorbellWithPhoto(
      client,
      { doorbellId: ID, photoPath: null, isOwner: true },
      retry,
    );
    expect(result.status).toBe('deleted');
    expect(state.deletes).toBe(2);
    expect(state.present).toBe(false);
  });

  it('esgotamento informa conflito temporário e mantém campainha', async () => {
    const { client, state } = doorbellClient(['40P01', '40P01', '40P01']);
    const result = await deleteDoorbellWithPhoto(
      client,
      { doorbellId: ID, photoPath: null, isOwner: true },
      retry,
    );
    expect(result.status).toBe('failed');
    expect(result.message).toContain('conflito temporário');
    expect(state.present).toBe(true);
  });

  it('erro de autorização sem retry', async () => {
    const { client, state } = doorbellClient(['42501', null]);
    const result = await deleteDoorbellWithPhoto(
      client,
      { doorbellId: ID, photoPath: null, isOwner: true },
      retry,
    );
    expect(result.status).toBe('failed');
    expect(state.deletes).toBe(1);
  });
});

const members: DoorbellMember[] = [
  { doorbell_id: ID, user_id: 'owner-1', role: 'owner', created_at: '2026-01-01' },
  { doorbell_id: ID, user_id: 'owner-2', role: 'owner', created_at: '2026-01-02' },
  { doorbell_id: ID, user_id: 'member-1', role: 'member', created_at: '2026-01-03' },
];

function memberClient(errors: (string | null)[]) {
  const state = { present: true, deletes: 0 };
  const client: MemberDeleteClient = {
    from: () => ({
      delete: () => ({
        eq: () => ({
          eq: async () => {
            state.deletes += 1;
            const code = errors[state.deletes - 1] ?? null;
            if (code) return { error: { code, message: 'db' }, count: null };
            if (!state.present) return { error: null, count: 0 };
            state.present = false;
            return { error: null, count: 1 };
          },
        }),
      }),
    }),
  };
  return { client, state };
}

describe('retry na remoção de membro', () => {
  it('serialization failure seguido de sucesso, sem duplicar', async () => {
    const { client, state } = memberClient(['40001', null]);
    const result = await removeMember(
      client,
      { members, actorId: 'owner-1', doorbellId: ID, targetId: 'member-1' },
      retry,
    );
    expect(result.status).toBe('removed');
    expect(state.deletes).toBe(2);
    expect(state.present).toBe(false);
  });

  it('esgotamento informa conflito e mantém membro', async () => {
    const { client, state } = memberClient(['40P01', '40P01', '40P01']);
    const result = await removeMember(
      client,
      { members, actorId: 'owner-1', doorbellId: ID, targetId: 'member-1' },
      retry,
    );
    expect(result.status).toBe('error');
    if (result.status === 'error') expect(result.message).toContain('conflito temporário');
    expect(state.present).toBe(true);
  });

  it('validação (último proprietário) sem nenhuma chamada ao banco', async () => {
    const { client, state } = memberClient([null]);
    const solo: DoorbellMember[] = [members[0] as DoorbellMember];
    const result = await removeMember(
      client,
      { members: solo, actorId: 'owner-1', doorbellId: ID, targetId: 'owner-1' },
      retry,
    );
    expect(result.status).toBe('blocked');
    expect(state.deletes).toBe(0);
  });
});
