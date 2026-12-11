# Regressão final — correção JSON malformado

Base: `41e650fa69bcdf41399246d2ce309313e47fcec6` (leitura, `toq-oppa-m1-dto-v3/`); código local base `201502d`, novo commit local `569229c`.
M1 não aprovada; 0003 não aprovada nem aplicada. Nenhum acesso ao Supabase real.

## Comandos e resultados (ambiente limpo)

| Comando | Resultado | Exit |
|---|---|---:|
| `npm ci` | pacotes instalados | 0 |
| `npm run lint` | sem erros | 0 |
| `npm run typecheck` | sem erros | 0 |
| `npm test` | **191/191** (19 arquivos) | 0 |
| `npm run build` | build completo | 0 |

Novos testes registrados separadamente: **11** em `cancel-json-malformado.test.ts` (handlers reais, dependências externas simuladas). Total anterior 180 → **191**.

Testes com mocks não são testes no Supabase real; nenhum teste real foi executado. Suítes PostgreSQL 17.12 não reexecutadas nesta rodada pontual (migrations inalteradas por hash); evidências anteriores preservadas em `testes/`.

## Hashes das migrations (início e fim, inalteradas)

- 0001 `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`
- 0002 `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a`
- 0003 candidata `867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6`

## Arquivos alterados (2, +201/−2)

- `src/app/api/account/cancel-preparation/route.ts`
- `src/app/api/account/cancel-json-malformado.test.ts` (novo)

Diff completo em `DIFF.txt`.
