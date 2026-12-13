import { beforeEach, describe, expect, it, vi } from 'vitest';

// `src/lib/env.ts` importa `server-only`, que lança erro fora do servidor
// Next.js. No Vitest, o módulo é substituído por um vazio.
vi.mock('server-only', () => ({}));

const ALL_VARS = [
  'NEXT_PUBLIC_APP_URL',
  'NEXT_PUBLIC_SUPABASE_URL',
  'NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY',
  'SUPABASE_SERVICE_ROLE_KEY',
  'NEXT_PUBLIC_VAPID_PUBLIC_KEY',
  'VAPID_PRIVATE_KEY',
  'VAPID_SUBJECT',
  'NEXT_PUBLIC_LIVEKIT_URL',
  'LIVEKIT_API_KEY',
  'LIVEKIT_API_SECRET',
  'IP_HASH_SALT',
  'UPSTASH_REDIS_REST_URL',
  'UPSTASH_REDIS_REST_TOKEN',
  'TURNSTILE_SECRET_KEY',
  'NEXT_PUBLIC_TURNSTILE_SITE_KEY',
] as const;

function setEnv(vars: Partial<Record<string, string>>) {
  for (const name of ALL_VARS) {
    delete process.env[name];
  }
  for (const [name, value] of Object.entries(vars)) {
    process.env[name] = value;
  }
}

async function loadEnv() {
  vi.resetModules();
  return import('./env');
}

const SUPABASE_URL = 'https://exemplo.supabase.co';
const PUBLISHABLE_KEY = 'chave-publicavel-teste';
const SERVICE_ROLE_KEY = 'service-role-teste';
const SALT = '0123456789abcdef0123456789abcdef';
const VAPID = {
  VAPID_SUBJECT: 'mailto:teste@exemplo.com',
  NEXT_PUBLIC_VAPID_PUBLIC_KEY: 'vapid-publica-teste',
  VAPID_PRIVATE_KEY: 'vapid-privada-teste',
};
const LIVEKIT = {
  NEXT_PUBLIC_LIVEKIT_URL: 'wss://teste.livekit.cloud',
  LIVEKIT_API_KEY: 'livekit-chave-teste',
  LIVEKIT_API_SECRET: 'livekit-segredo-teste',
};

beforeEach(() => {
  vi.resetModules();
  setEnv({});
});

describe('validação preguiçosa por serviço', () => {
  it('Supabase público funciona sem LiveKit, VAPID e service_role', async () => {
    setEnv({ NEXT_PUBLIC_SUPABASE_URL: SUPABASE_URL, NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY: PUBLISHABLE_KEY });
    const mod = await loadEnv();
    const e = mod.supabasePublicEnv();
    expect(e.NEXT_PUBLIC_SUPABASE_URL).toBe(SUPABASE_URL);
    expect(e.NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY).toBe(PUBLISHABLE_KEY);
  });

  it('Supabase público falha fechado sem a Publishable Key', async () => {
    setEnv({ NEXT_PUBLIC_SUPABASE_URL: SUPABASE_URL });
    const mod = await loadEnv();
    expect(() => mod.supabasePublicEnv()).toThrow('NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY');
  });

  it('Supabase admin funciona sem LiveKit e sem VAPID', async () => {
    setEnv({ NEXT_PUBLIC_SUPABASE_URL: SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY: SERVICE_ROLE_KEY });
    const mod = await loadEnv();
    const e = mod.supabaseAdminEnv();
    expect(e.SUPABASE_SERVICE_ROLE_KEY).toBe(SERVICE_ROLE_KEY);
  });

  it('Supabase admin falha fechado sem a service_role', async () => {
    setEnv({ NEXT_PUBLIC_SUPABASE_URL: SUPABASE_URL });
    const mod = await loadEnv();
    expect(() => mod.supabaseAdminEnv()).toThrow('SUPABASE_SERVICE_ROLE_KEY');
  });

  it('hash de IP funciona sem LiveKit, VAPID e Supabase', async () => {
    setEnv({ IP_HASH_SALT: SALT });
    const mod = await loadEnv();
    expect(mod.ipSaltEnv().IP_HASH_SALT).toBe(SALT);
  });

  it('hash de IP rejeita salt curto', async () => {
    setEnv({ IP_HASH_SALT: 'curto' });
    const mod = await loadEnv();
    expect(() => mod.ipSaltEnv()).toThrow('IP_HASH_SALT');
  });

  it('VAPID funciona sem LiveKit e sem Supabase', async () => {
    setEnv(VAPID);
    const mod = await loadEnv();
    expect(mod.vapidEnv().VAPID_PRIVATE_KEY).toBe(VAPID.VAPID_PRIVATE_KEY);
  });

  it('VAPID falha fechado sem a chave privada', async () => {
    setEnv({ VAPID_SUBJECT: VAPID.VAPID_SUBJECT, NEXT_PUBLIC_VAPID_PUBLIC_KEY: VAPID.NEXT_PUBLIC_VAPID_PUBLIC_KEY });
    const mod = await loadEnv();
    expect(() => mod.vapidEnv()).toThrow('VAPID_PRIVATE_KEY');
  });

  it('LiveKit falha quando suas variáveis faltam, mesmo com Supabase presente', async () => {
    setEnv({ NEXT_PUBLIC_SUPABASE_URL: SUPABASE_URL, NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY: PUBLISHABLE_KEY });
    const mod = await loadEnv();
    // Supabase continua funcionando: a ausência do LiveKit não o impede.
    expect(mod.supabasePublicEnv().NEXT_PUBLIC_SUPABASE_URL).toBe(SUPABASE_URL);
    // LiveKit, usado somente na geração do token, falha fechado.
    expect(() => mod.livekitEnv()).toThrow('LIVEKIT_API_KEY');
  });

  it('LiveKit funciona quando suas variáveis estão presentes', async () => {
    setEnv(LIVEKIT);
    const mod = await loadEnv();
    expect(mod.livekitEnv().LIVEKIT_API_KEY).toBe(LIVEKIT.LIVEKIT_API_KEY);
  });

  it('site key do Turnstile e URL da aplicação são opcionais', async () => {
    setEnv({});
    const mod = await loadEnv();
    expect(mod.turnstileSiteEnv().NEXT_PUBLIC_TURNSTILE_SITE_KEY).toBeUndefined();
    expect(mod.appUrlEnv().NEXT_PUBLIC_APP_URL).toBeUndefined();
  });

  it('site key do Turnstile é lida quando presente', async () => {
    setEnv({ NEXT_PUBLIC_TURNSTILE_SITE_KEY: 'site-key-teste' });
    const mod = await loadEnv();
    expect(mod.turnstileSiteEnv().NEXT_PUBLIC_TURNSTILE_SITE_KEY).toBe('site-key-teste');
  });
});
