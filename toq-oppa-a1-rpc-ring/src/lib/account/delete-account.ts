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
  /** RPC toq_cancel_account_deletion_preparation (candidata 0003). */
  cancelPreparation?: (
    userId: string,
  ) => Promise<{ data: boolean | null; error: RpcError | null }>;
  /**
   * Nome de exibição dos sucessores, buscado somente no servidor.
   * Devolve mapa user_id -> display_name; ausências viram identificação
   * neutra no DTO, nunca UUID.
   */
  successorDisplayNames?: (userIds: string[]) => Promise<Map<string, string>>;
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
      await sleep(100 * 2 ** (attempt - 1) + Math.floor(Math.random() * 100));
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

/**
 * DTO seguro devolvido ao navegador (privacidade do DTO).
 * Nunca contém doorbell_id, successor_user_id, user_id, e-mail,
 * telefone, token, qualquer UUID interno ou o plano bruto da RPC.
 * O sucessor aparece só pelo nome de exibição validado ou por
 * identificação neutra. `item_index` é apenas um índice local
 * sequencial (0, 1, 2, ...) gerado nesta resposta para renderização;
 * não é identificador persistente nem permite localizar a campainha.
 */
export interface SafeAccountDeletionDoorbell {
  item_index: number;
  title: string;
  action: AccountDeletionAction;
  blocked: boolean;
  successor_display_name: string | null;
  message: string;
}

export interface SafeAccountDeletionPlan {
  can_delete: boolean;
  prepared: boolean;
  doorbells: SafeAccountDeletionDoorbell[];
}

export const NEUTRAL_SUCCESSOR = 'Outro membro da campainha';

const MAX_DISPLAY_NAME_LENGTH = 60;
const UUID_PATTERN =
  /[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/i;
const EMAIL_PATTERN = /[^\s@]+@[^\s@]+\.[^\s@]+/;

/**
 * Valida profiles.display_name antes de expô-lo ao navegador.
 * O campo é livre: pode conter e-mail, telefone, UUID ou outro dado
 * inadequado cadastrado pelo usuário. Regra conservadora: só passa
 * texto curto (até 60 caracteres), com pelo menos 2 letras, composto
 * apenas por letras Unicode, espaços, hífen, apóstrofo, ponto e no
 * máximo 2 dígitos não consecutivos em sequência de 3+. Qualquer
 * suspeita de e-mail, telefone (7+ dígitos ou formato telefônico),
 * UUID, URL, controle ou símbolo devolve a identificação neutra.
 * Nunca modifica o perfil no banco.
 */
export function safeSuccessorDisplayName(raw: unknown): string {
  if (typeof raw !== 'string') return NEUTRAL_SUCCESSOR;
  const name = raw.trim().replace(/\s+/g, ' ');
  if (!name || name.length > MAX_DISPLAY_NAME_LENGTH) return NEUTRAL_SUCCESSOR;
  if (/[\u0000-\u001f\u007f]/.test(name)) return NEUTRAL_SUCCESSOR;
  if (UUID_PATTERN.test(name) || EMAIL_PATTERN.test(name) || name.includes('@')) {
    return NEUTRAL_SUCCESSOR;
  }
  if (/https?:|www\.|:\/\//i.test(name)) return NEUTRAL_SUCCESSOR;
  const digits = name.replace(/\D/g, '');
  // Telefone: muitos dígitos, ou formato telefônico (+, parênteses,
  // sequências longas de dígitos com separadores).
  if (digits.length >= 7) return NEUTRAL_SUCCESSOR;
  if (/^\+?[\d\s().-]+$/.test(name) && digits.length >= 4) return NEUTRAL_SUCCESSOR;
  if (/\d{3,}/.test(name) || digits.length > 2) return NEUTRAL_SUCCESSOR;
  if (!/^[\p{L} .'’-]+$/u.test(name)) return NEUTRAL_SUCCESSOR;
  const letters = name.replace(/[^\p{L}]/gu, '');
  if (letters.length < 2) return NEUTRAL_SUCCESSOR;
  return name;
}

function safeMessage(action: AccountDeletionAction): string {
  switch (action) {
    case 'blocked':
      return 'Sem membro elegível: exclua esta campainha ou adicione um membro antes de excluir a conta.';
    case 'none':
      return 'Nenhuma transferência necessária.';
    default:
      return 'A propriedade será transferida antes da exclusão da conta.';
  }
}

/**
 * Título é dado necessário à apresentação, mas é texto livre do
 * usuário: se contiver UUID, e-mail ou sequência telefônica, é
 * substituído por rótulo neutro para que nenhum identificador ou
 * dado pessoal seja serializado ao navegador neste DTO.
 *
 * Fronteira telefônica conservadora: qualquer título com 8 ou mais
 * dígitos no total é neutralizado, em qualquer formato — fixo BR de
 * 8 dígitos ("3232-1234"), celular de 9, com DDD ("(91) 3232-1234"),
 * espaços, parênteses, hífens, prefixo internacional ("+55 ...") ou
 * embutido em texto maior ("Casa 3232-1234"). Em dúvida, prefere-se
 * o rótulo neutro: um título com 8+ dígitos que não seja telefone
 * (ex.: CEP ou data) também é neutralizado, sem alterar o dado no
 * banco. Títulos comuns com poucos dígitos são preservados
 * ("Casa", "Casa 2", "Bloco 3", "Apartamento 101").
 */
export function safeDoorbellTitle(raw: unknown): string {
  if (typeof raw !== 'string') return 'Campainha';
  const title = raw.trim().replace(/\s+/g, ' ');
  if (!title || title.length > 120) return 'Campainha';
  if (/[\u0000-\u001f\u007f]/.test(title)) return 'Campainha';
  if (UUID_PATTERN.test(title) || EMAIL_PATTERN.test(title) || title.includes('@')) {
    return 'Campainha';
  }
  if (/https?:|www\.|:\/\//i.test(title)) return 'Campainha';
  if (title.replace(/\D/g, '').length >= 8) return 'Campainha';
  return title;
}

export function toSafeAccountDeletionPlan(
  plan: AccountDeletionPlan,
  displayNames: Map<string, string> = new Map(),
): SafeAccountDeletionPlan {
  return {
    can_delete: plan.can_delete,
    prepared: plan.prepared ?? false,
    doorbells: plan.doorbells.map((d, item_index) => ({
      item_index,
      title: safeDoorbellTitle(d.title),
      action: d.action,
      blocked: d.action === 'blocked',
      successor_display_name: d.successor_user_id
        ? safeSuccessorDisplayName(displayNames.get(d.successor_user_id))
        : null,
      message: safeMessage(d.action),
    })),
  };
}

/** Busca nomes de exibição no servidor; falha vira identificação neutra. */
export async function resolveSuccessorDisplayNames(
  deps: DeleteAccountDeps,
  plan: AccountDeletionPlan,
): Promise<Map<string, string>> {
  const ids = [
    ...new Set(
      plan.doorbells
        .map((d) => d.successor_user_id)
        .filter((id): id is string => Boolean(id)),
    ),
  ];
  if (!ids.length || !deps.successorDisplayNames) return new Map();
  try {
    return await deps.successorDisplayNames(ids);
  } catch {
    return new Map();
  }
}

export type CancelPreparationResult =
  | { status: 'cancelled'; message: string }
  | { status: 'not_found'; message: string }
  | { status: 'unavailable'; message: string }
  | { status: 'error'; retryable: boolean; message: string };

const CANCELLED_MESSAGE =
  'Preparação de exclusão de conta cancelada. O cancelamento remove a marca ' +
  'de preparação, mas não desfaz transferências de propriedade já confirmadas ' +
  'e não exclui a conta.';
const NOT_FOUND_MESSAGE =
  'Não há preparação de exclusão de conta pendente para cancelar. ' +
  'Nenhuma transferência foi desfeita e a conta não foi excluída.';

/** RPC ausente (0003 não aplicada) deve falhar de forma segura. */
function isMissingRpc(error: RpcError): boolean {
  return (
    error.code === 'PGRST202' ||
    error.code === '42883' ||
    /could not find the function|function .* does not exist/i.test(error.message ?? '')
  );
}

export async function cancelAccountDeletionPreparation(
  deps: DeleteAccountDeps,
  userId: string,
): Promise<CancelPreparationResult> {
  if (!deps.cancelPreparation) {
    return {
      status: 'unavailable',
      message: 'O cancelamento ainda não está disponível. Nada foi alterado.',
    };
  }
  const { data, error } = await deps.cancelPreparation(userId);
  if (error) {
    if (isMissingRpc(error)) {
      console.error('[account/cancel-preparation] rpc indisponível');
      return {
        status: 'unavailable',
        message: 'O cancelamento ainda não está disponível. Nada foi alterado.',
      };
    }
    console.error('[account/cancel-preparation] falha ao cancelar preparação');
    return {
      status: 'error',
      retryable: error.code === '40P01' || error.code === '40001',
      message: 'Não foi possível cancelar agora. Tente novamente.',
    };
  }
  // Idempotente: repetir o cancelamento devolve not_found, sem efeito.
  return data
    ? { status: 'cancelled', message: CANCELLED_MESSAGE }
    : { status: 'not_found', message: NOT_FOUND_MESSAGE };
}
