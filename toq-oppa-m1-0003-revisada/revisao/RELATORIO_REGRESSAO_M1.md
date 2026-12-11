# Regressão M1 — revisão da candidata 0003

Código: `~/workspace/toq-m1/toq`, commit local `47dd7e79df131ce21f0bf60d8ad4dd62d770033c` (sem push), sobre `aad4090` (Correção A).

## Arquivos alterados (4, +1029 linhas)

- `src/lib/account/delete-account.ts` (novo) — fluxo servidor preview → prepare (retry em deadlock) → Admin API.
- `src/lib/account/delete-account.test.ts` (novo) — 7 testes com mocks.
- `src/app/api/account/delete/route.ts` (novo) — rota autenticada; `userId` só da sessão; `service_role` só no servidor.
- `supabase/migrations/0003_security_last_owner.sql` (novo no pacote) — candidata revisada, **não aplicada**, idêntica à de `toq-0003-revisao/supabase/migrations/`.

Nenhum arquivo existente da M1 foi modificado. F1 Opção 2 preservada (teste de regressão no PG isolado e grep em `security.test.ts`). Migrations 0001/0002 inalteradas (hashes conferidos).

## Comandos e resultados

| Comando | Exit | Resultado |
|---|---:|---|
| `npm ci` | 0 | dependências instaladas |
| `npm run lint` | 0 | sem erros |
| `npm run typecheck` | 0 | sem erros |
| `npm test` | 0 | **74/74** (67 anteriores + 7 novos de exclusão de conta) |
| `npm run build` | 0 | build completo, rota `/api/account/delete` presente |

Testes novos (mocks, sem rede): bloqueio lista campainhas e não prepara/exclui; ordem preview → prepare → excluir; retry em `40P01`; bloqueio surgido no prepare não exclui a conta; falha da Admin API após transferência é repetível; erro não repetível não exclui; preview isolado não altera nada.

## Limites honestos

- A rota depende das RPCs da candidata 0003 revisada. Como ela **não foi aplicada** no Supabase real, a rota responderia erro sem excluir nada se chamada hoje — comportamento seguro, mas o fluxo só funciona após aplicação autorizada da migration.
- Nenhum teste contra o Supabase real foi executado (proibido nesta etapa). Login/CRUD/upload reais e a exclusão de conta real continuam pendentes de smoke test autorizado.
- Não há interface de exclusão de conta no dashboard ainda (só a rota/módulo servidor); a UI de confirmação/preview/cancelamento é trabalho futuro, fora deste escopo.
