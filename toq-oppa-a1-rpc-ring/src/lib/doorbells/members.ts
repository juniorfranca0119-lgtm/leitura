/**
 * Regras de membros na camada da aplicação (a RLS continua sendo a
 * autoridade final no banco):
 * - múltiplos proprietários são permitidos;
 * - o último proprietário nunca pode ser removido nem sair (A1);
 * - proprietário pode remover qualquer membro; membro só pode sair;
 * - NÃO há policy de UPDATE em doorbell_members na 0001/0002, portanto
 *   alterar papel (owner/member) não é implementado nesta etapa — sem
 *   migration nova, a limitação fica registrada.
 */

import { withTransientRetry, type RetryOptions } from '../retry';

export type MemberRole = 'owner' | 'member';

export interface DoorbellMember {
  doorbell_id: string;
  user_id: string;
  role: MemberRole;
  created_at: string;
}

export function countOwners(members: DoorbellMember[]): number {
  return members.filter((m) => m.role === 'owner').length;
}

export function isLastOwner(members: DoorbellMember[], userId: string): boolean {
  const target = members.find((m) => m.user_id === userId);
  return target?.role === 'owner' && countOwners(members) === 1;
}

export type RemovalDecision =
  | { allowed: true }
  | { allowed: false; message: string };

export function canRemoveMember(params: {
  members: DoorbellMember[];
  actorId: string;
  targetId: string;
}): RemovalDecision {
  const { members, actorId, targetId } = params;
  const actor = members.find((m) => m.user_id === actorId);
  const target = members.find((m) => m.user_id === targetId);
  if (!actor || !target) {
    return { allowed: false, message: 'Membro não encontrado nesta campainha.' };
  }
  if (isLastOwner(members, targetId)) {
    return {
      allowed: false,
      message:
        'Este é o último proprietário da campainha e não pode ser removido nem sair. ' +
        'Adicione outro proprietário antes.',
    };
  }
  if (actor.role !== 'owner' && actorId !== targetId) {
    return {
      allowed: false,
      message: 'Somente um proprietário pode remover outros membros. Você pode sair da campainha.',
    };
  }
  return { allowed: true };
}

export interface MemberDeleteClient {
  from(table: 'doorbell_members'): {
    delete(options: { count: 'exact' }): {
      eq(
        column: string,
        value: string,
      ): {
        eq(
          column: string,
          value: string,
        ): PromiseLike<{ error: { message: string; code?: string } | null; count: number | null }>;
      };
    };
  };
}

export type RemoveMemberResult =
  | { status: 'removed' }
  | { status: 'blocked'; message: string }
  | { status: 'error'; message: string };

/**
 * Remove a membership verificando a contagem de linhas: a negação da
 * RLS (ex.: último dono) exclui 0 linhas sem erro, e isso precisa virar
 * mensagem clara para o usuário.
 */
export async function removeMember(
  client: MemberDeleteClient,
  params: { members: DoorbellMember[]; actorId: string; doorbellId: string; targetId: string },
  retry: RetryOptions = {},
): Promise<RemoveMemberResult> {
  const decision = canRemoveMember(params);
  if (!decision.allowed) return { status: 'blocked', message: decision.message };

  // DELETE idempotente sob retry transitório (40P01/40001 revertem a
  // transação). 0 linhas sem erro não é repetido: é negação da RLS ou
  // membership já removida, e o resultado é reportado como bloqueado.
  const { result: deletion, exhaustedTransient } = await withTransientRetry(
    () =>
      client
        .from('doorbell_members')
        .delete({ count: 'exact' })
        .eq('doorbell_id', params.doorbellId)
        .eq('user_id', params.targetId),
    retry,
  );
  const { error, count } = deletion;

  if (error) {
    return {
      status: 'error',
      message: exhaustedTransient
        ? 'Houve conflito temporário com outra operação e o membro não foi removido. ' +
          'Tente novamente em instantes.'
        : 'Não foi possível remover o membro. Tente novamente.',
    };
  }
  if (!count) {
    return {
      status: 'blocked',
      message:
        'A remoção não foi permitida. Se este é o último proprietário, ele não pode ser ' +
        'removido nem sair da campainha.',
    };
  }
  return { status: 'removed' };
}
