import { NextResponse } from 'next/server';
import { z } from 'zod';
import {
  deleteAccount,
  previewAccountDeletion,
  type DeleteAccountDeps,
  type DeleteAccountResult,
} from '@/lib/account/delete-account';
import { supabaseAdmin } from '@/lib/supabase/admin';
import { supabaseServer } from '@/lib/supabase/server';

export const runtime = 'nodejs';
export const dynamic = 'force-dynamic';

/**
 * Exclusão da própria conta com transferência de propriedade.
 * Depende da migration candidata 0003 revisada (ainda NÃO aplicada):
 * sem ela, as RPCs não existem e a rota responde erro sem excluir nada.
 *
 * O userId vem somente da sessão autenticada. service_role fica no
 * servidor; nada aqui é exposto ao navegador além do plano da própria
 * conta (ids/títulos das próprias campainhas e ação necessária).
 */
const bodySchema = z.discriminatedUnion('action', [
  z.object({ action: z.literal('preview') }),
  z.object({ action: z.literal('delete'), confirm: z.literal(true) }),
]);

function deps(): DeleteAccountDeps {
  const admin = supabaseAdmin();
  return {
    preview: async (userId) => {
      const { data, error } = await admin.rpc('toq_account_deletion_preview', {
        p_user: userId,
      });
      return { data, error };
    },
    prepare: async (userId) => {
      const { data, error } = await admin.rpc('toq_prepare_account_deletion', {
        p_user: userId,
      });
      return { data, error };
    },
    deleteAuthUser: async (userId) => {
      const { error } = await admin.auth.admin.deleteUser(userId);
      return { error };
    },
  };
}

function respond(result: DeleteAccountResult) {
  switch (result.status) {
    case 'preview':
      return NextResponse.json({ ok: true, plan: result.plan });
    case 'deleted':
      return NextResponse.json({ ok: true, deleted: true, plan: result.plan });
    case 'blocked':
      return NextResponse.json(
        {
          error: {
            code: 'ACCOUNT_DELETION_BLOCKED',
            message:
              'Exclua estas campainhas ou adicione um membro elegível antes de excluir a conta.',
          },
          blocked: result.blocked.map((d) => ({
            doorbell_id: d.doorbell_id,
            title: d.title,
          })),
        },
        { status: 409 },
      );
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

  const result =
    parsed.data.action === 'preview'
      ? await previewAccountDeletion(deps(), user.id)
      : await deleteAccount(deps(), user.id);
  return respond(result);
}
