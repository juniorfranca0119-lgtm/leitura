/**
 * Geofence do TOQ.
 *
 * Regra: o toque é aceito se distância <= raio + tolerância,
 * onde tolerância = min(precisão do GPS, MAX_TOLERANCE_M).
 * Precisão pior que MAX_ACCEPTED_ACCURACY_M é rejeitada (LOW_ACCURACY).
 *
 * Aviso: coordenadas vindas do navegador podem ser falsificadas.
 * Isto reduz toque remoto casual; não é controle de segurança forte.
 */

export type LatLng = { lat: number; lng: number };

const EARTH_RADIUS_M = 6_371_008.8;
export const MAX_TOLERANCE_M = 100;
export const MAX_ACCEPTED_ACCURACY_M = 500;

const toRad = (deg: number) => (deg * Math.PI) / 180;

/** Distância em metros entre dois pontos (fórmula de haversine). */
export function haversineMeters(a: LatLng, b: LatLng): number {
  const dLat = toRad(b.lat - a.lat);
  const dLng = toRad(b.lng - a.lng);
  const h =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(a.lat)) * Math.cos(toRad(b.lat)) * Math.sin(dLng / 2) ** 2;
  return 2 * EARTH_RADIUS_M * Math.asin(Math.min(1, Math.sqrt(h)));
}

export type GeofenceDecision =
  | { ok: true; distanceM: number }
  | { ok: false; reason: 'OUT_OF_RANGE'; distanceM: number }
  | { ok: false; reason: 'LOW_ACCURACY'; distanceM: number };

export function evaluateGeofence(params: {
  bell: LatLng;
  visitor: LatLng;
  radiusM: number;
  accuracyM?: number | null;
}): GeofenceDecision {
  const { bell, visitor, radiusM } = params;
  const accuracy = params.accuracyM ?? 0;
  const distanceM = Math.round(haversineMeters(bell, visitor));

  if (accuracy > MAX_ACCEPTED_ACCURACY_M) {
    return { ok: false, reason: 'LOW_ACCURACY', distanceM };
  }

  const tolerance = Math.min(Math.max(accuracy, 0), MAX_TOLERANCE_M);
  if (distanceM <= radiusM + tolerance) {
    return { ok: true, distanceM };
  }
  return { ok: false, reason: 'OUT_OF_RANGE', distanceM };
}
