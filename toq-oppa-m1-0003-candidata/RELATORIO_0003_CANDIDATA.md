# Candidata à migration 0003 — proteção do último proprietário

Projeto: TOQ by OPPA — M1 (**NÃO aprovada**; aprovação exclusiva do Senhor Jun)
Data: 2026-12-11
Autorização: Senhor Jun, 11/12/2026 — exclusivamente preparar a candidata.
**Esta candidata NÃO foi aplicada no Supabase real**, nenhum DDL foi executado em
`toq-by-oppa-dev`, sem deploy, sem M2, sem push ao GitHub.

## Classificação: CANDIDATA PRONTA PARA REVISÃO, COM RESSALVAS

As ressalvas são decisões de desenho registradas abaixo (cascata de exclusão de
conta) e validações que só existem no projeto real após uma futura aplicação
autorizada. Não há defeito conhecido no caminho de remoção direta de membership.

## Arquivo candidato

- `supabase/migrations/0003_security_last_owner.sql` (159 linhas)
- SHA-256: `a0e48a876ad1bab3b21e069028f728e3b8565e38c0504437d742fbd96bc3b9ef`
- Migrations congeladas inalteradas no início e no fim:
  0001 `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`;
  0002 `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a`.
- Formato igual ao das anteriores: sem `BEGIN`/`COMMIT` no arquivo (o único
  `begin` é o bloco PL/pgSQL), todas as instruções transacionais,
  `create or replace function` + `drop trigger if exists` (reaplicável sem erro,
  validado no isolado), comentários de invariante no cabeçalho e nos objetos.

## Desenho

Trigger `doorbell_members_prevent_last_owner_removal`, BEFORE DELETE em
`public.doorbell_members`, função `private.prevent_last_owner_removal()`:

1. `role <> 'owner'` retorna de imediato — membro comum sem lock nem custo.
2. Cascata de FK (`pg_trigger_depth() > 1`) é permitida (ver casos especiais).
3. Exclusão direta de proprietário trava a linha pai
   (`SELECT ... FROM public.doorbells WHERE id = OLD.doorbell_id FOR UPDATE`),
   serializando remoções de proprietários da mesma campainha. Se a campainha já
   não existe nesta transação, permite (limpeza de órfãos).
4. Já serializado, reconta os **outros** proprietários
   (`user_id <> OLD.user_id`). Em READ COMMITTED a recontagem enxerga o estado
   commitado mais recente e as alterações da própria transação — por isso o
   DELETE em lote dos dois proprietários num único comando também aborta.
5. Sem outro proprietário, levanta exceção controlada: SQLSTATE `23514`
   (check_violation), constraint `doorbell_members_last_owner`, mensagem
   "ultimo proprietario nao pode ser removido" + hint, sem dados pessoais.

**Invariante:** nenhuma exclusão direta de membership persiste uma campainha
existente sem proprietário — inclusive via `service_role`/postgres, que ignoram
RLS mas não o trigger (validado).

**Interação com policies:** `members_delete_owner_or_self` e
`private.is_last_owner()` permanecem intactas. No caso sequencial comum a RLS
continua negando com 0 linhas (a aplicação já trata contagem 0); o trigger só
aparece como erro `23514` no caso concorrente ou em DELETE direto privilegiado.
A aplicação mapeia erro de remoção para mensagem genérica hoje; convém, numa
rodada futura autorizada de app, mensagem específica para `23514`/
`doorbell_members_last_owner`. Nenhum código do app foi alterado nesta rodada.

## Permissões, SECURITY DEFINER, search_path

- Função em `private` (não exposto na Data API, sem USAGE para papéis da API —
  padrão da 0002), `search_path = ''`, referências qualificadas, sem SQL
  dinâmico, única entrada é `OLD`.
- `SECURITY DEFINER` justificado: lock da linha pai e recontagem não podem
  depender da visibilidade RLS do chamador, que muda durante a própria remoção
  (ex.: remoção cruzada concorrente) nem da policy de UPDATE de `doorbells`.
  O dono é `postgres`; a função não lê nem devolve dados além da contagem
  interna e da exceção fixa.
- `EXECUTE` revogado explicitamente de `public, anon, authenticated,
  service_role` (validado: chamada direta como `authenticated` → `42501`).
  Invocação por trigger não faz checagem de ACL de chamada direta, mesmo padrão
  validado na 0002.
- Default privileges pós-0002 verificados no isolado: função nova criada por
  `postgres` em `private` nasce sem EXECUTE para anon/authenticated/service_role;
  o revoke explícito é defesa adicional.
- Security Advisor esperado após futura aplicação: sem novos alertas
  previsíveis (função em schema não exposto, sem EXECUTE para API, search_path
  fixo). Não verificado no real — depende de aplicação autorizada.

## Casos especiais analisados

### Exclusão da conta do criador
`doorbells.owner_id ON DELETE CASCADE`: excluir a conta do criador apaga a
campainha mesmo havendo co-proprietários (validado no isolado). Comportamento
pré-existente, **não alterado** por esta candidata; corrigir exigiria mudar o
desenho (ex.: transferir `owner_id`, `ON DELETE SET NULL` + regra, ou bloquear),
o que é decisão separada do Senhor Jun.

### Único proprietário não-criador exclui a conta
`doorbell_members.user_id ON DELETE CASCADE` dispara o trigger em depth > 1.
**Escolha desta candidata: permitir.** Bloquear impediria a exclusão da conta
(LGPD e operação do Supabase Auth: o delete em `auth.users` falharia), trocando
um problema de integridade por um de direito/operação. Consequência assumida e
validada no isolado: a campainha pode ficar sem proprietário por essa via.
Alternativas para decisão do Jun, nenhuma implementada:
(a) bloquear a cascata (invariante absoluta, conta não excluível até transferir
ou apagar a campainha); (b) promover automaticamente outro membro a
proprietário na cascata; (c) apagar a campainha quando o último proprietário
some por cascata; (d) manter a escolha atual + rotina administrativa de
detecção de campainhas sem proprietário. **Decisão pendente do Senhor Jun.**

### Deadlocks
- Remoções de proprietários da **mesma** campainha serializam no lock da linha
  pai; sem deadlock (5/5 auto-remoção e 3/3 cruzada no isolado).
- **Excluir campainha × proprietário saindo**, concorrentes: ordem de locks
  invertida (exclusão da campainha trava pai → membros em cascata; saída trava
  a própria membership → pai no trigger). No isolado, 3/3 terminaram em
  deadlock `40P01` com a exclusão da campainha abortada e a invariante
  preservada (campainha existente com 1 proprietário). É falha segura:
  retry da exclusão conclui. Recomenda-se, em rodada futura de app, retry com
  backoff para `40P01` na exclusão de campainha/remoção de membro.
- **Multi-campainha numa transação** (remover-se de duas campainhas em ordens
  opostas): deadlock possível; validado que no máximo uma transação commita e
  nenhuma campainha fica sem proprietário. O fluxo atual do app é de uma
  campainha por operação; quem fizer lote deve ordenar por `doorbell_id`.
- DELETE em lote de vários membros da mesma campainha: um único lock de pai,
  recontagem por linha enxergando a própria transação; lote com os dois
  proprietários aborta inteiro, lote proprietário+membro com outro proprietário
  restante funciona (validado).

### Fora do alcance desta candidata (registrado, não corrigido)
- `UPDATE` de `role` owner→member (rebaixamento): não há policy de UPDATE em
  `doorbell_members` para `authenticated`; `service_role`/admin poderiam
  rebaixar o último proprietário. Trigger é só de DELETE, conforme a proposta
  autorizada. Decisão futura se quiser cobrir.
- Papéis privilegiados podem desabilitar trigger/`session_replication_role` —
  fora do modelo de ameaça dos papéis da API.
- F1, múltiplos proprietários, `owner_id` imutável e demais decisões preservados.

## Procedimento futuro de aplicação (NÃO executar sem autorização específica)

1. Confirmar no Dashboard/SQL Editor somente leitura: histórico exatamente
   `0001|0001_init` e `20261211165409|security_hardening`; `private` fora dos
   Exposed schemas; hashes 0001/0002/0003 conferidos.
2. Aplicar via `supabase db push` (transação + histórico atômicos) ou SQL Editor
   com `BEGIN; <arquivo> <insert no histórico> COMMIT;` numa única execução.
3. Pós-aplicação: Security Advisor, conferência de função/trigger/permissões,
   smoke test autorizado (dois proprietários, remoção concorrente se viável,
   exclusão de campainha, foto) e monitoramento de logs por `23514`/`40P01`.
4. Rollback, se necessário, exigiria migration nova autorizada
   (`drop trigger` + `drop function`) — não incluído aqui.

## Ressalvas

- Testes em PostgreSQL 16.16 isolado (socket local, sem TCP, stubs, dados
  fictícios); o projeto real é PostgreSQL 17.12 — semântica de locks, triggers
  e FK cascade é a mesma, mas a validação final é pós-aplicação autorizada.
- Nenhum teste no Supabase real; RPC HTTP/PostgREST não executado (a exceção
  `23514` tende a virar HTTP 409 no PostgREST, não confirmado).
- Regressão do app executada sem alterar `src/`: ver EVIDENCIAS_TESTES_0003.md.
- A M1 continua **não aprovada** e a 0003 **não aprovada nem aplicada**; aguarda
  revisão e autorização formal do Senhor Jun, incluindo a decisão sobre a
  cascata de exclusão de conta do único proprietário não-criador.
