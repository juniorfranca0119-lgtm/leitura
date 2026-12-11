import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('server-only', () => ({}));

const USER = 'aaaaaaaa-1111-4111-8111-111111111111';
const UUID_RE = /[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/i;

const mocks = vi.hoisted(() => ({
  user: null as { id: string } | null,
  deps: null as unknown,
}));

vi.mock('@/lib/supabase/server', () => ({
  supabaseServer: async () => ({
    auth: { getUser: async () => ({ data: { user: mocks.user } }) },
  }),
}));

vi.mock('@/lib/account/server-deps', () => ({
  accountDeletionDeps: () => mocks.deps,
}));

import { POST as cancelPOST } from './cancel-preparation/route';
import type { DeleteAccountDeps } from '@/lib/account/delete-account';

function makeDeps(): DeleteAccountDeps {
  return {
    preview: vi.fn(async () => ({ data: null, error: null })),
    prepare: vi.fn(async () => ({ data: null, error: null })),
    deleteAuthUser: vi.fn(async () => ({ error: null })),
    cancelPreparation: vi.fn(async () => ({ data: true, error: null })),
    successorDisplayNames: vi.fn(async () => new Map()),
    sleep: vi.fn(async () => {}),
  } as DeleteAccountDeps;
}

function rawReq(body: string, contentType: string): Request {
  return new Request('http://localhost/api/account/cancel-preparation', {
    method: 'POST',
    headers: { 'content-type': contentType },
    body,
  });
}

async function assertSafe(res: Response, status: number) {
  expect(res.status).toBe(status);
  const text = await res.text();
  const json = JSON.parse(text) as Record<string, unknown>;
  for (const forbidden of ['doorbell_id', 'successor_user_id', 'user_id', USER, 'service_role']) {
    expect(text).not.toContain(forbidden);
  }
  expect(text).not.toMatch(UUID_RE);
  return json;
}

function cancelSpy() {
  return (mocks.deps as DeleteAccountDeps).cancelPreparation as ReturnType<typeof vi.fn>;
}

beforeEach(() => {
  mocks.user = { id: USER };
  mocks.deps = makeDeps();
});

describe('cancel-preparation — validação estrita do Content-Type', () => {
  it('application/json: aceito, RPC chamada uma vez', async () => {
    const json = await assertSafe(await cancelPOST(rawReq('{}', 'application/json')), 200);
    expect(json.cancelled).toBe(true);
    expect(cancelSpy()).toHaveBeenCalledTimes(1);
    expect(cancelSpy()).toHaveBeenCalledWith(USER);
  });

  it('application/json; charset=utf-8: aceito', async () => {
    const json = await assertSafe(
      await cancelPOST(rawReq('{}', 'application/json; charset=utf-8')),
      200,
    );
    expect(json.cancelled).toBe(true);
    expect(cancelSpy()).toHaveBeenCalledTimes(1);
  });

  it('application/json; charset="utf-8": aceito', async () => {
    const json = await assertSafe(
      await cancelPOST(rawReq('{}', 'application/json; charset="utf-8"')),
      200,
    );
    expect(json.cancelled).toBe(true);
    expect(cancelSpy()).toHaveBeenCalledTimes(1);
  });

  it('application/problem+json; charset=utf-8: aceito', async () => {
    const json = await assertSafe(
      await cancelPOST(rawReq('{}', 'application/problem+json; charset=utf-8')),
      200,
    );
    expect(json.cancelled).toBe(true);
    expect(cancelSpy()).toHaveBeenCalledTimes(1);
  });

  it('application/problem+json: aceito (sufixo +json válido)', async () => {
    const json = await assertSafe(
      await cancelPOST(rawReq('{}', 'application/problem+json')),
      200,
    );
    expect(json.cancelled).toBe(true);
    expect(cancelSpy()).toHaveBeenCalledTimes(1);
  });

  it('case-insensitive e espaços ao redor do ;: aceito', async () => {
    await assertSafe(await cancelPOST(rawReq('{}', 'Application/JSON ; Charset=UTF-8')), 200);
    expect(cancelSpy()).toHaveBeenCalledTimes(1);
  });

  it('application/jsonp: 400 e RPC não chamada', async () => {
    const json = await assertSafe(await cancelPOST(rawReq('{}', 'application/jsonp')), 400);
    expect(json.error).toMatchObject({ code: 'INVALID_INPUT' });
    expect(cancelSpy()).not.toHaveBeenCalled();
  });

  it('text/json: 400 e RPC não chamada', async () => {
    await assertSafe(await cancelPOST(rawReq('{}', 'text/json')), 400);
    expect(cancelSpy()).not.toHaveBeenCalled();
  });

  it('application/xml: 400 e RPC não chamada', async () => {
    await assertSafe(await cancelPOST(rawReq('{}', 'application/xml')), 400);
    expect(cancelSpy()).not.toHaveBeenCalled();
  });

  it('parâmetros desconhecidos, duplicados ou charset não UTF-8: 400 sem RPC', async () => {
    for (const contentType of [
      'application/json; foo=bar',
      'application/json; charset=utf-8; charset=utf-8',
      'application/json; charset=banana',
      'application/json; charset="latin-1"',
      'application/json; charset="utf-8',
      'application/json; charset=utf-8; foo=bar',
      'application/problem+json; charset="utf-8"',
      'application/problem+json; foo=bar',
      'application/problem+json; charset=utf-8; charset=utf-8',
    ]) {
      await assertSafe(await cancelPOST(rawReq('{}', contentType)), 400);
    }
    expect(cancelSpy()).not.toHaveBeenCalled();
  });

  it('tipos MIME malformados: 400 e RPC não chamada', async () => {
    for (const contentType of [
      'applicationjson',
      'application/',
      '/json',
      'application//json',
      'application/+json',
      'application/json+extra',
      'application/json;charset',
      'application/json; =utf-8',
      'application / json',
      'json',
    ]) {
      await assertSafe(await cancelPOST(rawReq('{}', contentType)), 400);
    }
    expect(cancelSpy()).not.toHaveBeenCalled();
  });

  it('JSON malformado com application/json: 400 e RPC não chamada (reconfirmação)', async () => {
    await assertSafe(await cancelPOST(rawReq('{invalido', 'application/json')), 400);
    await assertSafe(await cancelPOST(rawReq('{}lixo', 'application/problem+json')), 400);
    expect(cancelSpy()).not.toHaveBeenCalled();
  });
});
