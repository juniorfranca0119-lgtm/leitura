# Ressalva 1 — Testes dos handlers HTTP reais

Projeto: TOQ by OPPA — M1 (NÃO aprovada; 0003 candidata não aprovada nem aplicada)
Base: commit `c4767f4051e68d87154356c1e960cb6752877a75` do leitura, pasta `toq-oppa-m1-dto-final-v2/`
Data: 2026-12-11

## Classificação: CORRIGIDA E VALIDADA (mocks de dependências externas)

## Método

Novo arquivo `toq/src/app/api/account/handlers-http.test.ts` (12 testes) que importa e invoca os handlers reais `POST` de `src/app/api/account/delete/route.ts` e `src/app/api/account/cancel-preparation/route.ts`, com apenas as dependências externas simuladas via `vi.mock`: sessão (`@/lib/supabase/server`) e dependências servidor (`@/lib/account/server-deps`, ou seja, RPCs e Auth Admin API). Todo o restante é o código real da rota: autenticação, validação Zod estrita, fluxo `deleteAccount`/`previewAccountDeletion`/`cancelAccountDeletionPreparation`, DTO seguro e montagem da `NextResponse`.

Foi adicionado `toq/vitest.config.ts` apenas com o alias `@` → `./src`, idêntico ao `tsconfig`, para o Vitest resolver os imports das rotas. Nenhuma refatoração de comportamento foi necessária.

Cada teste inspeciona o status HTTP e o texto JSON efetivamente retornado (`res.text()` + `JSON.parse`), verificando ausência de: `doorbell_id`, `successor_user_id`, `user_id`, UUIDs internos (regex e valores concretos de usuário/sucessor/campainhas), e-mail, telefones do título e do nome do sucessor, token (`eyJ`), `service_role`, mensagens internas do banco (SQL, schema `private`) e objetos RPC brutos. Os erros simulados carregam propositalmente SQL, UUIDs, e-mail, telefone e token na mensagem interna, para provar que nada disso vaza.

## Cenários cobertos

`POST /api/account/delete`:
- preview: 200, DTO seguro, título com telefone fixo de 8 dígitos neutralizado para "Campainha", nome do sucessor (e-mail) no fallback neutro, `item_index` sequencial;
- exclusão/preparação bem-sucedida: 200 `deleted: true`;
- bloqueio: 409 com itens `blocked` sanitizados;
- erro interno de preview: 500 genérico;
- falha da Auth Admin API após prepare: 502 `ACCOUNT_NOT_DELETED`, `retryable: true`;
- não autenticado: 401;
- entrada inválida: 400, incluindo `user_id` enviado pelo navegador e corpo não-JSON.

`POST /api/account/cancel-preparation`:
- cancelamento: 200 explicando que não desfaz transferências confirmadas;
- repetido/inexistente: 200 idempotente, `cancelled: false`;
- RPC indisponível (0003 não aplicada): 503 seguro;
- erro interno: 500 genérico;
- não autenticado: 401; corpo com `user_id`: 400.

## Limites

Testes com mocks de sessão/RPC/Admin API — não são testes no Supabase real, que não foi acessado. A validação do fluxo contra o banco real continua bloqueada por autorização (0003 não aplicada).
