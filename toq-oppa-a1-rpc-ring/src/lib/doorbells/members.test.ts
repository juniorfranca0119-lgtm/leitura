import { describe, expect, it, vi } from 'vitest';
import { canRemoveMember, removeMember, type DoorbellMember, type MemberDeleteClient } from './members';

const D = '11111111-1111-4111-8111-111111111111';
const member = (user_id: string, role: 'owner' | 'member'): DoorbellMember => ({
  doorbell_id: D,
  user_id,
  role,
  created_at: '2026-12-11T00:00:00Z',
});

function deleteClient(count: number | null, error: { message: string } | null = null) {
  const fn = vi.fn(async () => ({ error, count }));
  const client: MemberDeleteClient = {
    from: () => ({ delete: () => ({ eq: () => ({ eq: fn }) }) }),
  };
  return { client, fn };
}

describe('regras de membros', () => {
  it('último proprietário não pode ser removido nem sair', () => {
    const members = [member('a', 'owner'), member('b', 'member')];
    expect(canRemoveMember({ members, actorId: 'a', targetId: 'a' }).allowed).toBe(false);
    expect(canRemoveMember({ members, actorId: 'b', targetId: 'a' }).allowed).toBe(false);
  });

  it('com dois proprietários, um pode sair (múltiplos donos)', () => {
    const members = [member('a', 'owner'), member('b', 'owner')];
    expect(canRemoveMember({ members, actorId: 'a', targetId: 'a' }).allowed).toBe(true);
  });

  it('proprietário remove membro; membro não remove outro', () => {
    const members = [member('a', 'owner'), member('b', 'member'), member('c', 'member')];
    expect(canRemoveMember({ members, actorId: 'a', targetId: 'b' }).allowed).toBe(true);
    expect(canRemoveMember({ members, actorId: 'b', targetId: 'c' }).allowed).toBe(false);
    expect(canRemoveMember({ members, actorId: 'b', targetId: 'b' }).allowed).toBe(true);
  });

  it('remoção com 0 linhas da RLS vira mensagem de bloqueio', async () => {
    const members = [member('a', 'owner'), member('b', 'owner')];
    const { client } = deleteClient(0);
    const r = await removeMember(client, { members, actorId: 'a', doorbellId: D, targetId: 'b' });
    expect(r.status).toBe('blocked');
  });

  it('remoção efetiva retorna removed e usa contagem exata', async () => {
    const members = [member('a', 'owner'), member('b', 'member')];
    const { client, fn } = deleteClient(1);
    const r = await removeMember(client, { members, actorId: 'a', doorbellId: D, targetId: 'b' });
    expect(r).toEqual({ status: 'removed' });
    expect(fn).toHaveBeenCalledWith('user_id', 'b');
  });

  it('bloqueio local nem chama o banco', async () => {
    const members = [member('a', 'owner')];
    const { client, fn } = deleteClient(1);
    const r = await removeMember(client, { members, actorId: 'a', doorbellId: D, targetId: 'a' });
    expect(r.status).toBe('blocked');
    expect(fn).not.toHaveBeenCalled();
  });
});
