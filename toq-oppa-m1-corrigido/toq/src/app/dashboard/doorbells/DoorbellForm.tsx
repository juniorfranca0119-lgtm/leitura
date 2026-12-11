'use client';

import type { Doorbell } from '@/lib/doorbells/validation';

export interface DoorbellFormState {
  title: string;
  address_line: string;
  reference_note: string;
  quick_instruction: string;
  status: string;
  lat: string;
  lng: string;
  geofence_radius_m: string;
  geofence_mode: string;
}

export function emptyFormState(): DoorbellFormState {
  return {
    title: '',
    address_line: '',
    reference_note: '',
    quick_instruction: '',
    status: 'active',
    lat: '',
    lng: '',
    geofence_radius_m: '150',
    geofence_mode: 'soft',
  };
}

export function formStateFromDoorbell(d: Doorbell): DoorbellFormState {
  return {
    title: d.title,
    address_line: d.address_line,
    reference_note: d.reference_note ?? '',
    quick_instruction: d.quick_instruction ?? '',
    status: d.status,
    lat: String(d.lat),
    lng: String(d.lng),
    geofence_radius_m: String(d.geofence_radius_m),
    geofence_mode: d.geofence_mode,
  };
}

export default function DoorbellForm({
  state,
  onChange,
  submitLabel,
  busy,
}: {
  state: DoorbellFormState;
  onChange: (next: DoorbellFormState) => void;
  submitLabel: string;
  busy: boolean;
}) {
  const set = (field: keyof DoorbellFormState) => (
    e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement>,
  ) => onChange({ ...state, [field]: e.target.value });

  return (
    <>
      <label htmlFor="title">Título</label>
      <input id="title" required maxLength={80} value={state.title} onChange={set('title')}
        placeholder="Ex.: Casa da Rua A" />

      <label htmlFor="address_line">Endereço público (exibido ao visitante)</label>
      <input id="address_line" required maxLength={200} value={state.address_line}
        onChange={set('address_line')} placeholder="Ex.: Rua A, 123" />
      <p className="hint">Você decide o que mostrar: endereço completo ou só número/referência.</p>

      <label htmlFor="reference_note">Ponto de referência (opcional)</label>
      <input id="reference_note" maxLength={200} value={state.reference_note}
        onChange={set('reference_note')} placeholder="Ex.: Portão azul, ao lado da padaria" />

      <label htmlFor="quick_instruction">Instrução rápida ao entregador (opcional)</label>
      <textarea id="quick_instruction" maxLength={200} rows={2} value={state.quick_instruction}
        onChange={set('quick_instruction')} placeholder="Ex.: Deixe na portaria, por favor." />

      <label htmlFor="status">Status</label>
      <select id="status" value={state.status} onChange={set('status')}>
        <option value="active">Ativa — notifica ao tocar</option>
        <option value="silent">Silenciosa — registra, não notifica</option>
        <option value="delivery_mode">Modo entrega</option>
      </select>

      <label htmlFor="lat">Latitude (privada, nunca exibida ao visitante)</label>
      <input id="lat" required inputMode="decimal" value={state.lat} onChange={set('lat')}
        placeholder="-1.4558" />

      <label htmlFor="lng">Longitude (privada, nunca exibida ao visitante)</label>
      <input id="lng" required inputMode="decimal" value={state.lng} onChange={set('lng')}
        placeholder="-48.4902" />
      <p className="hint">Usadas só para a cerca geográfica (geofence) do toque.</p>

      <label htmlFor="geofence_radius_m">Raio da cerca geográfica (metros, 30–500)</label>
      <input id="geofence_radius_m" required type="number" min={30} max={500}
        value={state.geofence_radius_m} onChange={set('geofence_radius_m')} />

      <label htmlFor="geofence_mode">Modo da cerca geográfica</label>
      <select id="geofence_mode" value={state.geofence_mode} onChange={set('geofence_mode')}>
        <option value="soft">Flexível — sem GPS passa, marcado como não verificado</option>
        <option value="strict">Rigoroso — exige GPS dentro do raio</option>
      </select>

      <p>
        <button type="submit" disabled={busy}>
          {busy ? 'Salvando…' : submitLabel}
        </button>
      </p>
    </>
  );
}
