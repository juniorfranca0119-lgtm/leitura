# Evidências de testes — JSON malformado

Data: 2026-12-11. Mocks de dependências externas; nenhum acesso ao Supabase real.

## Novos testes (11) — `cancel-json-malformado.test.ts`

Handler real `POST /api/account/cancel-preparation`, sessão e RPC simuladas, spy de chamadas da RPC, inspeção de status + JSON retornado:

- JSON malformado/truncado/lixo/não-JSON → 400, RPC não chamada.
- Corpo vazio e só espaços → 200, cancelamento válido.
- Content-type inválido com corpo → 400, RPC não chamada.
- `{}` com charset → 200.
- Campos extras/array/`null` → 400 estrito, RPC não chamada.
- Repetido/idempotente → 200 `cancelled: false`.
- Não autenticado → 401, RPC não chamada.
- RPC indisponível → 503; erro interno → 500 genérico.
- Todas as respostas sem `doorbell_id`/`successor_user_id`/`user_id`/UUID/e-mail/telefone/token/SQL/RPC bruto.

## Suíte completa

`npm ci` exit 0; lint exit 0; typecheck exit 0; `npm test` **191/191** (19 arquivos; 180 anteriores + 11 novos); build exit 0.

## PostgreSQL 17.12 isolado

Não reexecutado nesta rodada pontual; migrations inalteradas por hash. Evidências anteriores preservadas em `testes/` (53/53 e 43/43 na rodada v2). PG isolado não é validação do Supabase real.
