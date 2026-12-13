import 'server-only';
import { createServerClient, type CookieOptions } from '@supabase/ssr';
import { cookies } from 'next/headers';
import { supabasePublicEnv } from '../env';

/** Cliente do morador logado (cookies de sessão). Respeita RLS. */
export async function supabaseServer() {
  const cookieStore = await cookies();
  const e = supabasePublicEnv();

  return createServerClient(e.NEXT_PUBLIC_SUPABASE_URL, e.NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY, {
    cookies: {
      getAll: () => cookieStore.getAll(),
      setAll: (list: { name: string; value: string; options: CookieOptions }[]) => {
        try {
          list.forEach(({ name, value, options }) => cookieStore.set(name, value, options));
        } catch {
          // Chamado em Server Component: o middleware renova a sessão.
        }
      },
    },
  });
}
