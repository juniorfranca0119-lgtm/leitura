import 'server-only';

import {
  NEUTRAL_SUCCESSOR,
  safeSuccessorDisplayName,
  type DeleteAccountDeps,
} from './delete-account';
import { supabaseAdmin } from '../supabase/admin';

/**
 * Dependências servidor das rotas de exclusão/cancelamento de conta.
 * service_role fica somente aqui; ao navegador vai apenas o DTO seguro.
 * As RPCs dependem da candidata 0003 (não aplicada): sem ela, as
 * chamadas falham e as rotas respondem erro seguro, sem excluir nada.
 */
export function accountDeletionDeps(): DeleteAccountDeps {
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
    cancelPreparation: async (userId) => {
      const { data, error } = await admin.rpc(
        'toq_cancel_account_deletion_preparation',
        { p_user: userId },
      );
      return { data: typeof data === 'boolean' ? data : null, error };
    },
    deleteAuthUser: async (userId) => {
      const { error } = await admin.auth.admin.deleteUser(userId);
      return { error };
    },
    successorDisplayNames: async (userIds) => {
      // Somente display_name sai do servidor; nenhum outro dado do perfil.
      const { data, error } = await admin
        .from('profiles')
        .select('id, display_name')
        .in('id', userIds);
      const names = new Map<string, string>();
      if (error || !data) return names;
      for (const row of data as { id: string; display_name: string | null }[]) {
        // display_name é campo livre: validar antes de qualquer saída.
        // E-mail/telefone/UUID/inválido viram identificação neutra.
        const safe = safeSuccessorDisplayName(row.display_name);
        if (safe !== NEUTRAL_SUCCESSOR) names.set(row.id, safe);
      }
      return names;
    },
  };
}
