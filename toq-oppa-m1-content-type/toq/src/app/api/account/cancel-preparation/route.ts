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

/**
 * Política deliberadamente restrita para Content-Type desta rota:
 * aceita application/json e application/problem+json, opcionalmente
 * com um único charset=utf-8. Para application/json também aceita
 * charset="utf-8". Parâmetros desconhecidos/duplicados e qualquer
 * charset diferente são rejeitados; não implementamos um parser MIME
 * genérico porque esta rota não precisa dessa flexibilidade.
 */
function isJsonContentType(header: string | null): boolean {
  if (!header) return false;
  return /^\\s*(?:application\\/json(?:\\s*;\\s*charset\\s*=\\s*(?:utf-8|"utf-8"))?|application\\/problem\\+json(?:\\s*;\\s*charset\\s*=\\s*utf-8)?)\\s*$/i.test(header);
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
