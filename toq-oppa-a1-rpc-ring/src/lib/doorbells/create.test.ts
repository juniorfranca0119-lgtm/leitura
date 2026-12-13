import { describe, expect, it, vi } from 'vitest';
import { createDoorbell, type DoorbellInsertClient, type PgErrorLike } from './create';
import type { Doorbell } from './validation';

const ID = '11111111-1111-4111-8111-111111111111';
const OWNER = '22222222-2222-4222-8222-222222222222';
const input = {
  title: 'Casa',
  address_line: 'Rua A, 123',
  status: 'active' as const,
  lat: -1.45,
  lng: -48.49,
  geofence_radius_m: 150,
  geofence_mode: 'soft' as const,
};
const doorbell = { id: ID, owner_id: OWNER, short_code: 'k7m2x9qa' } as Doorbell;

function mockClient(opts: {
  inserts: Array<{ error: PgErrorLike | null } | Error>;
  selects: Array<{ data: Doorbell | null; error: PgErrorLike | null }>;
}) {
  const insertRows: Record<string, unknown>[] = [];
  let selectCalls = 0;
  const client: DoorbellInsertClient = {
    from: () => ({
      insert: vi.fn(async (row: Record<string, unknown>) => {
        insertRows.push(row);
        const next = opts.inserts.shift() ?? { error: null };
        if (next instanceof Error) throw next;
        return next;
      }),
      select: () => ({
        eq: () => ({
          single: async () => {
            selectCalls += 1;
            return opts.selects.shift() ?? { data: null, error: { message: 'not found' } };
          },
        }),
      }),
    }),
  };
  return { client, insertRows, selectCount: () => selectCalls };
}

describe('createDoorbell (F1, Opção 2)', () => {
  it('insere sem RETURNING e busca pelo UUID gerado pelo cliente', async () => {
    const m = mockClient({ inserts: [{ error: null }], selects: [{ data: doorbell, error: null }] });
    const r = await createDoorbell(m.client, { id: ID, ownerId: OWNER, input });
    expect(r).toEqual({ status: 'created', doorbell });
    expect(m.insertRows).toHaveLength(1);
    expect(m.insertRows[0]).toMatchObject({ id: ID, owner_id: OWNER, title: 'Casa' });
    expect(m.insertRows[0]).not.toHaveProperty('short_code');
  });

  it('colisão de short_code repete com o mesmo id até conseguir', async () => {
    const collision = { error: { code: '23505', message: 'duplicate key short_code' } };
    const m = mockClient({
      inserts: [collision, collision, { error: null }],
      selects: [{ data: doorbell, error: null }],
    });
    const r = await createDoorbell(m.client, { id: ID, ownerId: OWNER, input });
    expect(r.status).toBe('created');
    expect(m.insertRows.map((row) => row.id)).toEqual([ID, ID, ID]);
  });

  it('colisão persistente de short_code para após 3 tentativas', async () => {
    const collision = { error: { code: '23505', message: 'short_code unique' } };
    const m = mockClient({ inserts: [collision, collision, collision, { error: null }], selects: [] });
    const r = await createDoorbell(m.client, { id: ID, ownerId: OWNER, input });
    expect(r.status).toBe('error');
    expect(m.insertRows).toHaveLength(3);
  });

  it('conflito de PK (dupla submissão) trata como já criada e busca', async () => {
    const m = mockClient({
      inserts: [{ error: { code: '23505', message: 'doorbells_pkey duplicate' } }],
      selects: [{ data: doorbell, error: null }],
    });
    const r = await createDoorbell(m.client, { id: ID, ownerId: OWNER, input });
    expect(r).toEqual({ status: 'created', doorbell });
  });

  it('erro de rede ambíguo: busca pelo id antes de repetir o INSERT', async () => {
    const m = mockClient({
      inserts: [new Error('fetch failed')],
      selects: [{ data: doorbell, error: null }],
    });
    const r = await createDoorbell(m.client, { id: ID, ownerId: OWNER, input });
    expect(r.status).toBe('created');
    expect(m.insertRows).toHaveLength(1);
  });

  it('erro ambíguo sem registro: repete o INSERT com o mesmo id', async () => {
    const m = mockClient({
      inserts: [new Error('timeout'), { error: null }],
      selects: [
        { data: null, error: { message: 'not found' } },
        { data: doorbell, error: null },
      ],
    });
    const r = await createDoorbell(m.client, { id: ID, ownerId: OWNER, input });
    expect(r.status).toBe('created');
    expect(m.insertRows.map((row) => row.id)).toEqual([ID, ID]);
  });

  it('INSERT ok mas SELECT vazio: criada, mas não carregada, sem apagar', async () => {
    const m = mockClient({
      inserts: [{ error: null }],
      selects: [{ data: null, error: { code: 'PGRST116', message: '0 rows' } }],
    });
    const r = await createDoorbell(m.client, { id: ID, ownerId: OWNER, input });
    expect(r.status).toBe('created_not_loaded');
    if (r.status === 'created_not_loaded') {
      expect(r.id).toBe(ID);
      expect(r.message).toContain('foi criada, mas não foi possível carregá-la');
      expect(r.message).toContain('não foi apagada');
    }
  });

  it('erro definitivo de RLS não repete', async () => {
    const m = mockClient({
      inserts: [{ error: { code: '42501', message: 'row-level security' } }],
      selects: [],
    });
    const r = await createDoorbell(m.client, { id: ID, ownerId: OWNER, input });
    expect(r.status).toBe('error');
    expect(m.insertRows).toHaveLength(1);
    expect(m.selectCount()).toBe(0);
  });

  it('validação local rejeita latitude fora do intervalo sem inserir', async () => {
    const m = mockClient({ inserts: [], selects: [] });
    const r = await createDoorbell(m.client, {
      id: ID,
      ownerId: OWNER,
      input: { ...input, lat: 999 },
    });
    expect(r.status).toBe('error');
    expect(m.insertRows).toHaveLength(0);
  });
});
