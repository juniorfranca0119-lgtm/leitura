# Evidências de testes — fechamento das ressalvas DTO v2

Data: 2026-12-11. Mocks/unitários não são testes no Supabase real; nenhum acesso ao real.

## Novos testes desta rodada (40)

- `toq/src/app/api/account/handlers-http.test.ts` — **12 testes**, handlers reais `POST /api/account/delete` (preview 200, exclusão 200, bloqueio 409, erro 500, Auth Admin API 502, 401, 400) e `POST /api/account/cancel-preparation` (200, idempotente 200, indisponível 503, erro 500, 401, 400), inspecionando status + JSON efetivamente retornado e ausência de `doorbell_id`/`successor_user_id`/`user_id`/UUID/e-mail/telefone/token/mensagem interna/RPC bruto. Dependências externas simuladas: sessão, RPCs e Auth Admin API.
- `toq/src/lib/account/title-sanitization.test.ts` — **28 testes**: 17 formatos telefônicos neutralizados (8 dígitos, 9+, DDD, espaços, parênteses, hífens, +55, embutidos, dígitos espaçados), 9 títulos comuns preservados, UUID/e-mail/URL/vazio/nulo/longo e integração no JSON final do DTO.

Execução isolada dos dois arquivos: 40/40 PASS, exit 0.

## Regressão completa

`npm ci` exit 0; `npm run lint` exit 0; `npm run typecheck` exit 0; `npm test` **180/180, 18 arquivos**, exit 0; `npm run build` exit 0.

## PostgreSQL isolado

Não reexecutado nesta rodada (nenhuma migration alterada; hashes conferidos). Evidências anteriores em `testes/`: suítes PG 17.12 53/53 e 43/43 PASS na entrega v2.
