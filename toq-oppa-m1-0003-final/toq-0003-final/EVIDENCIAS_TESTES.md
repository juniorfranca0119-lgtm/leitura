# Evidências de testes — rodada final

Projeto: TOQ by OPPA — M1 (NÃO aprovada) · Candidata 0003 (NÃO aprovada, NÃO aplicada)
Commit-base obrigatório: `70902828f4b170969e949eea631413ab6566f39f` (leitura, `toq-oppa-m1-0003-revisada/`)
Código local conferido idêntico à base (src/ e migrations, diff vazio); commit local do app `47dd7e79`, sem alterações nesta rodada, sem push.
Hashes: 0001 `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e` · 0002 `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a` · 0003 candidata `867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6` (inalterada nesta rodada).
Supabase real: nenhum acesso, nenhum DDL, nenhuma operação real.

## Ambiente
- PostgreSQL **17.12** isolado descartável (socket Unix, sem TCP), binário zonky 17.12.0; stubs documentados em `testes/fixtures/setup_stubs.sql`; dados fictícios.
- Reprodução do pacote: `PG_BIN=... bash testes/setup_cluster.sh`, depois `run_tests.py` e `run_final_tests.py` com `PGSOCK/PGPORT` (ver cabeçalhos). Requer psycopg2.
- App: Node/npm do ambiente, `npm ci` do lockfile.

## Resultados reais
| Suíte | Tipo | Resultado | Exit | Arquivo |
|---|---|---|---|---|
| `testes/run_tests.py` | PG 17.12 isolado | **53/53 PASS** | 0 | `testes/resultados_pg17.txt` |
| `testes/run_final_tests.py` | PG 17.12 isolado + mock Admin API | **43/43 PASS** (concorrência N=12/cenário) | 0 | `testes/resultados_final_pg17.txt` |
| `npm test` | unitário/mocks | **74/74** | 0 | RELATORIO_REGRESSAO_M1.md |
| lint/typecheck/build | estático/build | ok | 0 | RELATORIO_REGRESSAO_M1.md |
| Supabase real | — | nenhum teste (proibido) | — | — |

Erros observados na concorrência (esperados/recuperáveis): 23514 ×36 por rodada (proteção), 40P01 ×11–15 (deadlock residual, rollback integral, invariante preservada), 40001 ×0. Não confundir: mocks ≠ banco real; PG isolado ≠ Supabase real.
