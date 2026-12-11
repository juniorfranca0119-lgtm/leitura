/**
 * Exclusão de campainha e de foto da fachada (Correção A da M1).
 *
 * Ordem obrigatória: a foto é removida do Storage ANTES de excluir a
 * campainha. Excluir a campainha primeiro remove a membership por
 * cascata, e a política de Storage (escrita só para proprietários)
 * passaria a negar a remoção da foto, deixando arquivo órfão no bucket
 * privado `facades`.
 *
 * Falhas parciais são reportadas com o estado real confirmado:
 * - falha no Storage: nada é excluído; a campainha é mantida e a
 *   operação pode ser repetida;
 * - falha ao excluir a campainha após a foto removida: a foto já foi
 *   removida (confirmado), a campainha permanece e pode ser excluída
 *   numa nova tentativa (a ausência da foto é confirmada na repetição);
 * - a interface nunca afirma remoção sem confirmação do Storage:
 *   remoção só é considerada confirmada se o arquivo constar da
 *   resposta ou se a listagem da pasta confirmar a ausência.
 *
 * Logs registram apenas evento/etapa, sem dados pessoais nem
 * credenciais. Sem service_role: tudo roda com a sessão do usuário e
 * sob as políticas RLS/Storage existentes.
 */

import { withTransientRetry, type RetryOptions } from '../retry';
import { FACADE_BUCKET, isFacadePathFor } from './photo';

type StorageError = { message: string; code?: string } | null;

export interface DoorbellDeleteClient {
  storage: {
    from(bucket: string): {
      remove(
        paths: string[],
      ): PromiseLike<{ data: { name: string }[] | null; error: StorageError }>;
      list(
        folder: string,
      ): PromiseLike<{ data: { name: string }[] | null; error: StorageError }>;
    };
  };
  from(table: 'doorbells'): {
    delete(options: { count: 'exact' }): {
      eq(
        column: string,
        value: string,
      ): PromiseLike<{ error: StorageError; count: number | null }>;
    };
    update(
      values: { facade_photo_path: null },
      options: { count: 'exact' },
    ): {
      eq(
        column: string,
        value: string,
      ): PromiseLike<{ error: StorageError; count: number | null }>;
    };
  };
}

export type PhotoRemovalResult =
  | { status: 'removed' }
  | { status: 'failed'; message: string };

function logFailure(event: string, stage: string) {
  // Somente evento/etapa: sem ids de usuário, e-mails, caminhos ou tokens.
  console.error(`[doorbell-delete] ${event} stage=${stage}`);
}

/**
 * Remove a foto e só confirma com evidência: o arquivo na resposta do
 * remove, ou a ausência confirmada por listagem da pasta (cobre o
 * retry após remoção já feita e a negação silenciosa por política,
 * em que o arquivo continua presente).
 */
export async function removeFacadePhotoConfirmed(
  client: DoorbellDeleteClient,
  params: { doorbellId: string; path: string },
): Promise<PhotoRemovalResult> {
  const { doorbellId, path } = params;
  if (!isFacadePathFor(path, doorbellId)) {
    logFailure('photo_remove_refused', 'invalid_path');
    return {
      status: 'failed',
      message: 'O caminho da foto é inválido e a remoção não foi feita.',
    };
  }
  const fileName = path.split('/')[1];
  const bucket = client.storage.from(FACADE_BUCKET);

  const { data, error } = await bucket.remove([path]);
  if (error) {
    logFailure('photo_remove_failed', 'storage_remove');
    return {
      status: 'failed',
      message: 'Não foi possível remover a foto do armazenamento. Nada foi excluído.',
    };
  }
  if (data?.some((entry) => entry.name === path || entry.name === fileName)) {
    return { status: 'removed' };
  }
  // Resposta vazia: pode ser arquivo já ausente ou remoção negada.
  const listing = await bucket.list(doorbellId);
  if (listing.error || !listing.data) {
    logFailure('photo_remove_unconfirmed', 'storage_list');
    return {
      status: 'failed',
      message:
        'Não foi possível confirmar a remoção da foto. Nada foi excluído; tente novamente.',
    };
  }
  if (listing.data.some((entry) => entry.name === fileName)) {
    logFailure('photo_remove_denied', 'storage_remove');
    return {
      status: 'failed',
      message:
        'A foto não foi removida. Somente proprietários podem alterar a foto. ' +
        'Nada foi excluído.',
    };
  }
  return { status: 'removed' };
}

export type RemovePhotoOnlyResult =
  | { status: 'removed' }
  | { status: 'failed'; message: string };

/**
 * "Remover foto" sem excluir a campainha: Storage primeiro (confirmado),
 * depois limpa `facade_photo_path`. Se a limpeza falhar, a foto já foi
 * removida e o relatório diz exatamente isso; repetir a operação
 * confirma a ausência e conclui a limpeza.
 */
export async function removePhotoOnly(
  client: DoorbellDeleteClient,
  params: { doorbellId: string; path: string; isOwner: boolean },
  retry: RetryOptions = {},
): Promise<RemovePhotoOnlyResult> {
  if (!params.isOwner) {
    return {
      status: 'failed',
      message: 'Somente proprietários podem remover a foto. Nada foi excluído.',
    };
  }
  const removal = await removeFacadePhotoConfirmed(client, params);
  if (removal.status === 'failed') return removal;

  // UPDATE idempotente (limpar vínculo já limpo é no-op); em deadlock a
  // transação reverteu, repetir não duplica efeito.
  const { result: unlink, exhaustedTransient } = await withTransientRetry(
    () =>
      client
        .from('doorbells')
        .update({ facade_photo_path: null }, { count: 'exact' })
        .eq('id', params.doorbellId),
    retry,
  );
  const { error, count } = unlink;
  if (error || !count) {
    logFailure('photo_unlink_failed', 'doorbell_update');
    return {
      status: 'failed',
      message: exhaustedTransient
        ? 'A foto foi removida, mas houve conflito temporário ao limpar o vínculo ' +
          'na campainha. Tente remover novamente em instantes para concluir.'
        : 'A foto foi removida do armazenamento, mas o vínculo na campainha não foi ' +
          'limpo. Tente remover novamente para concluir.',
    };
  }
  return { status: 'removed' };
}

export type DeleteDoorbellResult =
  | { status: 'deleted'; photoRemoved: boolean; message: string }
  | { status: 'failed'; photoRemoved: boolean; message: string };

/**
 * Exclui a campainha removendo a foto antes (enquanto o usuário ainda
 * é proprietário). Ver o cabeçalho do módulo para as falhas parciais.
 */
export async function deleteDoorbellWithPhoto(
  client: DoorbellDeleteClient,
  params: { doorbellId: string; photoPath: string | null; isOwner: boolean },
  retry: RetryOptions = {},
): Promise<DeleteDoorbellResult> {
  const { doorbellId, photoPath, isOwner } = params;
  if (!isOwner) {
    return {
      status: 'failed',
      photoRemoved: false,
      message: 'Somente proprietários podem excluir a campainha. Nada foi excluído.',
    };
  }

  let photoRemoved = false;
  if (photoPath) {
    const removal = await removeFacadePhotoConfirmed(client, {
      doorbellId,
      path: photoPath,
    });
    if (removal.status === 'failed') {
      return { status: 'failed', photoRemoved: false, message: removal.message };
    }
    photoRemoved = true;
  }

  // DELETE idempotente sob retry transitório: em 40P01/40001 a transação
  // reverteu (campainha intacta). 0 linhas sem erro é negação de RLS ou
  // já excluída por outra via — não repetimos nem afirmamos exclusão.
  const { result: deletion, exhaustedTransient } = await withTransientRetry(
    () =>
      client
        .from('doorbells')
        .delete({ count: 'exact' })
        .eq('id', doorbellId),
    retry,
  );
  const { error, count } = deletion;
  if (error || !count) {
    logFailure('doorbell_delete_failed', 'doorbell_delete');
    return {
      status: 'failed',
      photoRemoved,
      message: exhaustedTransient
        ? 'Houve conflito temporário com outra operação e a campainha não foi ' +
          'excluída' +
          (photoRemoved ? ' (a foto da fachada já foi removida)' : '') +
          '. Tente novamente em instantes.'
        : photoRemoved
          ? 'A foto da fachada foi removida, mas a campainha não foi excluída e ' +
            'continua ativa. Você pode tentar excluir novamente.'
          : 'Não foi possível excluir a campainha. Somente proprietários podem ' +
            'excluir a campainha.',
    };
  }
  return {
    status: 'deleted',
    photoRemoved,
    message: photoRemoved
      ? 'Campainha e foto da fachada excluídas.'
      : 'Campainha excluída.',
  };
}
