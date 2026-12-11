# Regressão final

Projeto: TOQ by OPPA — M1 (NÃO aprovada; 0003 candidata, não aprovada nem aplicada)
Data: 2026-12-11. Commit-base leitura: ebec4d5d213b40e2ded4e3ecd24c3f4218abaf45 (toq-oppa-m1-0003-final/)
Commit local anterior: 47dd7e79. Novo commit local (sem push): f7ee64a35a6fe8adbad8561fa227989f6d0a3552
Migrations inalteradas byte a byte: 0001 ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e; 0002 1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a; 0003 candidata 867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6.
Nada aplicado/executado no Supabase real; sem DDL, deploy, exclusões reais ou M2.

## Aplicação (exit codes reais)
- `npm ci` exit 0
- `npm run lint` exit 0
- `npm run typecheck` exit 0 (após corrigir tipagem PromiseLike do helper de retry; primeira execução exit 2, registrada)
- `npm test` exit 0 — **97/97** (74 anteriores + 23 novos: retry 9, operações com retry 6, privacidade/cancelamento 8)
- `npm run build` exit 0 — rotas `/api/account/delete` e `/api/account/cancel-preparation` presentes

Preservados: F1 Opção 2, UUID do cliente, INSERT sem `.select()`, SELECT separado, retry mesmo UUID, RLS, multi-proprietários, owner_id imutável exceto transferência autorizada, bucket privado/Storage, proteção do último proprietário, segredos só no servidor.

## PostgreSQL 17.12 isolado (sem modificar migrations)
Binário embutido zonky 17.12.0, socket Unix sem TCP, dados fictícios, cluster parado ao final. Comandos no cabeçalho de `testes/setup_cluster.sh`.
- `testes/run_tests.py` exit 0 — **53/53 PASS** (`testes/resultados_pg17.txt`)
- `testes/run_final_tests.py` exit 0 — **43/43 PASS** (`testes/resultados_final_pg17.txt`)
PG isolado não é validação do Supabase real; mocks não são testes reais de banco. Supabase real: nenhum teste/operação.
