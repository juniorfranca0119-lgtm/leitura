export type HomeVisitorRole = 'visitor' | 'courier';

const SHORT_CODE_PATTERN = /^[a-z0-9]{8}$/;

export function normalizeShortCode(value: string): string {
  return value.trim().toLowerCase().replace(/[\s-]/g, '');
}

export function buildVisitorPath(role: HomeVisitorRole, rawCode: string): string | null {
  const code = normalizeShortCode(rawCode);
  if (!SHORT_CODE_PATTERN.test(code)) return null;
  return `/c/${code}?role=${role}`;
}
