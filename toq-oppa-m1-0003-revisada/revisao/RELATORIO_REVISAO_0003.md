# Revisão da candidata 0003 após decisão sobre exclusão do último proprietário

Projeto: TOQ by OPPA — M1 (**não aprovada**)
Data: 2026-12-11
Decisão aplicada: Senhor Jun, 11/12/2026 (transferir propriedade; sem elegível, bloquear; nunca órfã; nunca apagar campainha em cascata de conta).

**Nada foi aplicado no Supabase real.** Sem DDL real, sem deploy, sem push ao GitHub. Migrations 0001 (`ef4a92f4…b34e`) e 0002 (`1b7d66c0…238a`) conferidas no início e no fim, inalteradas.

## O que mudou em relação à candidata anterior

Candidata anterior: SHA-256 `a0e48a876ad1bab3b21e069028f728e3b8565e38c0504437d742fbd96bc3b9ef` (preservada por hash; substituída).
Candidata revisada: `supabase/migrations/0003_security_last_owner.sql`, 632 linhas, SHA-256 `867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6`.

| Ponto | Antes | Revisada |
|---|---|---|
| Cascata de conta removendo último proprietário | Permitida via `pg_trigger_depth() > 1` (podia deixar órfã) | **Bloqueada**: a única cascata permitida é a da exclusão explícita da própria campainha (linha pai inexistente na transação) |
| Conta do criador | Cascata apagava a campainha, mesmo com co-proprietários | **Bloqueada** por trigger em `doorbells` (depth > 1); fluxo correto transfere `owner_id` antes |
| Transferência de propriedade | Inexistente (decisão pendente) | `toq_account_deletion_preview` + `toq_prepare_account_deletion` (service_role-only), critério determinístico, idempotente |
| Sem membro elegível | Conta excluía e campainha ficava órfã | Prepare levanta `23514` com DETAIL (ids/títulos), sem alterar nada; conta não é excluída |
| Rebaixamento owner→member | Não coberto | Trigger BEFORE UPDATE bloqueia rebaixar/trocar identidade do último proprietário |
| `owner_id` | Imutável sem exceção | Imutável, exceto reatribuição autorizada de uso único gravada pela transferência na mesma transação |
| Dois proprietários excluindo contas | Não analisado | Registro de preparação pendente exclui quem já preparou da escolha de sucessor (sem ping-pong de `owner_id`) |
| Deadlocks | `40P01` com `FOR UPDATE` | `FOR NO KEY UPDATE` + ordem determinística de locks + retry no fluxo; resíduo documentado |

## Revisão item a item (pedido D)

- **`private.prevent_last_owner_removal()`** — reescrita sem a permissão genérica de cascata. Membro comum retorna sem lock. Proprietário: trava a campainha (`FOR NO KEY UPDATE`), reconta outros proprietários serializado e bloqueia com `23514`/`doorbell_members_last_owner` se for o último. **VALIDADO** (isolado).
- **`pg_trigger_depth()`** — não é mais usado para permitir remoção de membership. Continua usado só em `doorbells`, onde depth > 1 identifica inequivocamente cascata de FK (a única FK que apaga `doorbells` é `owner_id ← auth.users`), para bloquear apagar campainha por exclusão de conta. **VALIDADO**.
- **Cascatas de exclusão de conta** — três vias analisadas e bloqueadas sem preparação: criador único, criador com co-proprietários, único proprietário não-criador. Com preparação, as três concluem preservando a campainha. **VALIDADO**.
- **Rebaixamento owner→member** — novo trigger BEFORE UPDATE OF role/user_id/doorbell_id. Via `authenticated` nem há policy de UPDATE (0 linhas); via privilegiado, bloqueado se último. **VALIDADO**.
- **Deadlocks `40P01`** — reduzidos (`FOR NO KEY UPDATE` não conflita com `FOR KEY SHARE` das FKs) e contidos: ordem de locks determinística no prepare, abort sem parcial, retry com backoff no fluxo de aplicação. Não eliminados em toda corrida teórica (executor trava a linha-alvo antes do trigger). **PARCIAL** (ver relatório de concorrência).
- **Compatibilidade PG 17.12** — testes executados em PostgreSQL **16.16** isolado (único binário disponível neste ambiente; o 17 usado em rodadas anteriores não está mais presente). O SQL usa apenas recursos estáveis entre 16/17 (`FOR NO KEY UPDATE`, `txid_current()`, jsonb, triggers). Revalidar em 17.12 isolado antes de qualquer aplicação. **PARCIAL**.
- **Permissões/SECURITY DEFINER/search_path** — todas as funções `SECURITY DEFINER`, `search_path=''`, referências qualificadas, sem SQL dinâmico. Funções de trigger e plano em `private` sem EXECUTE para papéis da API; preview/prepare/cancel em `public` com EXECUTE só `service_role` (padrão de `get_public_doorbell`), negado a `anon`/`authenticated` com `42501` testado. Tabelas novas em `private` sem privilégio algum para papéis da API. **VALIDADO** (isolado).
- **Trigger em `auth.users`** — avaliado e **não adotado**: schema gerenciado pelo Supabase; a defesa equivalente é feita nos triggers das tabelas da aplicação (`doorbells`/`doorbell_members`), que abortam a transação de exclusão da conta inteira. **VALIDADO** como decisão de desenho.

## Classificação por requisito

| Requisito | Classe |
|---|---|
| A. Transferência transacional, determinística, preservando membros/dados | VALIDADO (isolado + mocks) |
| A. Impedir transferência para inelegível/removido/inexistente | VALIDADO |
| B. Sem elegível: bloquear, informar campainhas, sem parcial, sem apagar campainha | VALIDADO |
| C. Concorrência/atomicidade/rollback (cenários listados) | VALIDADO, exceto eliminação total de deadlock: PARCIAL |
| D. Revisão da candidata (função, depth, cascatas, rebaixamento, deadlocks) | VALIDADO / PARCIAL (deadlock, PG17) |
| Compatibilidade 0001/0002 congeladas | VALIDADO |
| Fluxo de aplicação servidor | VALIDADO (mocks/build); NÃO VALIDADO contra Supabase real (proibido nesta etapa) |
| Aplicação no Supabase real | BLOQUEADO — aguarda autorização formal específica |

A M1 não está aprovada. A 0003 revisada não está aprovada nem aplicada.
