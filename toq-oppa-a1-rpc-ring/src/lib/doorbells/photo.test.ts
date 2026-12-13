import { describe, expect, it, vi } from 'vitest';
import {
  buildFacadePath,
  facadeSignedUrl,
  isFacadePathFor,
  validatePhotoFile,
  type SignedUrlClient,
} from './photo';

const D = '11111111-1111-4111-8111-111111111111';
const OTHER = '22222222-2222-4222-8222-222222222222';

describe('foto da fachada', () => {
  it('aceita JPEG/PNG/WebP até 5 MB e rejeita o resto', () => {
    expect(validatePhotoFile({ type: 'image/jpeg', size: 1024 })).toEqual({ ok: true, extension: 'jpg' });
    expect(validatePhotoFile({ type: 'image/png', size: 5 * 1024 * 1024 }).ok).toBe(true);
    expect(validatePhotoFile({ type: 'image/gif', size: 10 }).ok).toBe(false);
    expect(validatePhotoFile({ type: 'image/png', size: 5 * 1024 * 1024 + 1 }).ok).toBe(false);
    expect(validatePhotoFile({ type: 'image/png', size: 0 }).ok).toBe(false);
  });

  it('caminho é <doorbell_id>/arquivo e rejeita id inválido', () => {
    expect(buildFacadePath(D, 'jpg', 123)).toBe(`${D}/facade-123.jpg`);
    expect(() => buildFacadePath('../etc', 'jpg', 1)).toThrow();
    expect(() => buildFacadePath(D, 'exe', 1)).toThrow();
  });

  it('path de outra campainha ou com traversal é recusado', () => {
    expect(isFacadePathFor(`${D}/facade-1.jpg`, D)).toBe(true);
    expect(isFacadePathFor(`${OTHER}/facade-1.jpg`, D)).toBe(false);
    expect(isFacadePathFor(`${D}/../${OTHER}/x.jpg`, D)).toBe(false);
    expect(isFacadePathFor(`/${D}/x.jpg`, D)).toBe(false);
    expect(isFacadePathFor(`${D}/sub/x.jpg`, D)).toBe(false);
  });

  it('signed URL só para caminho da própria campainha, com expiração curta', async () => {
    const createSignedUrl = vi.fn(async () => ({ data: { signedUrl: 'https://x/assinada' }, error: null }));
    const client: SignedUrlClient = { storage: { from: () => ({ createSignedUrl }) } };
    await expect(facadeSignedUrl(client, { doorbellId: D, path: `${D}/facade-1.jpg` })).resolves.toBe(
      'https://x/assinada',
    );
    expect(createSignedUrl).toHaveBeenCalledWith(`${D}/facade-1.jpg`, 3600);
    await expect(facadeSignedUrl(client, { doorbellId: D, path: `${OTHER}/x.jpg` })).resolves.toBeNull();
    await expect(facadeSignedUrl(client, { doorbellId: D, path: null })).resolves.toBeNull();
    expect(createSignedUrl).toHaveBeenCalledTimes(1);
  });
});
