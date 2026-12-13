import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

// Mocks compartilhados entre as reimportações de `./push` (que guarda
// `configured` / `pushDisabled` em nível de módulo e por isso precisa ser
// recarregado a cada teste com `vi.resetModules()`).
const mocks = vi.hoisted(() => ({
  setVapidDetails: vi.fn(),
  sendNotification: vi.fn(),
  supabaseAdmin: vi.fn(),
  vapidEnv: vi.fn(),
  deleteIn: vi.fn(),
}));

vi.mock('server-only', () => ({}));
vi.mock('web-push', () => ({
  default: {
    setVapidDetails: mocks.setVapidDetails,
    sendNotification: mocks.sendNotification,
  },
}));
vi.mock('./env', () => ({ vapidEnv: mocks.vapidEnv }));
vi.mock('./supabase/admin', () => ({ supabaseAdmin: mocks.supabaseAdmin }));

type Member = { user_id: string };
type Sub = { id: string; endpoint: string; p256dh: string; auth: string };

function makeDb(members: Member[], subs: Sub[]) {
  return {
    from: (table: string) => {
      if (table === 'doorbell_members') {
        return {
          select: () => ({
            eq: async () => ({ data: members }),
            in: async () => ({ data: members }),
          }),
        };
      }
      return {
        select: () => ({
          eq: async () => ({ data: subs }),
          in: async () => ({ data: subs }),
        }),
        delete: () => ({ in: mocks.deleteIn }),
      };
    },
  };
}

const PAYLOAD = { ringId: 'ring-teste', doorbellTitle: 'Porta teste', visitorRole: 'visitor' } as const;
const MEMBERS: Member[] = [{ user_id: 'user-1' }];
const SUBS: Sub[] = [
  { id: 'sub-1', endpoint: 'https://exemplo.com/1', p256dh: 'p1', auth: 'a1' },
  { id: 'sub-2', endpoint: 'https://exemplo.com/2', p256dh: 'p2', auth: 'a2' },
];

const VAPID_OK = {
  VAPID_SUBJECT: 'mailto:teste@exemplo.com',
  NEXT_PUBLIC_VAPID_PUBLIC_KEY: 'vapid-publica-teste',
  VAPID_PRIVATE_KEY: 'vapid-privada-teste',
};

function vapidMissing() {
  mocks.vapidEnv.mockImplementation(() => {
    throw new Error('Variáveis de ambiente inválidas ou ausentes: VAPID_PRIVATE_KEY');
  });
}

async function loadPush() {
  vi.resetModules();
  return import('./push');
}

beforeEach(() => {
  vi.clearAllMocks();
  vi.resetModules();
  mocks.deleteIn.mockResolvedValue({});
  mocks.sendNotification.mockResolvedValue(undefined);
  vi.stubEnv('NODE_ENV', 'test');
});

afterEach(() => {
  vi.unstubAllEnvs();
});

describe('notifyDoorbellMembers — estados de Push', () => {
  it('VAPID ausente em dev retorna not_configured, sem consultar o banco', async () => {
    vapidMissing();
    const { notifyDoorbellMembers } = await loadPush();
    const result = await notifyDoorbellMembers('doorbell-teste', PAYLOAD);
    expect(result).toEqual({ sent: 0, failed: 0, status: 'not_configured', reason: 'VAPID_NOT_CONFIGURED' });
    expect(mocks.supabaseAdmin).not.toHaveBeenCalled();
    expect(mocks.sendNotification).not.toHaveBeenCalled();
  });

  it('VAPID ausente em produção retorna not_configured', async () => {
    vi.stubEnv('NODE_ENV', 'production');
    vapidMissing();
    const { notifyDoorbellMembers } = await loadPush();
    const result = await notifyDoorbellMembers('doorbell-teste', PAYLOAD);
    expect(result.status).toBe('not_configured');
    expect(result.reason).toBe('VAPID_NOT_CONFIGURED');
    expect(mocks.sendNotification).not.toHaveBeenCalled();
  });

  it('sem membros retorna no_recipients', async () => {
    mocks.vapidEnv.mockReturnValue(VAPID_OK);
    mocks.supabaseAdmin.mockReturnValue(makeDb([], SUBS));
    const { notifyDoorbellMembers } = await loadPush();
    const result = await notifyDoorbellMembers('doorbell-teste', PAYLOAD);
    expect(result).toEqual({ sent: 0, failed: 0, status: 'no_recipients' });
    expect(mocks.sendNotification).not.toHaveBeenCalled();
  });

  it('sem assinaturas retorna no_recipients', async () => {
    mocks.vapidEnv.mockReturnValue(VAPID_OK);
    mocks.supabaseAdmin.mockReturnValue(makeDb(MEMBERS, []));
    const { notifyDoorbellMembers } = await loadPush();
    const result = await notifyDoorbellMembers('doorbell-teste', PAYLOAD);
    expect(result).toEqual({ sent: 0, failed: 0, status: 'no_recipients' });
    expect(mocks.sendNotification).not.toHaveBeenCalled();
  });

  it('envio aceito retorna accepted, sem afirmar recebimento no dispositivo', async () => {
    mocks.vapidEnv.mockReturnValue(VAPID_OK);
    mocks.supabaseAdmin.mockReturnValue(makeDb(MEMBERS, SUBS));
    const { notifyDoorbellMembers } = await loadPush();
    const result = await notifyDoorbellMembers('doorbell-teste', PAYLOAD);
    expect(result).toEqual({ sent: 2, failed: 0, status: 'accepted' });
    expect(mocks.sendNotification).toHaveBeenCalledTimes(2);
  });

  it('envio parcial retorna partial', async () => {
    mocks.vapidEnv.mockReturnValue(VAPID_OK);
    mocks.supabaseAdmin.mockReturnValue(makeDb(MEMBERS, SUBS));
    mocks.sendNotification.mockImplementation((sub: { endpoint: string }) => {
      if (sub.endpoint === 'https://exemplo.com/2') {
        const err = new Error('falhou') as Error & { statusCode?: number };
        err.statusCode = 500;
        throw err;
      }
      return undefined;
    });
    const { notifyDoorbellMembers } = await loadPush();
    const result = await notifyDoorbellMembers('doorbell-teste', PAYLOAD);
    expect(result).toEqual({ sent: 1, failed: 1, status: 'partial', reason: 'PUSH_PARTIAL_FAILURE' });
  });

  it('todas as tentativas falhando retornam error', async () => {
    mocks.vapidEnv.mockReturnValue(VAPID_OK);
    mocks.supabaseAdmin.mockReturnValue(makeDb(MEMBERS, SUBS));
    const err = new Error('falhou') as Error & { statusCode?: number };
    err.statusCode = 500;
    mocks.sendNotification.mockRejectedValue(err);
    const { notifyDoorbellMembers } = await loadPush();
    const result = await notifyDoorbellMembers('doorbell-teste', PAYLOAD);
    expect(result).toEqual({ sent: 0, failed: 2, status: 'error', reason: 'PUSH_SEND_FAILED' });
  });

  it('erro inesperado no banco retorna error, sem lançar', async () => {
    mocks.vapidEnv.mockReturnValue(VAPID_OK);
    mocks.supabaseAdmin.mockImplementation(() => {
      throw new Error('banco indisponível');
    });
    const { notifyDoorbellMembers } = await loadPush();
    const result = await notifyDoorbellMembers('doorbell-teste', PAYLOAD);
    expect(result).toEqual({ sent: 0, failed: 0, status: 'error', reason: 'PUSH_UNEXPECTED_ERROR' });
  });
});
