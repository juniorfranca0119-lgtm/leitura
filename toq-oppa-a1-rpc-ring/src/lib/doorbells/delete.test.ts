import { describe, expect, it, vi } from 'vitest';
import {
  deleteDoorbellWithPhoto,
  removePhotoOnly,
  type DoorbellDeleteClient,
} from './delete';

const ID = '11111111-2222-3333-4444-555555555555';
const PATH = `${ID}/facade-1.jpg`;

/** Fake com estado: simula Storage + tabela doorbells e registra a ordem. */
function makeFake(opts: {
  photoPresent?: boolean;
  storageRemoveError?: boolean;
  storageRemoveDenied?: boolean;
  doorbellDeleteFails?: boolean;
  doorbellUpdateFails?: boolean;
} = {}) {
  const calls: string[] = [];
  const state = {
    photoPresent: opts.photoPresent ?? true,
    doorbellPresent: true,
    photoPath: PATH as string | null,
  };
  const client: DoorbellDeleteClient = {
    storage: {
      from: () => ({
        remove: async (paths: string[]) => {
          calls.push(`storage.remove:${paths[0]}`);
          if (opts.storageRemoveError) {
            return { data: null, error: { message: 'network' } };
          }
          if (opts.storageRemoveDenied || !state.photoPresent) {
            return { data: [], error: null };
          }
          state.photoPresent = false;
          return { data: [{ name: paths[0] as string }], error: null };
        },
        list: async () => {
          calls.push('storage.list');
          return {
            data: state.photoPresent ? [{ name: 'facade-1.jpg' }] : [],
            error: null,
          };
        },
      }),
    },
    from: () => ({
      delete: () => ({
        eq: async () => {
          calls.push('doorbells.delete');
          if (opts.doorbellDeleteFails) return { error: null, count: 0 };
          state.doorbellPresent = false;
          return { error: null, count: 1 };
        },
      }),
      update: () => ({
        eq: async () => {
          calls.push('doorbells.update');
          if (opts.doorbellUpdateFails) return { error: null, count: 0 };
          state.photoPath = null;
          return { error: null, count: 1 };
        },
      }),
    }),
  };
  return { client, calls, state };
}

describe('deleteDoorbellWithPhoto', () => {
  it('exclusão bem-sucedida: foto removida ANTES da campainha', async () => {
    const { client, calls, state } = makeFake();
    const result = await deleteDoorbellWithPhoto(client, {
      doorbellId: ID, photoPath: PATH, isOwner: true,
    });
    expect(result.status).toBe('deleted');
    expect(result.photoRemoved).toBe(true);
    expect(calls).toEqual([`storage.remove:${PATH}`, 'doorbells.delete']);
    expect(state.photoPresent).toBe(false);
    expect(state.doorbellPresent).toBe(false);
  });

  it('sem foto: exclui direto a campainha', async () => {
    const { client, calls } = makeFake();
    const result = await deleteDoorbellWithPhoto(client, {
      doorbellId: ID, photoPath: null, isOwner: true,
    });
    expect(result).toMatchObject({ status: 'deleted', photoRemoved: false });
    expect(calls).toEqual(['doorbells.delete']);
  });

  it('falha no Storage: aborta, campainha mantida, sem afirmar remoção', async () => {
    const { client, calls, state } = makeFake({ storageRemoveError: true });
    const result = await deleteDoorbellWithPhoto(client, {
      doorbellId: ID, photoPath: PATH, isOwner: true,
    });
    expect(result.status).toBe('failed');
    expect(result.photoRemoved).toBe(false);
    expect(result.message).toContain('Nada foi excluído');
    expect(calls).not.toContain('doorbells.delete');
    expect(state.doorbellPresent).toBe(true);
    expect(state.photoPresent).toBe(true);
  });

  it('remoção negada silenciosamente (arquivo continua): aborta', async () => {
    const { client, calls, state } = makeFake({ storageRemoveDenied: true });
    const result = await deleteDoorbellWithPhoto(client, {
      doorbellId: ID, photoPath: PATH, isOwner: true,
    });
    expect(result.status).toBe('failed');
    expect(result.photoRemoved).toBe(false);
    expect(calls).not.toContain('doorbells.delete');
    expect(state.doorbellPresent).toBe(true);
  });

  it('falha ao excluir campainha após foto removida: estado real reportado e retry conclui', async () => {
    const failing = makeFake({ doorbellDeleteFails: true });
    const first = await deleteDoorbellWithPhoto(failing.client, {
      doorbellId: ID, photoPath: PATH, isOwner: true,
    });
    expect(first.status).toBe('failed');
    expect(first.photoRemoved).toBe(true);
    expect(first.message).toContain('foto da fachada foi removida');
    expect(first.message).toContain('continua ativa');
    expect(failing.state.doorbellPresent).toBe(true);
    expect(failing.state.photoPresent).toBe(false);

    // Retry com a foto já ausente: ausência confirmada por listagem.
    const retry = makeFake({ photoPresent: false });
    const second = await deleteDoorbellWithPhoto(retry.client, {
      doorbellId: ID, photoPath: PATH, isOwner: true,
    });
    expect(second.status).toBe('deleted');
    expect(retry.calls).toContain('storage.list');
    expect(retry.state.doorbellPresent).toBe(false);
  });

  it('usuário sem autorização (membro comum): nenhuma chamada é feita', async () => {
    const { client, calls } = makeFake();
    const result = await deleteDoorbellWithPhoto(client, {
      doorbellId: ID, photoPath: PATH, isOwner: false,
    });
    expect(result.status).toBe('failed');
    expect(result.message).toContain('Somente proprietários');
    expect(calls).toEqual([]);
  });

  it('caminho de outra campainha: recusado sem tocar no Storage', async () => {
    const { client, calls } = makeFake();
    const result = await deleteDoorbellWithPhoto(client, {
      doorbellId: ID,
      photoPath: '99999999-8888-7777-6666-555555555555/facade-1.jpg',
      isOwner: true,
    });
    expect(result.status).toBe('failed');
    expect(calls).toEqual([]);
  });

  it('log de falha não contém dados pessoais nem credenciais', async () => {
    const spy = vi.spyOn(console, 'error').mockImplementation(() => {});
    const { client } = makeFake({ storageRemoveError: true });
    await deleteDoorbellWithPhoto(client, {
      doorbellId: ID, photoPath: PATH, isOwner: true,
    });
    const logged = spy.mock.calls.flat().join(' ');
    expect(logged).toContain('photo_remove_failed');
    expect(logged).not.toContain(ID);
    expect(logged).not.toContain('facade-1.jpg');
    spy.mockRestore();
  });
});

describe('removePhotoOnly', () => {
  it('remove do Storage antes de limpar o vínculo', async () => {
    const { client, calls, state } = makeFake();
    const result = await removePhotoOnly(client, {
      doorbellId: ID, path: PATH, isOwner: true,
    });
    expect(result.status).toBe('removed');
    expect(calls).toEqual([`storage.remove:${PATH}`, 'doorbells.update']);
    expect(state.photoPath).toBeNull();
  });

  it('falha no Storage: vínculo mantido, sem afirmar remoção', async () => {
    const { client, calls, state } = makeFake({ storageRemoveError: true });
    const result = await removePhotoOnly(client, {
      doorbellId: ID, path: PATH, isOwner: true,
    });
    expect(result.status).toBe('failed');
    expect(calls).not.toContain('doorbells.update');
    expect(state.photoPath).toBe(PATH);
  });

  it('falha ao limpar vínculo após remoção: reporta e retry conclui', async () => {
    const failing = makeFake({ doorbellUpdateFails: true });
    const first = await removePhotoOnly(failing.client, {
      doorbellId: ID, path: PATH, isOwner: true,
    });
    expect(first.status).toBe('failed');
    if (first.status === 'failed') {
      expect(first.message).toContain('foto foi removida do armazenamento');
    }
    const retry = makeFake({ photoPresent: false });
    const second = await removePhotoOnly(retry.client, {
      doorbellId: ID, path: PATH, isOwner: true,
    });
    expect(second.status).toBe('removed');
    expect(retry.state.photoPath).toBeNull();
  });

  it('membro comum não remove foto', async () => {
    const { client, calls } = makeFake();
    const result = await removePhotoOnly(client, {
      doorbellId: ID, path: PATH, isOwner: false,
    });
    expect(result.status).toBe('failed');
    expect(calls).toEqual([]);
  });
});
