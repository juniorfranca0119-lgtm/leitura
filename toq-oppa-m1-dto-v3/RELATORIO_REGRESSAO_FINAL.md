# Regressão final — fechamento das ressalvas DTO v2

Projeto: TOQ by OPPA — M1 (NÃO aprovada; 0003 candidata não aprovada nem aplicada)
Base: commit `c4767f4051e68d87154356c1e960cb6752877a75` do leitura (`toq-oppa-m1-dto-final-v2/`)
Commit local: `201502d` sobre `518fe17` (sem push; agente principal publica)
Data: 2026-12-11

## Ambiente limpo (app)

| Comando | Exit | Resultado |
|---|---:|---|
| `npm ci` | 0 | dependências instaladas do lockfile |
| `npm run lint` | 0 | sem erros |
| `npm run typecheck` | 0 | sem erros |
| `npm test` | 0 | **180/180 testes, 18 arquivos** |
| `npm run build` | 0 | build completo |

Novos testes registrados separadamente: handlers HTTP reais **12**, sanitização de telefone em títulos **28**; total novo **40** sobre os 140 anteriores.

## Migrations inalteradas (início e fim)

- 0001 `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`
- 0002 `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a`
- 0003 candidata `867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6`

Suítes PostgreSQL 17.12 não reexecutadas nesta rodada pontual de aplicação/testes, pois nenhuma migration mudou; evidências anteriores preservadas em `testes/` (53/53 e 43/43 na entrega v2).

## Natureza dos testes

Unitários e mocks de dependências externas (sessão, RPCs, Auth Admin API). Nenhum teste no Supabase real; nenhum acesso, DDL, dado ou configuração do projeto real foi tocado. Sem deploy, sem expiração de 72h, sem convites/papéis, sem Google OAuth, sem M2.

## Arquivos alterados (4, +346/−2 vs `518fe17`; diff completo em `DIFF.txt`)

- `src/lib/account/delete-account.ts` — sanitização telefônica de títulos (8+ dígitos) e export da função para teste
- `src/app/api/account/handlers-http.test.ts` (novo, 12 testes)
- `src/lib/account/title-sanitization.test.ts` (novo, 28 testes)
- `vitest.config.ts` (novo, alias `@` para importar handlers reais)

Preservados: migrations, RLS/policies, F1 Opção 2, último proprietário, transferência, retry/backoff, Storage, DTO sem UUIDs e validação do nome do sucessor.
