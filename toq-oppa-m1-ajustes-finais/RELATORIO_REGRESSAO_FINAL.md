# Regressão final — ajustes de privacidade e integridade M1

Data: 2026-12-11. Commit-base `91e6a336dcabd338027e4f0cc3771b42a08b569d`; commit local `6b1c58d403c42e37e052293340d0758a8fe02e61`. M1 não aprovada; 0003 não aplicada.

## Aplicação (unitários/mocks)
| Comando | Exit | Resultado |
|---|---:|---|
| `npm ci` | 0 | dependências instaladas |
| `npm run lint` | 0 | sem erros |
| `npm run typecheck` | 0 | sem erros |
| `npm test` | 0 | **129/129** (97 anteriores + 32 novos de nome do sucessor), 15 arquivos |
| `npm run build` | 0 | build completo |

Preservados: F1 Opção 2, UUID do cliente, INSERT sem `.select()`, SELECT separado, retry com mesmo UUID, RLS/último proprietário, multi-proprietários, `owner_id`/transferência autorizada, bucket privado/Storage, segredos só no servidor.

## PostgreSQL 17.12 isolado (sem modificar migrations)
Cluster descartável, socket Unix sem TCP, dados fictícios, executado a partir do pacote entregue:
- `PG_BIN=<binário 17.12> bash testes/setup_cluster.sh` — exit 0, `postgres (PostgreSQL) 17.12`
- `python3 testes/run_tests.py` — exit 0, **53/53 PASS** (`testes/resultados_ajustes_pg17.txt`)
- `python3 testes/run_final_tests.py` — exit 0, **43/43 PASS** (`testes/resultados_ajustes_final_pg17.txt`)
- Cluster parado ao final; cache Python removido depois da execução.

Mocks não são testes reais de banco; PG isolado não é validação do Supabase real. Supabase real: nenhum acesso de escrita, nenhum DDL, nenhuma exclusão.

## Migrations byte a byte inalteradas (início e fim)
- 0001 `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`
- 0002 `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a`
- 0003 candidata `867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6`

## Arquivos alterados (3; +155/−4 vs base local `f7ee64a`)
- `toq/src/lib/account/delete-account.ts`
- `toq/src/lib/account/server-deps.ts`
- `toq/src/lib/account/successor-name.test.ts` (novo)

Diff completo em `DIFF.txt`.

## Classificação
Regressão: **Corrigido e validado** (mocks + PG 17.12 isolado).
