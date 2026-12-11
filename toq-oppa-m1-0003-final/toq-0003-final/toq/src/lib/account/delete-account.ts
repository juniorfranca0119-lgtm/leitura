import 'server-only';

/**
 * Fluxo servidor de exclusão de conta (decisão do Senhor Jun, 11/12/2026;
 * depende da migration candidata 0003 revisada, ainda NÃO aplicada).
 *
 * Ordem obrigatória:
 *   1. preview (somente leitura) — lista campainhas, ações e bloqueios;
 *   2. se houver bloqueio, NÃO preparar e NÃO excluir a conta: informar
 *      quais campainhas precisam ser excluídas ou ter membros alterados;
 *   3. prepare transacional no banco (transfere propriedade; idempotente;
 *      repete em deadlock 40P01);
 *   4. somente após o sucesso do prepare, excluir a conta na Auth Admin API.
 *
 * A exclusão da conta não é a mesma transação do banco: se a Admin API
 * falhar depois do prepare, o estado é co-propriedade (nunca campainha
 * órfã) e a operação pode ser repetida com segurança.
 *
 * Este módulo é somente servidor: as RPCs são service_role-only e a
 * chave nunca vai ao navegador. O userId vem sempre da sessão
 * autenticada na rota, nunca do corpo da requisição.
 */

export type AccountDeletionAction =
  | 'none'
  | 'reassign_owner_id'
  | 'promote_member'
  | 'promote_and_reassign'
  | 'blocked';

export interface AccountDeletionDoorbell {
  doorbell_id: string;
  title: string;
  action: AccountDeletionAction;
  successor_user_id: string | null;
}

export interface AccountDeletionPlan {
  user_id: string;
  can_delete: boolean;
  doorbells: AccountDeletionDoorbell[];
  prepared?: boolean;
}

export interface RpcError {
  code?: string;
  message?: string;
  details?: string;
}

export interface DeleteAccountDeps {
  preview: (userId: string) => Promise<{ data: AccountDeletionPlan | null; error: RpcError | null }>;
  prepare: (userId: string) => Promise<{ data: AccountDeletionPlan | null; error: RpcError | null }>;
  deleteAuthUser: (userId: string) => Promise<{ error: RpcError | null }>;
  /** Injetável para testes; padrão é espera real com backoff curto. */
  sleep?: (ms: number) => Promise<void>;
}

export type DeleteAccountResult =
  | { status: 'preview'; plan: AccountDeletionPlan }
  | { status: 'blocked'; plan: AccountDeletionPlan; blocked: AccountDeletionDoorbell[] }
  | { status: 'deleted'; plan: AccountDeletionPlan }
  | {
      status: 'prepared_but_account_not_deleted';
      plan: AccountDeletionPlan;
      retryable: true;
    }
  | { status: 'error'; stage: 'preview' | 'prepare'; retryable: boolean };

const MAX_PREPARE_ATTEMPTS = 3;

function parseBlocked(error: RpcError): AccountDeletionDoorbell[] | null {
  if (error.code !== '23514' || !error.details) return null;
  try {
    const parsed: unknown = JSON.parse(error.details);
    if (!Array.isArray(parsed)) return null;
    return parsed as AccountDeletionDoorbell[];
  } catch {
    return null;
  }
}

export async function previewAccountDeletion(
  deps: DeleteAccountDeps,
  userId: string,
): Promise<DeleteAccountResult> {
  const { data, error } = await deps.preview(userId);
  if (error || !data) return { status: 'error', stage: 'preview', retryable: true };
  if (!data.can_delete) {
    return {
      status: 'blocked',
      plan: data,
      blocked: data.doorbells.filter((d) => d.action === 'blocked'),
    };
  }
  return { status: 'preview', plan: data };
}

export async function deleteAccount(
  deps: DeleteAccountDeps,
  userId: string,
): Promise<DeleteAccountResult> {
  const sleep = deps.sleep ?? ((ms: number) => new Promise((r) => setTimeout(r, ms)));

  const previewResult = await previewAccountDeletion(deps, userId);
  if (previewResult.status !== 'preview') return previewResult;

  let plan: AccountDeletionPlan | null = null;
  for (let attempt = 1; attempt <= MAX_PREPARE_ATTEMPTS; attempt++) {
    const { data, error } = await deps.prepare(userId);
    if (!error && data) {
      plan = data;
      break;
    }
    if (error) {
      const blocked = parseBlocked(error);
      if (blocked) {
        // Corrida: o estado mudou entre preview e prepare. Nada foi
        // alterado no banco e a conta NÃO é excluída.
        return {
          status: 'blocked',
          plan: { user_id: userId, can_delete: false, doorbells: blocked },
          blocked,
        };
      }
      const retryable = error.code === '40P01' || error.code === '40001';
      if (!retryable || attempt === MAX_PREPARE_ATTEMPTS) {
        return { status: 'error', stage: 'prepare', retryable };
      }
      await sleep(100 * attempt);
    }
  }
  if (!plan) return { status: 'error', stage: 'prepare', retryable: true };

  const { error } = await deps.deleteAuthUser(userId);
  if (error) {
    // Propriedade já transferida; conta continua existindo como
    // co-proprietária. Repetir a operação é seguro (prepare idempotente).
    console.error('[account/delete] conta não excluída após transferência');
    return { status: 'prepared_but_account_not_deleted', plan, retryable: true };
  }
  return { status: 'deleted', plan };
}
