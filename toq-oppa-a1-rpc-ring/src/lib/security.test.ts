import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';

/**
 * Regressão de segurança: nenhum arquivo de cliente ('use client') pode
 * referenciar service_role nem importar o cliente admin / env server-only.
 */
function walk(dir: string): string[] {
  return readdirSync(dir).flatMap((name) => {
    const path = join(dir, name);
    return statSync(path).isDirectory() ? walk(path) : [path];
  });
}

const srcFiles = walk(join(process.cwd(), 'src')).filter(
  (f) => /\.(ts|tsx)$/.test(f) && !f.endsWith('.test.ts'),
);

describe('segurança do cliente', () => {
  it('arquivos use client não citam service_role nem cliente admin', () => {
    const offenders = srcFiles.filter((f) => {
      const content = readFileSync(f, 'utf8');
      if (!content.includes("'use client'") && !content.includes('"use client"')) return false;
      return /service_role|SERVICE_ROLE|supabase\/admin|from ['"]@\/lib\/env['"]/.test(content);
    });
    expect(offenders).toEqual([]);
  });

  it('cliente do navegador usa só Publishable Key', () => {
    const content = readFileSync(join(process.cwd(), 'src/lib/supabase/client.ts'), 'utf8');
    expect(content).toContain('NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY');
    expect(content).not.toMatch(/SERVICE_ROLE/);
  });

  it('criação de campainha não usa .select() encadeado no insert (F1)', () => {
    const content = readFileSync(join(process.cwd(), 'src/lib/doorbells/create.ts'), 'utf8');
    expect(content).not.toMatch(/\.insert\([^)]*\)\s*\.select\(/);
  });
});
