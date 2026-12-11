# Evidências de testes — ajustes finais M1

Data: 2026-12-11.

## Aplicação (Vitest, mocks)
- `npm ci` exit 0; `npm run lint` exit 0; `npm run typecheck` exit 0; `npm run build` exit 0.
- `npm test` exit 0: **129/129 testes, 15 arquivos**. Novos: `successor-name.test.ts` com 32 casos (nome válido, vazio/nulo, e-mails, telefones em 8 formatos, UUID, URL, controle, texto longo, falha de consulta, JSON final sem dados internos).
- Suítes anteriores preservadas: F1, privacidade/cancelamento, retry, exclusão de campainha/membros/foto, segurança, env, geo.

## PostgreSQL 17.12 isolado
- Versão reportada: `postgres (PostgreSQL) 17.12`; socket Unix, sem TCP, stubs e dados fictícios; migrations instaladas sem modificação.
- `testes/run_tests.py`: exit 0, **53/53 PASS** — saída em `testes/resultados_ajustes_pg17.txt`.
- `testes/run_final_tests.py`: exit 0, **43/43 PASS** — saída em `testes/resultados_ajustes_final_pg17.txt`.
- Reprodução a partir do pacote: instruções no cabeçalho de `testes/setup_cluster.sh` (obter binário 17.12, `PG_BIN=... bash testes/setup_cluster.sh`, rodar os dois scripts com `PGSOCK`/`PGPORT`).

## Integridade e limpeza
- `python3 verificar_sha256.py` na raiz do pacote: resultado registrado em `RELATORIO_INTEGRIDADE_SHA256.md`.
- ZIP sem `__pycache__`, `*.pyc`, `node_modules`, `.next`, `.env.local` ou segredos.

## Limites
Mocks não contam como teste real de banco. PostgreSQL isolado não conta como validação do Supabase real. No Supabase real: nenhum teste, DDL ou operação nesta rodada.
