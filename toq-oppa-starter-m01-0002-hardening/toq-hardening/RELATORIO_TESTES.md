# TOQ by OPPA — Relatório de Testes (migration 0002)

## Identificação

- **Projeto:** TOQ by OPPA — Supabase `toq-by-oppa-dev` (ref `ijizigvbiagmwamewdri`).
- **Migration base (congelada):** `0001_init.sql` Revisão 2 — SHA-256
  `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`
  (535 linhas).
- **Migration complementar:** `supabase/migrations/0002_security_hardening.sql`
  — SHA-256 `7d593239628a15adb1de367442dd2eb1c5612f310b505a06cce0add73d91c70d`
  (377 linhas).
- **Data dos testes:** 2026-12-11.
- **Resultado: 129/129 PASS** no runner principal + **5/5 PASS** na
  sonda de trigger. **Nenhuma falha.**

## Ambiente

- **PostgreSQL 17.12** (Ubuntu 17.12-1.pgdg24.04+1, via repositório
  PGDG), cluster isolado em `/tmp/pgdata17`, somente socket Unix
  local (`/tmp/pgsock17`, porta 54400), sem TCP, sem conexão com o
  Supabase real. O servidor roda como o usuário `postgres`
  (o PostgreSQL não roda como root).
- **Stubs:** `testes/setup_stubs.sql` (auth/storage/supabase_realtime,
  papéis `anon`/`authenticated`/`service_role`, `pgcrypto` em
  `extensions`, `search_path` do banco com `extensions` — espelha o
  Supabase real).
- **Dados:** somente fictícios (usuários A–F e G, campainhas e objetos
  de teste).
- **Usuários de teste:** A (criador, `11111111-...`), B (segundo
  proprietário, `22222222-...`), C (terceiro proprietário,
  `33333333-...`), D (membro comum, `44444444-...`), E (não
  relacionado, `55555555-...`), F (criador de outra campainha,
  `66666666-...`), G (novo usuário, `77777777-...`).
- **Sequência:** stubs → 0001 Rev. 2 → captura "antes" → sonda de
  trigger (revoga EXECUTE, testa, restaura) → 0002 → captura "depois"
  → runner (`testes/run_tests.py`).
- **Evidência completa:** `testes/results.txt` (129/129),
  `testes/probe_results.txt` (5/5),
  `testes/run_tests_stdout.txt` (saída completa),
  `testes/validacao_estatica.txt` (0 falhas).

> Observação: durante a validação, o runner e os stubs passaram por
> correções (ver §4). As correções foram em ferramentas de teste, não
> na migration 0002. Os números abaixo são da execução final, após as
> correções, num banco recriado do zero.

---

## 1. Os 18 itens obrigatórios

### Item 1 — Cadastro e trigger de criação de profile — PASS
| Teste | Descrição | Resultado |
|---|---|---|
| T01 | Trigger `handle_new_user` criou 6 profiles | PASS (count=6) |
| T15a | `service_role` cadastra usuário G e o trigger cria o profile | PASS |
| T15b | Profile de G existe (trigger disparou sem EXECUTE) | PASS (count=1) |
| P1 (sonda) | `handle_new_user` cria profile sem EXECUTE | PASS (profiles=1) |

### Item 2 — INSERT de campainha — PASS
| Teste | Descrição | Resultado |
|---|---|---|
| T02 | INSERT de campainha por A (criador) | PASS (id gerado) |
| T09d | B cria campainha D2 sozinho | PASS (id gerado) |
| T15c | A cria campainha D3 (trigger deve disparar sem EXECUTE) | PASS (id gerado) |

### Item 3 — Trigger de inclusão automática do proprietário — PASS
| Teste | Descrição | Resultado |
|---|---|---|
| T03 | Trigger `add_owner_as_member` inseriu A como owner de D1 | PASS (count=1) |
| T15d | A é owner de D3 (trigger disparou) | PASS (count=1) |
| P2 (sonda) | `add_owner_as_member` cria membership sem EXECUTE | PASS (members=1) |

### Item 4 — Geração de short_code — PASS
| Teste | Descrição | Resultado |
|---|---|---|
| T04 | short_code gerado (DEFAULT) no formato `[a-z0-9]{6,12}` | PASS (ex.: `5rktjtvb`) |
| TC1 | `gen_short_code` usa `extensions.gen_random_bytes` (qualificado) | PASS |
| TC2 | `gen_short_code` NÃO usa `gen_random_bytes` sem qualificar | PASS |
| TC3 | short_codes têm 8 caracteres do alfabeto original (sem 0/o/1/l/i) | PASS (`5rktjtvb`, `pt26gen7`, `wchfz9a5`) |
| TC4 | short_codes são únicos entre si | PASS |
| TC5 | Nenhum short_code com caractere ambíguo (0/o/1/l/i) no banco | PASS (count=0) |
| T14g | `authenticated` chama `gen_short_code(8)` e recebe código válido | PASS (`xhe24h9f`) |
| T14o | `service_role` chama `gen_short_code(8)` e recebe código válido | PASS (`wk3pm6m2`) |

### Item 5 — Edição por co-proprietário — PASS
| Teste | Descrição | Resultado |
|---|---|---|
| T05a | A promove B a dono de D1 | PASS (1 linha) |
| T05b | B (co-proprietário) edita o título de D1 | PASS (1 linha) |

### Item 6 — Proteção contra alteração de owner_id — PASS
| Teste | Descrição | Resultado |
|---|---|---|
| T06a | B tenta trocar `owner_id` para si → trigger nega | PASS (`owner_id não pode ser alterado`) |
| T06b | `service_role` tenta trocar `owner_id` → trigger nega | PASS (`owner_id não pode ser alterado`) |
| P4 (sonda) | `prevent_owner_id_change` nega troca de `owner_id` sem EXECUTE | PASS |

### Item 7 — Remoção de membro comum — PASS
| Teste | Descrição | Resultado |
|---|---|---|
| T07a | A promove C a dono e D a membro | PASS (2 linhas) |
| T07b | B remove D (membro comum) | PASS (1 linha) |
| T07c | B reinsere D como membro (restaura estado) | PASS (1 linha) |

### Item 8 — Remoção de outro proprietário quando existe mais de um — PASS
| Teste | Descrição | Resultado |
|---|---|---|
| T08a | B remove C (dono, não é o último) | PASS (1 linha) |
| T08b | B reinsere C como dono (restaura estado) | PASS (1 linha) |

### Item 9 — Bloqueio de remoção do último proprietário — PASS
| Teste | Descrição | Resultado |
|---|---|---|
| T09a | B remove C (dono) e A (criador); sobra só B | PASS (2 linhas) |
| T09b | B tenta remover a própria membership (último dono) → 0 linhas | PASS (0 linhas) |
| T09c | B reinsere A e C como donos (restaura estado) | PASS (2 linhas) |
| T09e | B (dono único de D2) tenta se remover → 0 linhas | PASS (0 linhas) |
| TB8 | B (último dono da campainha-oráculo) tenta se remover → 0 linhas | PASS (0 linhas) |

### Item 10 — Tentativa de acesso por usuário não relacionado — PASS
| Teste | Descrição | Resultado |
|---|---|---|
| T10a | E (não membro) não vê D1 | PASS (count=0) |
| T10b | E não vê membros de D1 | PASS (count=0) |
| T10c | E não lê `ring_events` de D1 | PASS (count=0) |
| T10d | E tenta editar D1 → 0 linhas | PASS (0 linhas) |
| T10e | A (removido e reinserido) vê D1 novamente | PASS (count=1) |
| T11c | E (não membro) não lê messages | PASS (count=0) |
| T12d | E (não membro) não lê a foto | PASS (count=0) |

### Item 11 — Leitura de mensagens e eventos por membros — PASS
| Teste | Descrição | Resultado |
|---|---|---|
| S3 | `service_role` insere `ring_event` (via API) | PASS (id gerado) |
| T11a | D (membro) lê `ring_events` de D1 | PASS (count=1) |
| T11b | D (membro) lê messages de D1 | PASS (count=1) |

### Item 12 — Storage: leitura, upload, substituição e exclusão — PASS
| Teste | Descrição | Resultado |
|---|---|---|
| T12a | D (membro) tenta inserir foto → erro RLS (só dono escreve) | PASS (`row-level security`) |
| T12b | B (dono) faz upload da foto de D1 | PASS (1 linha) |
| T12c | D (membro) lê a foto de D1 | PASS (count=1) |
| T12d | E (não membro) não lê a foto | PASS (count=0) |
| T12e | B (dono) substitui a foto (UPDATE do objeto) | PASS (1 linha) |
| T12f | D (membro) tenta excluir a foto → 0 linhas | PASS (0 linhas) |
| T12g | B (dono) exclui a foto | PASS (1 linha) |
| T12h | B insere caminho inválido → negado por RLS, SEM erro de cast UUID | PASS (`row-level security`, sem `invalid input syntax for type uuid`) |
| T12i | B insere arquivo na raiz (pasta NULL) → negado por RLS | PASS (`row-level security`) |

### Item 13 — Execução direta das funções por anon — PASS
Todas as 11 funções negadas para `anon` com
`permission denied for function` (T13-*):
`is_doorbell_member`, `is_doorbell_owner`, `is_last_owner`,
`is_doorbell_member_by_folder`, `is_doorbell_owner_by_folder`,
`gen_short_code`, `get_public_doorbell`, `handle_new_user`,
`add_owner_as_member`, `prevent_owner_id_change`, `set_updated_at`.
**11/11 PASS.**

### Item 14 — Execução direta das funções por authenticated — PASS
| Teste | Descrição | Resultado |
|---|---|---|
| T14a | A (membro) chama `is_doorbell_member(D1)` → true | PASS (`t`) |
| T14b | E (não membro) chama `is_doorbell_member(D1)` → false | PASS (`f`) |
| T14c | B (dono) chama `is_doorbell_owner(D1)` → true | PASS (`t`) |
| T14d | D (membro) chama `is_doorbell_owner(D1)` → false | PASS (`f`) |
| T14e | B chama `is_doorbell_member_by_folder(D1)` → true | PASS (`t`) |
| T14f | E chama `is_doorbell_member_by_folder(D1)` → false | PASS (`f`) |
| T14g | `authenticated` chama `gen_short_code(8)` → código válido | PASS |
| T14h | `authenticated` NÃO pode chamar `handle_new_user` | PASS (negado) |
| T14i | `authenticated` NÃO pode chamar `add_owner_as_member` | PASS (negado) |
| T14j | `authenticated` NÃO pode chamar `prevent_owner_id_change` | PASS (negado) |
| T14k | `authenticated` NÃO pode chamar `set_updated_at` | PASS (negado) |
| T14l | `authenticated` NÃO pode chamar `get_public_doorbell` | PASS (negado) |
| T14m | `service_role` NÃO pode chamar `handle_new_user` | PASS (negado) |
| T14n | `service_role` NÃO pode chamar `set_updated_at` | PASS (negado) |
| T14o | `service_role` chama `gen_short_code(8)` → código válido | PASS |
| T14p | `service_role` chama `get_public_doorbell` → 1 linha, 9 campos | PASS |

### Item 15 — Execução dos triggers após revogação de EXECUTE — PASS
| Teste | Descrição | Resultado |
|---|---|---|
| T15a/T15b | `handle_new_user` (cadastro → profile) sem EXECUTE | PASS |
| T15c/T15d | `add_owner_as_member` (campainha → owner) sem EXECUTE | PASS |
| T06a/T06b | `prevent_owner_id_change` (nega troca) sem EXECUTE | PASS |
| T15g | UPDATE por dono dispara `set_updated_at` (`updated_at > created_at`) | PASS (`t`) |
| T15h | UPDATE por `service_role` dispara `set_updated_at` | PASS (`t`) |
| P1–P5 (sonda) | Os 4 triggers disparam/negam sem EXECUTE | PASS (5/5) |

### Item 16 — Verificação de search_path das funções — PASS
| Teste | Descrição | Resultado |
|---|---|---|
| T16a | Todas as 11 funções têm `search_path` vazio (`proconfig 'search_path=""'`) | PASS (count=11) |
| T16b | Nenhuma das 11 funções ficou sem `search_path` vazio | PASS (count=0) |

### Item 17 — Verificação dos privilégios efetivos após as alterações — PASS
Matriz de EXECUTE por função e papel verificada com
`has_function_privilege` (33 combinações, T17-*). **33/33 PASS.**
Resumo (ver `COMPARACAO_PRIVILEGIOS.md` para o detalhe):

| Função | anon | authenticated | service_role |
|---|---|---|---|
| `gen_short_code` | não | **sim** | **sim** |
| `set_updated_at` | não | não | não |
| `handle_new_user` | não | não | não |
| `add_owner_as_member` | não | não | não |
| `prevent_owner_id_change` | não | não | não |
| `is_doorbell_member` | não | **sim** | não |
| `is_doorbell_owner` | não | **sim** | não |
| `is_last_owner` | não | **sim** | não |
| `is_doorbell_member_by_folder` | não | **sim** | não |
| `is_doorbell_owner_by_folder` | não | **sim** | não |
| `get_public_doorbell` | não | não | **sim** |

### Item 18 — Regressão das 17 políticas existentes — PASS
| Teste | Descrição | Resultado |
|---|---|---|
| T18a | Existem exatamente 17 políticas (public + storage) | PASS (count=17) |
| T18b | O conjunto das 17 políticas é idêntico ao da 0001 (nomes/tabelas/schemas) | PASS (faltando=[] extras=[]) |
| T18c | `members_delete_owner_or_self` mantém a condição A1 (`not is_last_owner`) | PASS (def. contém `is_doorbell_owner` e `is_last_owner`) |
| T18d | `doorbells_select_member` inalterada (`is_doorbell_member`, sem `owner_id`) | PASS (def. `is_doorbell_member(id)`) |
| — | Diff textual das definições das políticas antes/depois da 0002 | PASS (0 bytes, idênticas) |

As 17 políticas (nomes): `profiles_select_own`,
`profiles_update_own`, `doorbells_select_member`,
`doorbells_insert_owner`, `doorbells_update_owner`,
`doorbells_delete_owner`, `members_select_member`,
`members_insert_owner`, `members_delete_owner_or_self`,
`rings_select_member`, `messages_select_member`,
`push_select_own`, `push_delete_own`, `facades_select_member`,
`facades_insert_owner`, `facades_update_owner`,
`facades_delete_owner`.

---

## 2. Testes complementares (além dos 18 itens)

### 2.1 `is_last_owner` — guarda de membership (oráculo) — PASS (TB0–TB9)
| Teste | Descrição | Resultado |
|---|---|---|
| TB0 | Campainha-oráculo criada (A dono único) | PASS |
| TB1 | E (não membro) chama `is_last_owner(D_oracle, A)` → false (sem vazamento) | PASS (`f`) |
| TB2 | A (dono/membro) chama `is_last_owner(D_oracle, A)` → true | PASS (`t`) |
| TB3 | E chama `is_last_owner(D_oracle, E)` → false | PASS (`f`) |
| TB4 | A promove B a dono da campainha-oráculo | PASS (1 linha) |
| TB5 | B (co-dono) chama `is_last_owner(D_oracle, A)` → false (há outro dono) | PASS (`f`) |
| TB6 | A chama `is_last_owner(D_oracle, B)` → false (há outro dono) | PASS (`f`) |
| TB7 | B remove A da campainha-oráculo (A não é o último dono) → 1 linha | PASS (1 linha) |
| TB8 | B (último dono) tenta se remover → 0 linhas (A1 preservada) | PASS (0 linhas) |
| TB9 | B exclui a campainha-oráculo (limpeza) | PASS (1 linha) |

### 2.2 F1 inalterado pela 0002 — PASS (TF1–TF2)
| Teste | Descrição | Resultado |
|---|---|---|
| TF1 | `INSERT ... RETURNING` continua falhando (0002 não altera F1) | PASS (`row-level security`) |
| TF2 | O `INSERT ... RETURNING` falho não deixou linha parcial | PASS (count=0) |

### 2.3 Cascata e exclusão de campainha — PASS (T19a–T19c)
| Teste | Descrição | Resultado |
|---|---|---|
| T19a0 | A promove B a co-dono de D3 | PASS (1 linha) |
| T19a | B (co-dono) exclui D3 com múltiplos donos | PASS (1 linha) |
| T19b | Memberships de D3 sumiram (cascata) | PASS (count=0) |
| T19c | B exclui D2 (dono único, cascata funciona) | PASS (1 linha) |

### 2.4 Sonda de trigger (antes da 0002) — PASS (P1–P5)
Executada após a 0001 e antes da 0002: revoga EXECUTE das 4 funções
de trigger, testa os 4 triggers e restaura o estado da 0001.
**5/5 PASS** (`testes/probe_results.txt`).
- P1: `handle_new_user` cria profile sem EXECUTE.
- P2: `add_owner_as_member` cria membership sem EXECUTE.
- P3: `set_updated_at` dispara sem EXECUTE (`updated_at > created_at`).
- P4: `prevent_owner_id_change` nega troca de `owner_id` sem EXECUTE.
- P5: `set_updated_at` dispara para `service_role` sem EXECUTE.

---

## 3. Contagem final

| Grupo | Total | PASS | FAIL |
|---|---|---|---|
| Itens 1–12 (funcionais) | 40 | 40 | 0 |
| Item 13 (anon) | 11 | 11 | 0 |
| Item 14 (authenticated) | 16 | 16 | 0 |
| Item 15 (triggers) | 6 | 6 | 0 |
| Item 16 (search_path) | 2 | 2 | 0 |
| Item 17 (privilégios) | 33 | 33 | 0 |
| Item 18 (políticas) | 4 | 4 | 0 |
| Complementares (TB/TC/TF/T19) | 17 | 17 | 0 |
| **Total do runner** | **129** | **129** | **0** |
| Sonda de trigger (P1–P5) | 5 | 5 | 0 |
| Validação estática | — | 0 falhas | 0 |

**Nenhuma falha.** O parecer é **APTO COM RESSALVAS** (ressalvas em
`RESSALVAS.md`; nenhuma delas é um teste falho).

---

## 4. Correções feitas nas ferramentas de teste durante a validação

(Não alteram a migration 0002; listadas para transparência. Detalhe
em `RELATORIO_ANALISE_PERMISSOES.md` §5.)

1. Stubs: papéis criados antes dos GRANTs; `search_path` do banco com
   `extensions`; DML de `service_role` em `auth.users`.
2. Runner: `expect_bool` comparava `'t'`/`'f'` com `"true"`/`"false"`;
   extração de `RING1` incluía a tag `INSERT 0 1`; TC2 com escape
   duplo na f-string; T16 usava `'search_path='` em vez de
   `'search_path=""'`; T17 com o mesmo erro de `expect_bool`; T18c
   com `polcmd` sem cast e colunas erradas de `pg_policy`
   (`polqual`/`polwithcheck`); TC3 rodava como A (sem acesso a D2);
   T19a com B sem membership em D3; sonda com FK de `owner_id`.
3. `setup_cluster.sh`: `initdb`/`pg_ctl` precisam rodar como o usuário
   `postgres` (o PostgreSQL não roda como root).
4. Instalação do PostgreSQL 17: a primeira tentativa via PGDG falhou
   com `NO_PUBKEY` (o keyring GPG estava com permissão 660, ilegível
   para o usuário `_apt`); corrigido com `chmod 644` e reinstalado
   com sucesso (17.12). O serviço reiniciou uma vez no meio do
   trabalho (apagou `/etc` e `/tmp`, mas `~/workspace` sobreviveu
   intacto); o PGDG e as ferramentas (`pgserver`, `sqlparse`) foram
   reinstalados.

---

## 5. Limitações do ambiente de teste (não são falhas)

- `auth.uid()` lê a variável de sessão `app.uid` (no Supabase, lê o
  JWT). O comportamento de RLS foi validado com essa simulação, como
  na auditoria final.
- `storage.foldername()` é reimplementação com a mesma semântica.
- `storage.objects` tem só as colunas usadas pelas políticas.
- `pg_cron` não instalado (o job de retenção está comentado na 0001).
- `wal_level` insuficiente para publicação lógica (aviso inofensivo
  ao criar a publicação Realtime; não afeta os testes).
- O Security Advisor **não** foi executado (é recurso do painel do
  Supabase; ver `SECURITY_ADVISOR.md`).
