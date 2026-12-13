import { describe, expect, it } from 'vitest';
import { parsePublicRole, toPublicDoorbellView } from './public-doorbell';

describe('public-doorbell', () => {
  it('aceita courier e usa visitor como padrão seguro', () => {
    expect(parsePublicRole('courier')).toBe('courier');
    expect(parsePublicRole('visitor')).toBe('visitor');
    expect(parsePublicRole('owner')).toBe('visitor');
    expect(parsePublicRole(undefined)).toBe('visitor');
  });

  it('DTO público não expõe id, foto interna nem raio', () => {
    const view = toPublicDoorbellView({
      id: '00000000-0000-4000-8000-000000000001',
      title: 'Casa',
      address_line: 'Rua de teste',
      reference_note: null,
      facade_photo_path: 'interno/foto.jpg',
      status: 'silent',
      quick_instruction: 'Aguarde',
      geofence_radius_m: 150,
      geofence_mode: 'strict',
    });
    expect(view).toEqual({
      title: 'Casa',
      addressLine: 'Rua de teste',
      referenceNote: null,
      quickInstruction: 'Aguarde',
      silent: true,
      strictGeofence: true,
    });
    expect(JSON.stringify(view)).not.toContain('00000000');
    expect(JSON.stringify(view)).not.toContain('interno/foto.jpg');
  });
});
