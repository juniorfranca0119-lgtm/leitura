import {
  DOORBELL_DETAIL_COLUMNS,
  doorbellFormSchema,
  type Doorbell,
  type DoorbellFormInput,
} from './validation';

/**
 * Criação de campainha — decisão F1, Opção 2 (DECISAO_F1_OPCAO_2.md).
 *
 * 1. UUID gerado pelo cliente, uma única vez por submissão (o chamador
 *    reutiliza o mesmo id em retries do mesmo formulário).
 * 2. INSERT em `doorbells` SEM `.select()` (sem RETURNING): o RETURNING
 *    seria avaliado pela política de SELECT antes de o trigger criar a
 *    membership do criador e falharia por RLS.
 * 3. SELECT separado pelo UUID, após o trigger criar a membership.
 * 4. Colisão de `short_code` (unique gerado pelo banco): retry com o
 *    MESMO id, até 3 tentativas — o banco gera novo código a cada vez.
 * 5. Conflito de PK (retry/dupla submissão): trata como "já criada" e
 *    segue para o SELECT.
 * 6. Erro ambíguo de rede no INSERT: SELECT pelo id antes de qualquer
 *    novo INSERT; só repete o INSERT (mesmo id) se não existir.
 * 7. INSERT ok mas SELECT sem linha: estado "criada, mas não carregada";
 *    nunca apaga automaticamente.
 */

export interface PgErrorLike {
  code?: string;
  message: string;
  details?: string | null;
}

export interface DoorbellInsertClient {
  from(table: 'doorbells'): {
    insert(row: Record<string, unknown>): PromiseLike<{ error: PgErrorLike | null }>;
    select(columns: string): {
      eq(
        column: string,
        value: string,
      ): {
        single(): PromiseLike<{ data: Doorbell | null; error: PgErrorLike | null }>;
      };
    };
  };
}

export type CreateDoorbellResult =
  | { status: 'created'; doorbell: Doorbell }
  | { status: 'created_not_loaded'; id: string; message: string }
  | { status: 'error'; message: string };

const MAX_SHORT_CODE_ATTEMPTS = 3;

function isUniqueViolation(error: PgErrorLike): boolean {
  return error.code === '23505';
}

function mentions(error: PgErrorLike, needle: string): boolean {
  return `${error.message} ${error.details ?? ''}`.toLowerCase().includes(needle);
}

function isShortCodeCollision(error: PgErrorLike): boolean {
  return isUniqueViolation(error) && mentions(error, 'short_code');
}

function isPrimaryKeyConflict(error: PgErrorLike): boolean {
  return (
    isUniqueViolation(error) &&
    (mentions(error, 'doorbells_pkey') || mentions(error, 'primary key'))
  );
}

/** Erros sem código do Postgres são tratados como ambíguos (rede/timeout). */
function isAmbiguous(error: PgErrorLike): boolean {
  return !error.code;
}

async function selectById(
  client: DoorbellInsertClient,
  id: string,
): Promise<{ data: Doorbell | null; error: PgErrorLike | null }> {
  return client.from('doorbells').select(DOORBELL_DETAIL_COLUMNS).eq('id', id).single();
}

export async function createDoorbell(
  client: DoorbellInsertClient,
  params: { id: string; ownerId: string; input: DoorbellFormInput },
): Promise<CreateDoorbellResult> {
  const parsed = doorbellFormSchema.safeParse(params.input);
  if (!parsed.success) {
    return {
      status: 'error',
      message: parsed.error.issues[0]?.message ?? 'Verifique os dados da campainha.',
    };
  }
  const row: Record<string, unknown> = {
    id: params.id,
    owner_id: params.ownerId,
    ...parsed.data,
  };

  let shortCodeAttempts = 0;
  let ambiguousRetried = false;

  for (;;) {
    let insertError: PgErrorLike | null;
    try {
      ({ error: insertError } = await client.from('doorbells').insert(row));
    } catch (err) {
      insertError = { message: err instanceof Error ? err.message : 'Falha de rede.' };
    }

    if (!insertError || isPrimaryKeyConflict(insertError)) {
      // Criada (ou já existia com este id): SELECT separado, sem RETURNING.
      const { data, error } = await selectById(client, params.id);
      if (data) return { status: 'created', doorbell: data };
      return {
        status: 'created_not_loaded',
        id: params.id,
        message:
          'A campainha foi criada, mas não foi possível carregá-la agora. ' +
          'Ela não foi apagada. Tente carregar novamente ou volte à lista de campainhas.' +
          (error ? '' : ''),
      };
    }

    if (isShortCodeCollision(insertError)) {
      shortCodeAttempts += 1;
      if (shortCodeAttempts < MAX_SHORT_CODE_ATTEMPTS) continue;
      return {
        status: 'error',
        message: 'Não foi possível gerar um código único para a campainha. Tente novamente.',
      };
    }

    if (isAmbiguous(insertError)) {
      // Resultado ambíguo: confirmar pelo id antes de repetir o INSERT.
      const { data } = await selectById(client, params.id);
      if (data) return { status: 'created', doorbell: data };
      if (!ambiguousRetried) {
        ambiguousRetried = true;
        continue;
      }
      return {
        status: 'error',
        message: 'Falha de conexão ao criar a campainha. Verifique a lista antes de tentar de novo.',
      };
    }

    // Erro definitivo (RLS, validação do banco etc.): sem retry cego.
    return {
      status: 'error',
      message: 'Não foi possível criar a campainha. Verifique os dados e tente novamente.',
    };
  }
}

/** Recarrega uma campainha já criada (botão "tentar carregar novamente"). */
export async function loadDoorbell(
  client: DoorbellInsertClient,
  id: string,
): Promise<Doorbell | null> {
  const { data } = await selectById(client, id);
  return data;
}
