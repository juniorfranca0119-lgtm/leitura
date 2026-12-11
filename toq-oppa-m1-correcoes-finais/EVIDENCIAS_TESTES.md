# Evidências de testes

Projeto: TOQ by OPPA — M1 (NÃO aprovada; 0003 candidata, não aprovada nem aplicada)
Data: 2026-12-11. Commit-base leitura: ebec4d5d213b40e2ded4e3ecd24c3f4218abaf45 (toq-oppa-m1-0003-final/)
Commit local anterior: 47dd7e79. Novo commit local (sem push): f7ee64a35a6fe8adbad8561fa227989f6d0a3552
Migrations inalteradas byte a byte: 0001 ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e; 0002 1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a; 0003 candidata 867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6.
Nada aplicado/executado no Supabase real; sem DDL, deploy, exclusões reais ou M2.

| Suíte | Tipo | Resultado | Exit |
|---|---|---:|---:|
| npm test (app) | unitário/mocks | 97/97 | 0 |
| lint / typecheck / build / npm ci | regressão | ok | 0 |
| run_tests.py | PG 17.12 isolado | 53/53 | 0 |
| run_final_tests.py | PG 17.12 isolado | 43/43 | 0 |
| Supabase real | — | nenhum | — |

Novos testes: `src/lib/retry.test.ts` (9), `src/lib/doorbells/retry-operations.test.ts` (6), `src/lib/account/privacy-cancel.test.ts` (8). Saídas PG em `testes/resultados_pg17.txt` e `testes/resultados_final_pg17.txt`. Reprodução: cabeçalhos de `testes/setup_cluster.sh`, `run_tests.py`, `run_final_tests.py` (requer binário PG 17.12 e psycopg2; sem caminhos absolutos do workspace nos scripts).
