# Regressão final

Projeto: TOQ by OPPA — M1 (NÃO aprovada; 0003 candidata não aprovada nem aplicada)
Commit-base: 15898b312ed78c155a51499d8b0c7b818166fe16 (leitura, toq-oppa-m1-ajustes-finais/)
Commit local novo: 518fe17744027bb40653200d3ef660e442dbae4f (sem push; agente principal fará)
Data: 2026-12-11

Ambiente limpo local: `npm ci` exit 0; `npm run lint` exit 0;
`npm run typecheck` exit 0; `npm test` exit 0, **140/140** (129 + 11
novos, 16 arquivos); `npm run build` exit 0.

Migrations conferidas no início e no fim, byte a byte inalteradas:
- 0001 `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`
- 0002 `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a`
- 0003 candidata `867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6`

Preservados F1 Opção 2, retry/backoff, Storage, cancelamento, RLS,
último proprietário e transferência. Mocks ≠ Supabase real; nenhum
teste ou operação no Supabase real nesta rodada.

## Complemento 2026-12-11 (entrega final v2)

Suítes PostgreSQL 17.12 isoladas reexecutadas a partir do pacote:
`run_tests.py` **53/53 PASS** e `run_final_tests.py` **43/43 PASS**,
ambos exit 0, servidor PostgreSQL 17.12, socket Unix sem TCP, dados
fictícios, cluster parado ao final. Regressão do app reexecutada:
`npm ci`/lint/typecheck/build exit 0, testes **140/140**. Migrations
inalteradas por hash. Código não alterado neste complemento.
