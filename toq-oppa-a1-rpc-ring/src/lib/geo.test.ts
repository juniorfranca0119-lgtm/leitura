import { describe, expect, it } from 'vitest';
import { evaluateGeofence, haversineMeters } from './geo';

// Belém/PA, referência
const bell = { lat: -1.455833, lng: -48.503887 };

// ~0,001° de latitude ≈ 111 m
const at = (dLat: number, dLng = 0) => ({ lat: bell.lat + dLat, lng: bell.lng + dLng });

describe('haversineMeters', () => {
  it('é zero para o mesmo ponto', () => {
    expect(haversineMeters(bell, bell)).toBe(0);
  });

  it('0,001° de latitude fica perto de 111 m', () => {
    const d = haversineMeters(bell, at(0.001));
    expect(d).toBeGreaterThan(105);
    expect(d).toBeLessThan(117);
  });

  it('é simétrica', () => {
    const p = at(0.01, 0.01);
    expect(haversineMeters(bell, p)).toBeCloseTo(haversineMeters(p, bell), 6);
  });
});

describe('evaluateGeofence', () => {
  it('aceita dentro do raio', () => {
    const r = evaluateGeofence({ bell, visitor: at(0.0005), radiusM: 150 });
    expect(r.ok).toBe(true);
  });

  it('rejeita fora do raio', () => {
    const r = evaluateGeofence({ bell, visitor: at(0.005), radiusM: 150 });
    expect(r).toMatchObject({ ok: false, reason: 'OUT_OF_RANGE' });
  });

  it('usa a precisão do GPS como tolerância', () => {
    // ~167 m: fora de 150 m, mas dentro com tolerância de 40 m
    const visitor = at(0.0015);
    expect(evaluateGeofence({ bell, visitor, radiusM: 150 }).ok).toBe(false);
    expect(evaluateGeofence({ bell, visitor, radiusM: 150, accuracyM: 40 }).ok).toBe(true);
  });

  it('limita a tolerância a 100 m', () => {
    // ~333 m: mesmo com precisão 400 m (tolerância 100) fica fora de 150 + 100
    const r = evaluateGeofence({ bell, visitor: at(0.003), radiusM: 150, accuracyM: 400 });
    expect(r).toMatchObject({ ok: false, reason: 'OUT_OF_RANGE' });
  });

  it('rejeita precisão ruim demais', () => {
    const r = evaluateGeofence({ bell, visitor: bell, radiusM: 150, accuracyM: 900 });
    expect(r).toMatchObject({ ok: false, reason: 'LOW_ACCURACY' });
  });
});
