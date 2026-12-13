import 'server-only';
import { createClient, type SupabaseClient } from '@supabase/supabase-js';
import { supabaseAdminEnv } from '../env';

let client: SupabaseClient | null = null;

/**
 * Cliente com service role: ignora RLS. Usar SOMENTE em rotas de servidor,
 * sempre validando antes quem está chamando e o que pode fazer.
 */
export function supabaseAdmin(): SupabaseClient {
  if (client) return client;
  const e = supabaseAdminEnv();
  client = createClient(e.NEXT_PUBLIC_SUPABASE_URL, e.SUPABASE_SERVICE_ROLE_KEY, {
    auth: { persistSession: false, autoRefreshToken: false },
  });
  return client;
}
