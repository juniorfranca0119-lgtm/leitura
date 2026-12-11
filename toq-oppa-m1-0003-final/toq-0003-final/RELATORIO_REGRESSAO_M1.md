# Regressão da aplicação M1 — rodada final

Projeto: TOQ by OPPA — M1 (NÃO aprovada) · Candidata 0003 (NÃO aprovada, NÃO aplicada)
Commit-base obrigatório: `70902828f4b170969e949eea631413ab6566f39f` (leitura, `toq-oppa-m1-0003-revisada/`)
Código local conferido idêntico à base (src/ e migrations, diff vazio); commit local do app `47dd7e79`, sem alterações nesta rodada, sem push.
Hashes: 0001 `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e` · 0002 `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a` · 0003 candidata `867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6` (inalterada nesta rodada).
Supabase real: nenhum acesso, nenhum DDL, nenhuma operação real.

Sem alterações de código nesta rodada (interface é só proposta/mockup; candidata 0003 inalterada). Novo commit: nenhum. Diff vs commit-base: nenhum arquivo do app alterado.

| Comando | Exit | Resultado |
|---|---|---|
| `npm ci` | 0 | dependências instaladas do lockfile |
| `npm run lint` | 0 | sem erros |
| `npm run typecheck` | 0 | sem erros |
| `npm test` | 0 | **74/74 testes** (11 arquivos), incluindo F1, delete-account (7, mocks), Storage, membros, segurança |
| `npm run build` | 0 | rotas geradas, incluindo `/api/account/delete` |

Preservado: F1 Opção 2 (UUID do cliente, INSERT sem `.select()`, SELECT separado, retry mesmo UUID), proteção contra dupla submissão, multi-proprietários, RLS, privacidade, correção de Storage (foto antes da campainha). Sem credenciais em arquivos/logs/ZIP. Testes do app são unitários/mocks — não são testes contra Supabase real.
