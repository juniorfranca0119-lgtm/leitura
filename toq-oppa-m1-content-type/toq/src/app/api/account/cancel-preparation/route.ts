import { NextResponse } from 'next/server';
import { z } from 'zod';
import { cancelAccountDeletionPreparation } from '@/lib/account/delete-account';
import { accountDeletionDeps } from '@/lib/account/server-deps';
import { supabaseServer } from '@/lib/supabase/server';

export const runtime = 'nodejs';
export const dynamic = 'force-dynamic';

/**
 * Cancelamento da própria preparação pendente de exclusão de conta.
 * Depende da RPC da candidata 0003 (ainda NÃO aplicada): sem ela, a
 * resposta é erro seguro e nada é alterado.
 *
 * O usuário é identificado somente pela sessão autenticada; nenhum
 * userId é aceito do corpo. service_role fica no servidor. Cancelar
 * remove a marca de preparação, mas não desfaz transferências já
 * confirmadas nem exclui a conta.
 */
const bodySchema = z.object({}).strict();

/** Token válido de tipo MIME (RFC 9110, tchar). */
const MIME_TOKEN = /^[!#$%&'*+\-.^_`|~0-9A-Za-z]+$/;

/**
 * Verificação estrita do Content-Type: o tipo MIME (antes dos
 * parâmetros) deve ser exatamente `application/json` ou um tipo válido
 * cujo subtipo termine em `+json` (ex.: `application/problem+json`).
 * Prefixos/substrings não bastam: `application/jsonp`, `text/json` e
 * tipos malformados são rejeitados. Parâmetros legítimos
 * (`charset=utf-8`) são aceitos; comparação é case-insensitive e
 * espaços ao redor do `;` são tolerados.
 */
function isJsonContentType(header: string | null): boolean {
  if (!header) return false;
  const [mediaType = '', ...parameters] = header.split(';');
  const mime = mediaType.trim().toLowerCase();
  const slash = mime.indexOf('/');
  if (slash <= 0 || slash !== mime.lastIndexOf('/')) return false;
  const type = mime.slice(0, slash);
  const subtype = mime.slice(slash + 1);
  if (!MIME_TOKEN.test(type) || !MIME_TOKEN.test(subtype)) return false;
  const isJson =
    mime === 'application/json' ||
    (subtype.endsWith('+json') && subtype.length > '+json'.length);
  if (!isJson) return false;
  // Parâmetros, quando presentes, devem ser nome=valor bem-formados.
  return parameters.every((parameter) => {
    const eq = parameter.indexOf('=');
    if (eq <= 0) return false;
    const name = parameter.slice(0, eq).trim().toLowerCase();
    const value = parameter.slice(eq + 1).trim();
    if (!MIME_TOKEN.test(name) || value === '') return false;
    return MIME_TOKEN.test(value) || /^"[^"\\\r\n]*"$/.test(value);
  });
}

export async function POST(req: Request) {
  const supabase = await supabaseServer();
  const {
    data: { user },
  } = await supabase.auth.getUser();
  if (!user) {
    return NextResponse.json(
      { error: { code: 'UNAUTHORIZED', message: 'Entre na sua conta para continuar.' } },
      { status: 401 },
    );
  }

  // Corpo: vazio (sem bytes) equivale a {}; qualquer byte presente exige
  // content-type JSON e JSON válido. JSON malformado é 400 e nunca vira
  // solicitação válida de cancelamento (a RPC não é chamada).
  const text = await req.text();
  let raw: unknown = {};
  if (text.trim() !== '') {
    if (!isJsonContentType(req.headers.get('content-type'))) {
      return NextResponse.json(
        { error: { code: 'INVALID_INPUT', message: 'Dados inválidos.' } },
        { status: 400 },
      );
    }
    try {
      raw = JSON.parse(text);
    } catch {
      return NextResponse.json(
        { error: { code: 'INVALID_INPUT', message: 'Dados inválidos.' } },
        { status: 400 },
      );
    }
  }
  if (!bodySchema.safeParse(raw).success) {
    return NextResponse.json(
      { error: { code: 'INVALID_INPUT', message: 'Dados inválidos.' } },
      { status: 400 },
    );
  }

  const result = await cancelAccountDeletionPreparation(accountDeletionDeps(), user.id);
  switch (result.status) {
    case 'cancelled':
      return NextResponse.json({ ok: true, cancelled: true, message: result.message });
    case 'not_found':
      return NextResponse.json({ ok: true, cancelled: false, message: result.message });
    case 'unavailable':
      return NextResponse.json(
        { error: { code: 'UNAVAILABLE', message: result.message }, retryable: false },
        { status: 503 },
      );
    case 'error':
      return NextResponse.json(
        { error: { code: 'INTERNAL', message: result.message }, retryable: result.retryable },
        { status: 500 },
      );
  }
}
