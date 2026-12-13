import { NextResponse } from 'next/server';
import { z } from 'zod';
import {
  deleteAccount,
  previewAccountDeletion,
  resolveSuccessorDisplayNames,
  toSafeAccountDeletionPlan,
  type DeleteAccountDeps,
  type DeleteAccountResult,
} from '@/lib/account/delete-account';
import { accountDeletionDeps } from '@/lib/account/server-deps';
import { supabaseServer } from '@/lib/supabase/server';

export const runtime = 'nodejs';
export const dynamic = 'force-dynamic';

/**
 * Exclusão da própria conta com transferência de propriedade.
 * Depende da migration candidata 0003 revisada (ainda NÃO aplicada):
 * sem ela, as RPCs não existem e a rota responde erro sem excluir nada.
 *
 * Privacidade: o userId vem somente da sessão autenticada e a resposta
 * é um DTO seguro mínimo — nunca doorbell_id, successor_user_id, user_id, UUID interno, plano bruto da RPC,
 * e-mail, telefone, token ou detalhe interno de erro de banco.
 */
const bodySchema = z.discriminatedUnion('action', [
  z.object({ action: z.literal('preview') }).strict(),
  z.object({ action: z.literal('delete'), confirm: z.literal(true) }).strict(),
]);

async function respond(deps: DeleteAccountDeps, result: DeleteAccountResult) {
  switch (result.status) {
    case 'preview': {
      const names = await resolveSuccessorDisplayNames(deps, result.plan);
      return NextResponse.json({
        ok: true,
        plan: toSafeAccountDeletionPlan(result.plan, names),
      });
    }
    case 'deleted': {
      const names = await resolveSuccessorDisplayNames(deps, result.plan);
      return NextResponse.json({
        ok: true,
        deleted: true,
        plan: toSafeAccountDeletionPlan(result.plan, names),
      });
    }
    case 'blocked': {
      const names = await resolveSuccessorDisplayNames(deps, result.plan);
      const safe = toSafeAccountDeletionPlan(result.plan, names);
      return NextResponse.json(
        {
          error: {
            code: 'ACCOUNT_DELETION_BLOCKED',
            message:
              'Exclua estas campainhas ou adicione um membro elegível antes de excluir a conta.',
          },
          blocked: safe.doorbells.filter((d) => d.blocked),
        },
        { status: 409 },
      );
    }
    case 'prepared_but_account_not_deleted':
      return NextResponse.json(
        {
          error: {
            code: 'ACCOUNT_NOT_DELETED',
            message:
              'A propriedade já foi transferida, mas a conta não foi excluída. Tente novamente.',
          },
          retryable: true,
        },
        { status: 502 },
      );
    case 'error':
      return NextResponse.json(
        {
          error: {
            code: 'INTERNAL',
            message: 'Não foi possível concluir agora. Tente novamente.',
          },
          retryable: result.retryable,
        },
        { status: 500 },
      );
  }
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

  const parsed = bodySchema.safeParse(await req.json().catch(() => null));
  if (!parsed.success) {
    return NextResponse.json(
      { error: { code: 'INVALID_INPUT', message: 'Dados inválidos.' } },
      { status: 400 },
    );
  }

  const deps = accountDeletionDeps();
  const result =
    parsed.data.action === 'preview'
      ? await previewAccountDeletion(deps, user.id)
      : await deleteAccount(deps, user.id);
  return respond(deps, result);
}
