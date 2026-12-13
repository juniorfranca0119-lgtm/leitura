export type PublicVisitorRole = 'visitor' | 'courier';

export interface PublicDoorbellRow {
  id: string;
  title: string;
  address_line: string;
  reference_note: string | null;
  facade_photo_path: string | null;
  status: string;
  quick_instruction: string | null;
  geofence_radius_m: number;
  geofence_mode: string;
}

export interface PublicDoorbellView {
  title: string;
  addressLine: string;
  referenceNote: string | null;
  quickInstruction: string | null;
  silent: boolean;
  strictGeofence: boolean;
}

export function parsePublicRole(value: string | string[] | undefined): PublicVisitorRole {
  return value === 'courier' ? 'courier' : 'visitor';
}

export function toPublicDoorbellView(row: PublicDoorbellRow): PublicDoorbellView {
  return {
    title: row.title,
    addressLine: row.address_line,
    referenceNote: row.reference_note,
    quickInstruction: row.quick_instruction,
    silent: row.status === 'silent',
    strictGeofence: row.geofence_mode === 'strict',
  };
}
