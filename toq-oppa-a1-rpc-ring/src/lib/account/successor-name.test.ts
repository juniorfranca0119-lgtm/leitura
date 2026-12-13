import { describe, expect, it, vi } from 'vitest';

vi.mock('server-only', () => ({}));
import {
  NEUTRAL_SUCCESSOR,
  resolveSuccessorDisplayNames,
  safeSuccessorDisplayName,
  toSafeAccountDeletionPlan,
  type AccountDeletionPlan,
  type DeleteAccountDeps,
} from './delete-account';

const USER = 'aaaaaaaa-0000-0000-0000-000000000001';
const SUCCESSOR = 'cccccccc-0000-0000-0000-000000000003';

const plan: AccountDeletionPlan = {
  user_id: USER,
  can_delete: true,
  prepared: false,
  doorbells: [
    {
      doorbell_id: 'dddddddd-0000-0000-0000-000000000004',
      title: 'Casa',
      action: 'promote_member',
      successor_user_id: SUCCESSOR,
    },
  ],
};

describe('validação do nome do sucessor (display_name livre)', () => {
  it('nome comum válido passa, com espaços normalizados', () => {
    expect(safeSuccessorDisplayName('Maria Clara Souza')).toBe('Maria Clara Souza');
    expect(safeSuccessorDisplayName('  José   D’Ávila-Neto ')).toBe(
      'José D’Ávila-Neto',
    );
    expect(safeSuccessorDisplayName("Ana O'Brien")).toBe("Ana O'Brien");
  });

  it.each([null, undefined, '', '   ', 42, {}, []])(
    'vazio/nulo/inválido (%s) vira identificação neutra',
    (value) => {
      expect(safeSuccessorDisplayName(value)).toBe(NEUTRAL_SUCCESSOR);
    },
  );

  it.each([
    'maria@exemplo.com',
    'Maria <maria@exemplo.com.br>',
    'contato+maria@empresa.com',
    'maria@',
  ])('e-mail %s nunca é exposto', (value) => {
    expect(safeSuccessorDisplayName(value)).toBe(NEUTRAL_SUCCESSOR);
  });

  it.each([
    '+55 91 98765-4321',
    '55 91 98765 4321',
    '(91) 98765-4321',
    '91 98765-4321',
    '91987654321',
    '+1 (415) 555-0132',
    '0800 123 4567',
    'Tel: 91 3456-7890',
  ])('telefone %s nunca é exposto', (value) => {
    expect(safeSuccessorDisplayName(value)).toBe(NEUTRAL_SUCCESSOR);
  });

  it.each([
    SUCCESSOR,
    `Maria ${SUCCESSOR}`,
    'https://exemplo.com/maria',
    'www.exemplo.com',
    'Maria\u0000Clara',
    'Maria_Souza',
    '123456',
    '!!!',
    'A'.repeat(61),
    `Maria ${'Clara '.repeat(20)}`,
  ])('UUID/URL/controle/longo/inadequado %s vira neutro', (value) => {
    expect(safeSuccessorDisplayName(value)).toBe(NEUTRAL_SUCCESSOR);
  });

  it('DTO completo: nome inadequado não aparece no JSON final', () => {
    for (const bad of ['maria@exemplo.com', '+55 91 98765-4321', SUCCESSOR]) {
      const safe = toSafeAccountDeletionPlan(plan, new Map([[SUCCESSOR, bad]]));
      const json = JSON.stringify({ ok: true, plan: safe });
      expect(safe.doorbells[0]?.successor_display_name).toBe(NEUTRAL_SUCCESSOR);
      expect(json).not.toContain(bad);
      expect(json).not.toContain(SUCCESSOR);
      expect(json).not.toContain(USER);
      expect(json).not.toContain('successor_user_id');
      expect(json).not.toMatch(/@|98765|service_role|eyJ/);
    }
  });

  it('falha na consulta ao perfil vira identificação neutra', async () => {
    const deps = {
      successorDisplayNames: vi.fn(async () => {
        throw new Error('falha interna com detalhe secreto');
      }),
    } as unknown as DeleteAccountDeps;
    const names = await resolveSuccessorDisplayNames(deps, plan);
    const safe = toSafeAccountDeletionPlan(plan, names);
    expect(safe.doorbells[0]?.successor_display_name).toBe(NEUTRAL_SUCCESSOR);
    expect(JSON.stringify(safe)).not.toContain('secreto');
  });
});
