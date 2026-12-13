import 'server-only';
import { z } from 'zod';

/**
 * Validação preguiçosa por serviço (Opção A).
 *
 * Cada serviço valida somente suas próprias variáveis, somente no momento
 * em que é utilizado. A ausência de variáveis de um serviço futuro (ex.:
 * LiveKit) não impede a inicialização de funcionalidades independentes
 * (ex.: cliente Supabase, hash de IP).
 *
 * Regras mantidas:
 * - `server-only`: este módulo e todos os que o importam são só servidor.
 * - Nenhum segredo tem prefixo `NEXT_PUBLIC_` e nenhum vai para o frontend.
 * - Sem valores padrão ou fictícios para segredos; `min(1)` / `min(16)` mantidos.
 * - Falha fechada: se o serviço for usado e suas variáveis faltarem, lança
 *   erro com os nomes das variáveis ausentes, sem seguir em frente.
 */

const supabasePublicSchema = z.object({
  NEXT_PUBLIC_SUPABASE_URL: z.string().url(),
  NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY: z.string().min(1),
});

const supabaseAdminSchema = z.object({
  NEXT_PUBLIC_SUPABASE_URL: z.string().url(),
  SUPABASE_SERVICE_ROLE_KEY: z.string().min(1),
});

const ipSaltSchema = z.object({
  IP_HASH_SALT: z.string().min(16),
});

const vapidSchema = z.object({
  VAPID_SUBJECT: z.string().min(1),
  NEXT_PUBLIC_VAPID_PUBLIC_KEY: z.string().min(1),
  VAPID_PRIVATE_KEY: z.string().min(1),
});

const livekitSchema = z.object({
  NEXT_PUBLIC_LIVEKIT_URL: z.string().min(1),
  LIVEKIT_API_KEY: z.string().min(1),
  LIVEKIT_API_SECRET: z.string().min(1),
});

const turnstileSiteSchema = z.object({
  // Chave pública do widget; usada pela UI futura. Opcional por enquanto.
  NEXT_PUBLIC_TURNSTILE_SITE_KEY: z.string().optional(),
});

const appUrlSchema = z.object({
  // Hoje não é usada em `src/`; opcional até que uma funcionalidade precise dela.
  NEXT_PUBLIC_APP_URL: z.string().url().optional(),
});

export type SupabasePublicEnv = z.infer<typeof supabasePublicSchema>;
export type SupabaseAdminEnv = z.infer<typeof supabaseAdminSchema>;
export type IpSaltEnv = z.infer<typeof ipSaltSchema>;
export type VapidEnv = z.infer<typeof vapidSchema>;
export type LivekitEnv = z.infer<typeof livekitSchema>;
export type TurnstileSiteEnv = z.infer<typeof turnstileSiteSchema>;
export type AppUrlEnv = z.infer<typeof appUrlSchema>;

function parseOrThrow<T extends z.ZodTypeAny>(schema: T, source: NodeJS.ProcessEnv): z.infer<T> {
  const parsed = schema.safeParse(source);
  if (!parsed.success) {
    const missing = parsed.error.issues.map((i) => i.path.join('.')).join(', ');
    throw new Error(`Variáveis de ambiente inválidas ou ausentes: ${missing}`);
  }
  return parsed.data;
}

let cachedSupabasePublic: SupabasePublicEnv | null = null;
let cachedSupabaseAdmin: SupabaseAdminEnv | null = null;
let cachedIpSalt: IpSaltEnv | null = null;
let cachedVapid: VapidEnv | null = null;
let cachedLivekit: LivekitEnv | null = null;
let cachedTurnstileSite: TurnstileSiteEnv | null = null;
let cachedAppUrl: AppUrlEnv | null = null;

/** Supabase público (cliente do morador, com RLS). Só URL + Publishable Key. */
export function supabasePublicEnv(): SupabasePublicEnv {
  if (cachedSupabasePublic) return cachedSupabasePublic;
  cachedSupabasePublic = parseOrThrow(supabasePublicSchema, process.env);
  return cachedSupabasePublic;
}

/** Supabase admin (service role, só servidor). Só URL + service_role. */
export function supabaseAdminEnv(): SupabaseAdminEnv {
  if (cachedSupabaseAdmin) return cachedSupabaseAdmin;
  cachedSupabaseAdmin = parseOrThrow(supabaseAdminSchema, process.env);
  return cachedSupabaseAdmin;
}

/** Salt do hash de IP. Só IP_HASH_SALT. */
export function ipSaltEnv(): IpSaltEnv {
  if (cachedIpSalt) return cachedIpSalt;
  cachedIpSalt = parseOrThrow(ipSaltSchema, process.env);
  return cachedIpSalt;
}

/** Web Push. Só VAPID_SUBJECT + chave pública + chave privada. */
export function vapidEnv(): VapidEnv {
  if (cachedVapid) return cachedVapid;
  cachedVapid = parseOrThrow(vapidSchema, process.env);
  return cachedVapid;
}

/** LiveKit. Só URL + chave + segredo. Validar somente na geração do token. */
export function livekitEnv(): LivekitEnv {
  if (cachedLivekit) return cachedLivekit;
  cachedLivekit = parseOrThrow(livekitSchema, process.env);
  return cachedLivekit;
}

/** Site key pública do Turnstile, para a UI futura. Opcional. */
export function turnstileSiteEnv(): TurnstileSiteEnv {
  if (cachedTurnstileSite) return cachedTurnstileSite;
  cachedTurnstileSite = parseOrThrow(turnstileSiteSchema, process.env);
  return cachedTurnstileSite;
}

/** URL pública da aplicação. Opcional; hoje não é usada em `src/`. */
export function appUrlEnv(): AppUrlEnv {
  if (cachedAppUrl) return cachedAppUrl;
  cachedAppUrl = parseOrThrow(appUrlSchema, process.env);
  return cachedAppUrl;
}
