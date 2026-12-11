# Correção final — JSON malformado no cancelamento de preparação

Projeto: TOQ by OPPA — M1 (NÃO aprovada; 0003 não aprovada nem aplicada)
Base: commit `41e650fa69bcdf41399246d2ce309313e47fcec6` do leitura, pasta `toq-oppa-m1-dto-v3/`; código local `201502d`.
Data: 2026-12-11.

## Classificação: CORRIGIDA E VALIDADA (mocks de dependências externas)

## Problema

Em `toq/src/app/api/account/cancel-preparation/route.ts`:

```ts
const raw = await req.json().catch(() => ({}));
```

JSON malformado virava `{}` e era aceito pelo schema vazio estrito, interpretando requisição malformada como cancelamento válido e executando a RPC.

## Correção

O corpo é lido como texto e tratado explicitamente:

- **Corpo vazio** (sem bytes, ou só espaços): equivale a `{}` — clientes que fazem POST sem corpo continuam funcionando; cancelamento válido prossegue.
- **Corpo com bytes**: exige `content-type` JSON (`application/json`, com charset, ou `+json`); outro content-type retorna **HTTP 400** sem chamar a RPC.
- **JSON malformado** (bytes inválidos, truncado, lixo após o objeto): **HTTP 400** `INVALID_INPUT`, RPC de cancelamento **não executada**.
- **Schema estrito preservado**: campos extras (incl. `user_id` do navegador), array ou `null` retornam 400 sem chamar a RPC.
- Autenticação/autorização inalteradas: não autenticado é 401 antes de qualquer leitura do corpo; `userId` só da sessão.
- Respostas sem mensagens internas, SQL, UUIDs, tokens ou dados privados; cancelamento válido, idempotente, 503 (RPC indisponível) e 500 genérico inalterados.

## Outras rotas inspecionadas

- `POST /api/account/delete`: `req.json().catch(() => null)` — schema rejeita `null`, JSON malformado já é 400. Sem o problema.
- `POST /api/push/subscribe` (subscribe/unsubscribe) e `POST /api/rtc/token`: mesmo padrão `catch(() => null)`, schema rejeita. Sem o problema.
- `POST /api/bell/ring`: `try/catch` explícito retornando 400. Sem o problema.

Somente `cancel-preparation` tinha `catch(() => ({}))`; nenhuma outra rota foi alterada.

## Testes novos

`src/app/api/account/cancel-json-malformado.test.ts` — **11 testes** invocando o handler real, com sessão/RPC simuladas e spy na RPC:

1. JSON malformado → 400, RPC não chamada.
2. JSON truncado, lixo após objeto e texto não-JSON → 400, RPC não chamada.
3. Corpo vazio sem bytes → 200, cancelamento válido, RPC chamada com o `userId` da sessão.
4. Corpo só com espaços → 200.
5. Content-type inválido (`text/plain`, form-urlencoded) → 400, RPC não chamada.
6. Corpo válido `{}` com charset → 200, mensagem de não desfazer transferências.
7. Campos extras/array/`null` → 400 estrito, RPC não chamada.
8. Cancelamento repetido/idempotente → 200 `cancelled: false`.
9. Não autenticado → 401 (inclusive com JSON malformado), RPC não chamada.
10. RPC indisponível → 503 seguro.
11. Erro interno → 500 genérico.

Cada teste verifica status HTTP efetivo e o JSON retornado, sem `doorbell_id`, `successor_user_id`, `user_id`, UUIDs internos, e-mail, telefone, tokens, mensagens do banco ou objetos RPC brutos (erros simulados carregam SQL/UUID/token propositalmente).

## Arquivos alterados (2, +201/−2 vs base)

- `src/app/api/account/cancel-preparation/route.ts`
- `src/app/api/account/cancel-json-malformado.test.ts` (novo)

Commit local `569229c` (sem push; publicação pelo agente principal). Diff completo em `DIFF.txt`.

## Preservação

Migrations 0001/0002/0003 byte a byte inalteradas (hashes no relatório de regressão), RLS/policies, F1 Opção 2, último proprietário, transferência, retry/backoff, Storage, DTO sem UUIDs, nome do sucessor, sanitização de telefones e testes anteriores intactos. Nenhum acesso ao Supabase real.
