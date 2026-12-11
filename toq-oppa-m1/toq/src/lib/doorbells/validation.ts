import { z } from 'zod';

export const doorbellStatusSchema = z.enum(['active', 'silent', 'delivery_mode']);
export type DoorbellStatus = z.infer<typeof doorbellStatusSchema>;

const optionalText = (max: number) =>
  z
    .string()
    .trim()
    .max(max, `Máximo de ${max} caracteres.`)
    .optional()
    .transform((v) => (v ? v : null));

/** Validação do formulário de campainha, espelhando os CHECKs da 0001. */
export const doorbellFormSchema = z.object({
  title: z.string().trim().min(1, 'Informe um título.').max(80, 'Máximo de 80 caracteres.'),
  address_line: z
    .string()
    .trim()
    .min(1, 'Informe o endereço público exibido ao visitante.')
    .max(200, 'Máximo de 200 caracteres.'),
  reference_note: optionalText(200),
  quick_instruction: optionalText(200),
  status: doorbellStatusSchema,
  lat: z.coerce.number({ message: 'Informe a latitude.' }).min(-90).max(90),
  lng: z.coerce.number({ message: 'Informe a longitude.' }).min(-180).max(180),
  geofence_radius_m: z.coerce.number().int().min(30).max(500),
  geofence_mode: z.enum(['soft', 'strict']),
});

/** Entrada do formulário: números podem vir como texto dos inputs. */
export interface DoorbellFormInput {
  title: string;
  address_line: string;
  reference_note?: string;
  quick_instruction?: string;
  status: DoorbellStatus;
  lat: number | string;
  lng: number | string;
  geofence_radius_m: number | string;
  geofence_mode: 'soft' | 'strict';
}
export type DoorbellFormValues = z.output<typeof doorbellFormSchema>;

export interface Doorbell {
  id: string;
  owner_id: string;
  short_code: string;
  title: string;
  address_line: string;
  reference_note: string | null;
  facade_photo_path: string | null;
  quick_instruction: string | null;
  status: DoorbellStatus;
  lat: number;
  lng: number;
  geofence_radius_m: number;
  geofence_mode: 'soft' | 'strict';
  created_at: string;
  updated_at: string;
}

/** Colunas da lista do painel: sem lat/lng (coordenadas são privadas). */
export const DOORBELL_LIST_COLUMNS =
  'id, owner_id, short_code, title, address_line, reference_note, facade_photo_path, quick_instruction, status, geofence_radius_m, geofence_mode, created_at, updated_at';

export const DOORBELL_DETAIL_COLUMNS = `${DOORBELL_LIST_COLUMNS}, lat, lng`;

export function statusLabel(status: DoorbellStatus): string {
  switch (status) {
    case 'active':
      return 'Ativa';
    case 'silent':
      return 'Silenciosa';
    case 'delivery_mode':
      return 'Modo entrega';
  }
}
