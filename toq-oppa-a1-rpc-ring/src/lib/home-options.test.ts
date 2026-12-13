import { describe, expect, it } from 'vitest';
import { buildVisitorPath, normalizeShortCode } from './home-options';

describe('tela inicial — visitante e entregador', () => {
  it('normaliza o código curto', () => {
    expect(normalizeShortCode(' AB3D-EF7H ')).toBe('ab3def7h');
  });

  it('monta o caminho do visitante sem conta', () => {
    expect(buildVisitorPath('visitor', 'ab3def7h')).toBe('/c/ab3def7h?role=visitor');
  });

  it('monta o caminho do entregador identificado como entrega', () => {
    expect(buildVisitorPath('courier', 'AB3DEF7H')).toBe('/c/ab3def7h?role=courier');
  });

  it('recusa código fora do formato de 8 caracteres', () => {
    expect(buildVisitorPath('visitor', 'abc')).toBeNull();
    expect(buildVisitorPath('courier', 'ab3def7!')).toBeNull();
  });
});
