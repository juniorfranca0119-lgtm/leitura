import { describe, expect, it, vi } from 'vitest';

vi.mock('server-only', () => ({}));
import {
  safeDoorbellTitle,
  toSafeAccountDeletionPlan,
  type AccountDeletionPlan,
} from './delete-account';

const PHONE_TITLES = [
  '32321234', // fixo BR, 8 dígitos, sem separador
  '3232-1234', // fixo BR com hífen
  '3232 1234', // fixo BR com espaço
  '98888-7777', // celular, 9 dígitos
  '988887777',
  '(91) 3232-1234', // com DDD entre parênteses
  '91 3232-1234', // com DDD e espaços
  '91-3232-1234',
  '(91) 98888-7777',
  '+55 91 3232-1234', // prefixo internacional
  '+55 (91) 98888-7777',
  '0055 91 98888 7777',
  'Casa 3232-1234', // embutido em texto maior
  'Ligar (91) 3232-1234',
  'Portão +55 91 98888-7777',
  'Casa 3 2 3 2 1 2 3 4', // dígitos espaçados
  'Residência 3232.1234',
];

const COMMON_TITLES = [
  'Casa',
  'Entrada',
  'Portão',
  'Residência',
  'Casa 2',
  'Bloco 3',
  'Apartamento 101',
  'Casa da Maria',
  'Sítio Boa Vista',
];

describe('safeDoorbellTitle — sanitização telefônica conservadora', () => {
  it.each(PHONE_TITLES)('neutraliza título com telefone: %j', (title) => {
    expect(safeDoorbellTitle(title)).toBe('Campainha');
  });

  it.each(COMMON_TITLES)('preserva título comum: %j', (title) => {
    expect(safeDoorbellTitle(title)).toBe(title);
  });

  it('neutraliza UUID, e-mail, URL, vazio, nulo e texto longo', () => {
    expect(safeDoorbellTitle('dddddddd-4444-4444-8444-444444444444')).toBe('Campainha');
    expect(safeDoorbellTitle('maria@exemplo.com')).toBe('Campainha');
    expect(safeDoorbellTitle('https://exemplo.com/casa')).toBe('Campainha');
    expect(safeDoorbellTitle('')).toBe('Campainha');
    expect(safeDoorbellTitle(null)).toBe('Campainha');
    expect(safeDoorbellTitle(undefined)).toBe('Campainha');
    expect(safeDoorbellTitle('Casa '.repeat(40))).toBe('Campainha');
  });

  it('integração DTO/JSON final: nenhum telefone de título é serializado', () => {
    const plan: AccountDeletionPlan = {
      user_id: 'aaaaaaaa-1111-4111-8111-111111111111',
      can_delete: true,
      doorbells: PHONE_TITLES.map((title, i) => ({
        doorbell_id: `dddddddd-4444-4444-8444-${String(i).padStart(12, '0')}`,
        title,
        action: 'promote_member' as const,
        successor_user_id: 'cccccccc-3333-4333-8333-333333333333',
      })),
    };
    const safe = toSafeAccountDeletionPlan(
      plan,
      new Map([['cccccccc-3333-4333-8333-333333333333', 'Maria Clara']]),
    );
    const json = JSON.stringify({ ok: true, plan: safe });
    expect(safe.doorbells.every((d) => d.title === 'Campainha')).toBe(true);
    expect(json).not.toMatch(/\d{4}[- .]?\d{4}/);
    expect(json).not.toContain('3232');
    expect(json).not.toContain('98888');
    expect(json).not.toMatch(
      /[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/i,
    );
  });
});
