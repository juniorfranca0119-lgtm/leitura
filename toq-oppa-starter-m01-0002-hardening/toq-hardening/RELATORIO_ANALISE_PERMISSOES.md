# TOQ by OPPA — Relatório de Análise de Permissões (migration 0002)

## Identificação

- **Projeto:** TOQ by OPPA — Supabase `toq-by-oppa-dev` (ref `ijizigvbiagmwamewdri`).
- **Migration base (congelada):** `0001_init.sql` Revisão 2 — SHA-256
  `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`
  (535 linhas).
- **Migration complementar:** `supabase/migrations/0002_security_hardening.sql`
  — SHA-256 `7d593239628a15adb1de367442dd2eb1c5612f310b505a06cce0add73d91c70d`
  (377 linhas).
- **Data dos testes:** 2026-12-11 (PostgreSQL 17.12 isolado, socket local).
- **Parecer:** **APTO COM RESSALVAS** (ver `RESSALVAS.md`).

> **Origem da proposta.** Não foi localizado nenhum arquivo-fonte de
> proposta SQL no workspace (busca em `~/workspace`, uploads e memória;
> só existem cópias da 0001 e os stubs de teste). A migration 0002 foi
> **redigida a partir da especificação** dada pelo usuário na mensagem
> de autorização, revisada criticamente e corrigida conforme os testes
> (ver §6). Nada aqui foi executado no Supabase real.

---

## 1. Resumo executivo

A 0002 redefine as 11 funções da 0001 com `search_path` vazio e
referências de schema qualificadas, e restringe o EXECUTE direto:

| Grupo | Funções | EXECUTE após a 0002 |
|---|---|---|
| Trigger (sem EXECUTE) | `set_updated_at`, `handle_new_user`, `add_owner_as_member`, `prevent_owner_id_change` | Nenhum papel (só o dono `postgres` implicitamente) |
| RLS / Storage (só `authenticated`) | `is_doorbell_member`, `is_doorbell_owner`, `is_last_owner`, `is_doorbell_member_by_folder`, `is_doorbell_owner_by_folder` | Só `authenticated` |
| DEFAULT de coluna | `gen_short_code` | `authenticated` + `service_role` |
| Rota pública | `get_public_doorbell` | Só `service_role` (inalterado) |

- **Nenhuma política, trigger, tabela, bucket ou publicação Realtime
  foi alterada.** O diff das 17 políticas antes/depois da 0002 é vazio
  (`testes/policies_diff.txt`, 0 bytes).
- **Nenhuma função virou SECURITY DEFINER** (as que já eram,
  continuam; as que não eram, continuam não sendo).
- **Nenhuma semântica de trigger ou política foi alterada.**
- **A política `doorbells_select_member` não foi alterada** (continua
  restrita a membros atuais; F1/Opção 2 preservada).
- **Nenhum índice único de proprietário foi criado.**

Resultado dos testes: **129/129 PASS** no runner principal
(`testes/run_tests.py`, `results.txt`) + **5/5 PASS** na sonda de
trigger (`testes/probe_trigger_execute.py`, `probe_results.txt`) +
validação estática **0 falhas** (`testes/validacao_estatica.txt`).

---

## 2. Método

- Cluster PostgreSQL **17.12** isolado (PGDG, Ubuntu 24.04), somente
  socket Unix local (`/tmp/pgsock17`, porta 54400), sem TCP, sem
  conexão com o Supabase real.
- Stubs de `auth`/`storage`/`supabase_realtime` e papéis
  `anon`/`authenticated`/`service_role` em
  `testes/setup_stubs.sql`, adaptados da auditoria final. Desvios
  documentados nos stubs: `auth.uid()` lê a variável de sessão
  `app.uid`; `storage.foldername()` é reimplementação; `pg_cron` não
  instalado; `pgcrypto` em `extensions`; `search_path` do banco
  inclui `extensions` (espelha o Supabase real — sem isso, o
  `gen_random_bytes` sem qualificar da 0001 original não resolve).
- Sequência: stubs → 0001 Rev. 2 → captura de privilégios/políticas
  ("antes") → sonda de trigger (revoga EXECUTE, testa, restaura) →
  0002 → captura ("depois") → runner de testes (129 testes).
- Privilégios efetivos verificados por `has_function_privilege`
  (teste T17) e por execução direta (T13/T14).

---

## 3. Análise por função

### 3.1 `gen_short_code(len int default 8) returns text`

- **Uso:** DEFAULT de `doorbells.short_code`. Avaliado durante o
  INSERT do usuário autenticado.
- **Antes:** `language plpgsql`, `volatile`, **sem `search_path`**;
  usava `gen_random_bytes` sem qualificar (B11). Não é SECURITY
  DEFINER. EXECUTE para PUBLIC (anon, authenticated, service_role).
- **Depois:** `SET search_path = ''`; usa
  `extensions.gen_random_bytes(len)` (qualificado). Corpo, alfabeto
  (31 caracteres, sem 0/o/1/l/i) e comprimento padrão (8) inalterados.
  Continua não sendo SECURITY DEFINER.
- **EXECUTE:** revogado de PUBLIC e `anon`; concedido a
  `authenticated` e `service_role`.
- **Justificativa:** o DEFAULT é avaliado no contexto do usuário que
  faz o INSERT; sem EXECUTE para `authenticated`, a criação de
  campainha falharia. `service_role` precisa para inserts
  administrativos. `anon` não precisa (não cria campainha).
- **Evidência:** T02 (INSERT por A funciona), T04 (short_code
  gerado), T13 (anon negado), T14g/T14o (authenticated e service_role
  executam), TC1/TC2 (qualificado), TC3–TC5 (alfabeto/comprimento/
  unicidade), T17 (matriz).

### 3.2 `set_updated_at() returns trigger`

- **Uso:** trigger `doorbells_updated_at` (BEFORE UPDATE em
  `doorbells`); atualiza `updated_at` com `now()`.
- **Antes:** `language plpgsql`, **sem `search_path`**; não é SECURITY
  DEFINER. EXECUTE para PUBLIC.
- **Depois:** `SET search_path = ''` (usa só `now()`, do pg_catalog,
  sempre resolvido mesmo com `search_path` vazio). Continua não sendo
  SECURITY DEFINER.
- **EXECUTE:** revogado de PUBLIC, `anon`, `authenticated` e
  `service_role` (nenhum papel pode chamá-la diretamente).
- **Justificativa:** função de trigger. O PostgreSQL invoca a função
  de trigger diretamente, sem checagem de ACL de EXECUTE. Comprovado
  por testes (não por teoria): a sonda P3/P5 e os testes T15g/T15h
  mostram que o trigger dispara (updated_at muda) mesmo sem EXECUTE,
  para `authenticated` e para `service_role`.
- **Evidência:** sonda P3/P5 (5/5), T15g/T15h, T13/T14k/T14n (chamada
  direta negada), T17.

### 3.3 `handle_new_user() returns trigger`

- **Uso:** trigger em `auth.users` (AFTER INSERT); cria o profile em
  `public.profiles`.
- **Antes:** `language plpgsql`, SECURITY DEFINER,
  `SET search_path = public`. EXECUTE para PUBLIC.
- **Depois:** SECURITY DEFINER, `SET search_path = ''`. Referências
  já qualificadas (`public.profiles`; `coalesce`/`split_part` são
  pg_catalog).
- **EXECUTE:** revogado de PUBLIC, `anon`, `authenticated` e
  `service_role`.
- **Justificativa:** função de trigger (mesma razão de 3.2). Comprovado:
  sonda P1 e testes T01/T15a/T15b mostram que o cadastro cria o
  profile mesmo sem EXECUTE.
- **Evidência:** sonda P1 (5/5), T01, T15a/T15b, T13/T14h/T14m
  (chamada direta negada), T17.

### 3.4 `add_owner_as_member() returns trigger`

- **Uso:** trigger em `doorbells` (AFTER INSERT); insere o criador
  como `owner` em `doorbell_members`.
- **Antes:** `language plpgsql`, SECURITY DEFINER,
  `SET search_path = public`. EXECUTE para PUBLIC.
- **Depois:** SECURITY DEFINER, `SET search_path = ''`. Referência já
  qualificada (`public.doorbell_members`).
- **EXECUTE:** revogado de PUBLIC, `anon`, `authenticated` e
  `service_role`.
- **Justificativa:** função de trigger (mesma razão de 3.2). Comprovado:
  sonda P2 e testes T03/T15c/T15d mostram que a criação de campainha
  insere o proprietário mesmo sem EXECUTE.
- **Evidência:** sonda P2 (5/5), T03, T15c/T15d, T13/T14i (chamada
  direta negada), T17.

### 3.5 `prevent_owner_id_change() returns trigger`

- **Uso:** trigger em `doorbells` (BEFORE UPDATE); impede alteração
  de `owner_id` (regra de múltiplos proprietários, Revisão 2).
- **Antes:** `language plpgsql`, SECURITY DEFINER,
  `SET search_path = public`. EXECUTE para PUBLIC.
- **Depois:** SECURITY DEFINER, `SET search_path = ''`. Não acessa
  tabelas nem usa nomes não qualificados (só compara OLD/NEW).
- **EXECUTE:** revogado de PUBLIC, `anon`, `authenticated` e
  `service_role`.
- **Justificativa:** função de trigger (mesma razão de 3.2). Comprovado:
  sonda P4 e testes T06a/T06b mostram que a tentativa de trocar
  `owner_id` é negada (exceção `owner_id não pode ser alterado`)
  mesmo sem EXECUTE, para `authenticated` e para `service_role`.
- **Evidência:** sonda P4 (5/5), T06a/T06b, T13/T14j (chamada direta
  negada), T17.

### 3.6 `is_doorbell_member(p_doorbell uuid) returns boolean`

- **Uso:** helper de RLS. Chamado pelas políticas de SELECT de
  `doorbells`, `doorbell_members`, `ring_events` e `messages`.
- **Antes:** `language sql`, `stable`, SECURITY DEFINER,
  `SET search_path = public`. EXECUTE para PUBLIC.
- **Depois:** SECURITY DEFINER, `SET search_path = ''`. Referências
  já qualificadas (`public.doorbell_members`, `auth.uid()`).
- **EXECUTE:** revogado de PUBLIC e `anon`; mantido para
  `authenticated`. `service_role` não precisa (ignora RLS com
  BYPASSRLS).
- **Justificativa:** as políticas de SELECT são avaliadas durante as
  consultas dos usuários autenticados; sem EXECUTE para
  `authenticated`, os membros não conseguiriam ler nada. `anon` não
  precisa (não há política que o deixe ler essas tabelas).
- **Evidência:** T10a/T10b/T10c/T10e (não-membro não vê; membro vê),
  T11a (membro lê eventos), T14a/T14b (chamada direta por membro e
  não-membro retorna o valor correto), T13 (anon negado), T17.

### 3.7 `is_doorbell_owner(p_doorbell uuid) returns boolean`

- **Uso:** helper de RLS. Chamado pelas políticas de UPDATE/DELETE
  de `doorbells`, INSERT/DELETE de `doorbell_members` e pelas
  políticas do Storage (via `is_doorbell_owner_by_folder`).
- **Antes:** `language sql`, `stable`, SECURITY DEFINER,
  `SET search_path = public`. EXECUTE para PUBLIC.
- **Depois:** SECURITY DEFINER, `SET search_path = ''`. Referências
  já qualificadas.
- **EXECUTE:** revogado de PUBLIC e `anon`; mantido para
  `authenticated`. `service_role` não precisa (ignora RLS).
- **Justificativa:** mesma de 3.6 — as políticas de escrita dos
  donos são avaliadas durante operações de usuários autenticados.
- **Evidência:** T05b (co-proprietário edita), T07/T08 (remoção de
  membros), T12b/T12e/T12g (Storage por dono), T14c/T14d, T13, T17.

### 3.8 `is_last_owner(p_doorbell uuid, p_user uuid) returns boolean`

- **Uso:** proteção do último proprietário (A1). Chamado pela política
  `members_delete_owner_or_self` de `doorbell_members`.
- **Antes:** `language sql`, `stable`, SECURITY DEFINER,
  `SET search_path = public`. EXECUTE para PUBLIC. **Qualquer usuário
  autenticado podia chamá-la diretamente** com (doorbell, usuário)
  arbitrários e descobrir se aquele usuário era o (último)
  proprietário de uma campainha com a qual não tinha relação
  (oráculo de informação).
- **Depois:** SECURITY DEFINER, `SET search_path = ''`, **com guarda
  de membership**. A função só responde de forma verdadeira a quem é
  membro da campainha (`public.is_doorbell_member(p_doorbell)`, que
  usa o `auth.uid()` do chamador). Para quem não tem relação com a
  campainha, retorna `false` sem revelar nada. A lógica A1 original
  é preservada dentro da guarda (existe owner = p_user E não existe
  outro owner).
- **EXECUTE:** revogado de PUBLIC e `anon`; mantido para
  `authenticated` (a política de DELETE a chama durante as exclusões
  dos usuários autenticados). `service_role` não precisa (ignora RLS).
- **Justificativa da guarda:** a política `members_delete_owner_or_self`
  só avalia linhas de campainhas das quais o chamador é dono ou das
  quais é o próprio membro — ou seja, o chamador sempre é membro
  quando a função é chamada pela política. A guarda não bloqueia
  nenhuma operação legítima (comprovado nos testes TB4/TB7/TB8 e
  T07/T08/T09). Para chamadas diretas fora da política, a guarda
  fecha o oráculo (TB1/TB3).
- **Evidência:** TB1–TB9 (oráculo fechado; membro recebe a resposta
  verdadeira; co-donos e último dono se comportam como esperado),
  T09a/T09b/T09e (A1 preservada), T13 (anon negado), T17.

### 3.9 `is_doorbell_member_by_folder(p_folder text) returns boolean`

- **Uso:** helper do Storage. Chamado pela política
  `facades_select_member` (leitura de fotos por membros).
- **Antes:** `language plpgsql`, `stable`, SECURITY DEFINER,
  `SET search_path = public`. EXECUTE para PUBLIC.
- **Depois:** SECURITY DEFINER, `SET search_path = ''`. Referência já
  qualificada (`public.is_doorbell_member`). Cast seguro para UUID
  (retorna `false` em vez de erro — correção A2 preservada).
- **EXECUTE:** revogado de PUBLIC e `anon`; mantido para
  `authenticated`. `service_role` não precisa (ignora RLS).
- **Justificativa:** a política de leitura do Storage é avaliada
  durante as leituras de fotos pelos membros autenticados.
- **Evidência:** T12c/T12d (membro lê; não-membro não lê), T12h/T12i
  (caminho inválido negado sem erro de cast), T14e/T14f, T13, T17.

### 3.10 `is_doorbell_owner_by_folder(p_folder text) returns boolean`

- **Uso:** helper do Storage. Chamado pelas políticas
  `facades_insert_owner`, `facades_update_owner` e
  `facades_delete_owner` (escrita de fotos só por donos).
- **Antes:** `language plpgsql`, `stable`, SECURITY DEFINER,
  `SET search_path = public`. EXECUTE para PUBLIC.
- **Depois:** SECURITY DEFINER, `SET search_path = ''`. Referência já
  qualificada (`public.is_doorbell_owner`). Cast seguro (A2).
- **EXECUTE:** revogado de PUBLIC e `anon`; mantido para
  `authenticated`. `service_role` não precisa (ignora RLS).
- **Justificativa:** as políticas de escrita do Storage são avaliadas
  durante as operações dos donos autenticados.
- **Evidência:** T12a/T12b/T12e/T12f/T12g (membro não escreve; dono
  escreve/substitui/exclui), T12h/T12i, T13, T17.

### 3.11 `get_public_doorbell(p_code text) returns table`

- **Uso:** rota pública `/c/[code]` (via API com `service_role`).
  Retorna só os campos públicos da campainha.
- **Antes:** `language sql`, `stable`, SECURITY DEFINER,
  `SET search_path = public`. EXECUTE já revogado de
  public/anon/authenticated e concedido só a `service_role` (0001).
- **Depois:** SECURITY DEFINER, `SET search_path = ''`. Referências
  já qualificadas (`public.doorbells`; `lower` é pg_catalog).
  EXECUTE reafirmado (idempotente): revogado de public, anon e
  authenticated; concedido só a `service_role`. **Nenhuma mudança de
  contrato** (colunas e semântica mantidas).
- **Justificativa:** a função já estava corretamente restrita na 0001;
  a 0002 só endurece o `search_path` e reafirma os privilégios.
- **Evidência:** T14l (authenticated negado), T14p (service_role
  recebe 1 linha com 9 campos), T13 (anon negado), T17.

---

## 4. O que a 0002 NÃO faz

- Não altera tabelas, colunas, tipos, índices, políticas, triggers,
  buckets, publicação Realtime ou contratos.
- Não cria novas funções SECURITY DEFINER.
- Não altera a política `doorbells_select_member` (F1/Opção 2 intacta).
- Não cria índice único de proprietário.
- Não permite que usuários removidos continuem lendo campainhas
  (T10a–T10e, T11c).
- Não executa nada no Supabase real.

---

## 5. Correções feitas na proposta inicial (durante a validação)

A especificação original foi seguida, mas a validação encontrou e
corrigiu estes pontos:

1. **Stubs de teste — ordem de criação dos papéis.** O
   `setup_stubs.sql` inicial fazia `GRANT ... TO authenticated`
   antes de criar os papéis, o que abortava os stubs
   (`role "authenticated" does not exist`) e impedia a aplicação da
   0001. Corrigido: os papéis são criados antes de qualquer GRANT.
2. **Stubs — `search_path` do banco.** A 0001 original usa
   `gen_random_bytes` sem qualificar (B11) e o `pgcrypto` está em
   `extensions`; sem `extensions` no `search_path`, o DEFAULT
   `gen_short_code(8)` falhava no cluster isolado. Corrigido: o banco
   de testes tem `search_path = "$user", public, extensions`
   (espelha o Supabase real). A 0002 não depende disso (usa
   `extensions.gen_random_bytes` qualificado e `search_path` vazio).
3. **Stubs — DML de `service_role` em `auth.users`.** O `service_role`
   só tinha SELECT em `auth`; a sonda precisava inserir usuários como
   `service_role` (caminho do Auth Admin). Corrigido: concedido
   INSERT/UPDATE/DELETE em `auth.users` ao `service_role`.
4. **Runner — `expect_bool`.** Comparava a saída do psql (`'t'`/`'f'`)
   com `"true"`/`"false"`, gerando falsos FAILs em T14/T15/TB.
   Corrigido para comparar `'t'`/`'f'`.
5. **Runner — extração de `RING1`.** O `INSERT ... RETURNING id`
   devolve o id e a tag `INSERT 0 1`; o id capturado vinha com a tag
   e o INSERT da mensagem falhava (UUID inválido), deixando T11b
   com 0 linhas. Corrigido: usa só a primeira linha da saída.
6. **Runner — TC2.** A f-string de evidência tinha escape duplo e
   quebrava a regex (`missing ), unterminated subpattern`), abortando
   o runner no meio. Corrigido: calcula o resultado uma vez e usa um
   booleano simples na evidência.
7. **Runner — T16.** O `proconfig` de `SET search_path = ''` é
   armazenado como o elemento `'search_path=""'` (não `'search_path='`).
   Corrigido: a checagem usa `'search_path=""' = ANY(proconfig)`.
8. **Runner — T17.** Mesma causa de (4): comparava `'t'`/`'f'` com
   `"true"`/`"false"`. Corrigido.
9. **Runner — T18c.** `polcmd` é do tipo `"char"`; `polcmd || ...`
   é ambíguo (`operator is not unique`). Corrigido: `polcmd::text`.
   Também corrigido o nome das colunas de `pg_policy`
   (`polqual`/`polwithcheck`, não `qual`/`with_check`).
10. **Runner — TC3.** A consulta rodava como `authenticated` (A),
    que não é membro de D2 e por isso só via 2 dos 3 short_codes.
    Corrigido: roda como superusuário (sem RLS).
11. **Runner — T19a.** B tentava excluir D3 sem ser membro dela
    (D3 foi criada por A). Corrigido: A promove B a co-dono de D3
    antes da exclusão.
12. **Probe — FK.** A sonda inseria a campainha com `owner_id = A`
    sem que A existisse em `auth.users` (FK). Corrigido: a sonda
    insere A e B em `auth.users` antes dos testes.

Nenhuma dessas correções alterou a **semântica** da 0002; todas foram
em stubs/runner/sonda (ferramentas de teste), não na migration.

---

## 6. Evidências

- `testes/privileges_before.txt` e `testes/privileges_after.txt` —
  definição das funções (`prosecdef`, `proconfig`, `proacl`) e matriz
  efetiva de EXECUTE por papel (33 combinações).
- `testes/policies_before.txt`, `testes/policies_after.txt`,
  `testes/policies_diff.txt` (0 bytes — idênticas).
- `testes/results.txt` — 129/129 PASS.
- `testes/probe_results.txt` — 5/5 PASS (sonda de trigger).
- `testes/validacao_estatica.txt` — 0 falhas.
- `testes/run_tests_stdout.txt` — saída completa do runner.
- `COMPARACAO_PRIVILEGIOS.md` — antes/depois por função e papel.
- `RELATORIO_TESTES.md` — resultados individuais dos 18 itens.
- `SECURITY_ADVISOR.md` — mapeamento dos avisos.

---

## 7. Parecer

**APTO COM RESSALVAS** para futura aplicação (que depende de
aprovação formal). As ressalvas estão em `RESSALVAS.md`. A migration
preserva os comportamentos legítimos (129/129 testes) e impede os
acessos indevidos testados (anon negado em todas as 11 funções;
oráculo `is_last_owner` fechado; último proprietário protegido;
usuário removido sem acesso). Ela não deve ser declarada pronta
apenas por executar sem erro — o parecer acima baseia-se nos testes
de comportamento, não só na aplicação limpa do SQL.
