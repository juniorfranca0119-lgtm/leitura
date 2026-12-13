/**
 * Foto da fachada — bucket privado `facades`, convenção de caminho
 * `<doorbell_id>/<arquivo>` (políticas Storage da 0001 revisada:
 * leitura para membros, escrita somente para proprietários).
 * Exibição somente por URL assinada de curta duração.
 */

export const FACADE_BUCKET = 'facades';
export const MAX_PHOTO_BYTES = 5 * 1024 * 1024;
export const SIGNED_URL_SECONDS = 3600;

const ALLOWED_TYPES: Record<string, string> = {
  'image/jpeg': 'jpg',
  'image/png': 'png',
  'image/webp': 'webp',
};

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export function isUuid(value: string): boolean {
  return UUID_RE.test(value);
}

export type PhotoValidation =
  | { ok: true; extension: string }
  | { ok: false; message: string };

export function validatePhotoFile(file: { type: string; size: number }): PhotoValidation {
  const extension = ALLOWED_TYPES[file.type];
  if (!extension) {
    return { ok: false, message: 'Envie uma imagem JPEG, PNG ou WebP.' };
  }
  if (file.size <= 0) {
    return { ok: false, message: 'O arquivo está vazio.' };
  }
  if (file.size > MAX_PHOTO_BYTES) {
    return { ok: false, message: 'A foto deve ter no máximo 5 MB.' };
  }
  return { ok: true, extension };
}

/**
 * Monta o caminho a partir do id da campainha (vindo do banco, nunca de
 * texto digitado) e valida o formato final.
 */
export function buildFacadePath(doorbellId: string, extension: string, stamp: number): string {
  if (!isUuid(doorbellId)) throw new Error('Identificador de campainha inválido.');
  if (!/^(jpg|png|webp)$/.test(extension)) throw new Error('Extensão de imagem inválida.');
  return `${doorbellId}/facade-${stamp}.${extension}`;
}

/** O caminho precisa pertencer exatamente a esta campainha. */
export function isFacadePathFor(path: string, doorbellId: string): boolean {
  if (!isUuid(doorbellId)) return false;
  if (path.includes('..') || path.includes('\\') || path.startsWith('/')) return false;
  const [folder, file, ...rest] = path.split('/');
  return folder === doorbellId && Boolean(file) && rest.length === 0;
}

export interface SignedUrlClient {
  storage: {
    from(bucket: string): {
      createSignedUrl(
        path: string,
        expiresIn: number,
      ): PromiseLike<{ data: { signedUrl: string } | null; error: { message: string } | null }>;
    };
  };
}

/** URL assinada curta; recusa caminho de outra campainha. */
export async function facadeSignedUrl(
  client: SignedUrlClient,
  params: { doorbellId: string; path: string | null },
): Promise<string | null> {
  if (!params.path || !isFacadePathFor(params.path, params.doorbellId)) return null;
  const { data, error } = await client.storage
    .from(FACADE_BUCKET)
    .createSignedUrl(params.path, SIGNED_URL_SECONDS);
  if (error || !data) return null;
  return data.signedUrl;
}
