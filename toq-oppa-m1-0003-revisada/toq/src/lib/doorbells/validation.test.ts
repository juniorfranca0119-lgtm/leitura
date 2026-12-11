import { describe, expect, it } from 'vitest';
import { DOORBELL_LIST_COLUMNS, doorbellFormSchema } from './validation';

const base = {
  title: 'Casa',
  address_line: 'Rua A, 123',
  status: 'active',
  lat: '-1.45',
  lng: '-48.49',
  geofence_radius_m: '150',
  geofence_mode: 'soft',
};

describe('doorbellFormSchema', () => {
  it('aceita formulário válido e converte números', () => {
    const r = doorbellFormSchema.parse(base);
    expect(r.lat).toBe(-1.45);
    expect(r.geofence_radius_m).toBe(150);
    expect(r.reference_note).toBeNull();
  });
  it('rejeita título vazio, raio fora de 30–500 e status inválido', () => {
    expect(doorbellFormSchema.safeParse({ ...base, title: ' ' }).success).toBe(false);
    expect(doorbellFormSchema.safeParse({ ...base, geofence_radius_m: 10 }).success).toBe(false);
    expect(doorbellFormSchema.safeParse({ ...base, geofence_radius_m: 501 }).success).toBe(false);
    expect(doorbellFormSchema.safeParse({ ...base, status: 'off' }).success).toBe(false);
    expect(doorbellFormSchema.safeParse({ ...base, lng: 181 }).success).toBe(false);
  });
  it('lista do painel não seleciona lat/lng', () => {
    expect(DOORBELL_LIST_COLUMNS).not.toMatch(/\blat\b/);
    expect(DOORBELL_LIST_COLUMNS).not.toMatch(/\blng\b/);
  });
});
