# TOQ by OPPA — Relatório de testes da revisão RPC da 0002

## 1. Resumo

| Conjunto | PASS | FAIL | Não executados |
|---|---:|---:|---:|
| Sonda de mecanismos (`probe_rpc_mechanisms.py`) | 13 | 0 | 0 |
| Runner principal (`run_tests.py`) | 157 | 0 | 0 |
| Validação estática (`validate_0002.py`) | 50 verificações OK | 0 falhas | 0 |
| Diffs normalizados | 2 arquivos com 0 bytes | 0 | 0 |

Parecer associado: **APTO COM RESSALVAS** (ver
`RELATORIO_REVISAO_RPC.md` e `RESSALVAS_REVISAO.md`).

Hashes:

- 0001 congelada:
  `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`
- 0002 anterior não aplicada:
  `7d593239628a15adb1de367442dd2eb1c5612f310b505a06cce0add73d91c70d`
- 0002 revisada, 420 linhas:
  `5000fde173a397d938aeae605629dfe818f19cd5fc650b55780bd81b727633d8`

## 2. Ambiente

- PostgreSQL 17.12 isolado:
  `PostgreSQL 17.12 (Ubuntu 17.12-1.pgdg24.04+1) on x86_64-pc-linux-gnu`.
- Somente socket Unix local `/tmp/pgsock17-revisao`, porta 54401,
  `listen_addresses=''` (sem TCP).
- Sem conexão com o Supabase real; nenhum SQL remoto executado.
- Bancos de teste:
  - `toqtest_old`: stubs + 0001 + 0002 anterior (contraste);
  - `toqtest`: stubs + 0001 → sonda → 0002 revisada → runner.
- Stubs de `auth`, `storage` e `supabase_realtime`; `pgcrypto` em
  `extensions`; somente dados fictícios.
- Os stubs modelam default privileges de projetos Supabase existentes:
  funções novas em `public` recebem EXECUTE direto de `anon`,
  `authenticated` e `service_role`, além do EXECUTE global a PUBLIC.
- Papéis simulados: A criador/proprietário, B segundo proprietário,
  C terceiro proprietário, D membro comum, E não relacionado,
  F criador de outra campainha, além de `anon`, `authenticated` e
  `service_role`.

Desvios em relação ao Supabase real: `auth.uid()` lê variável de sessão
`app.uid`, não JWT; `storage.foldername()` é reimplementada;
`storage.objects` tem só as colunas usadas pelas políticas; não há
PostgREST, Storage real, Realtime real nem Security Advisor.

## 3. Modelagem honesta de RPC

No cluster isolado **não há PostgREST**. Portanto, os testes não
executaram uma chamada HTTP RPC real. A exposição RPC foi modelada por:

1. schema de cada função (`public` exposto por padrão; `private` só se
   for adicionado à configuração da Data API);
2. EXECUTE efetivo por papel (`has_function_privilege`, matriz T17);
3. USAGE/CREATE em `private` (`has_schema_privilege`, TRPC-usage-*);
4. chamadas SQL diretas qualificadas como `anon`, `authenticated` e
   `service_role` (T13, T14, TRPC-service-*).

Resultado final: 10 funções internas estão em `private`; no schema
exposto `public` resta só `get_public_doorbell`, executável apenas por
`service_role`. Nenhum papel da API tem USAGE/CREATE em `private`, logo
chamadas SQL diretas qualificadas a `private.*` são negadas com
`permission denied for schema private`, mesmo quando existe EXECUTE
para avaliação de política/DEFAULT.

A confirmação RPC real — função não encontrada/não exposta via Data API
como `anon`/`authenticated` — só pode ser feita após futura aplicação
autorizada no projeto real.

## 4. Sonda de mecanismos — 13/13

Evidências: `testes/probe_rpc_stdout.txt` e
`testes/probe_rpc_results.txt`.

| ID | Verificação | Resultado |
|---|---|---|
| P0 | Setup cria campainha da sonda | PASS |
| P1 | Antes da revogação, A lê a própria campainha | PASS |
| P2 | Sem EXECUTE no helper, SELECT legítimo falha com `permission denied for function is_doorbell_member` | PASS |
| P3 | Restaurado EXECUTE, A volta a ler | PASS |
| P4 | Transação de movimentação com `SET SCHEMA` executa | PASS |
| P5 | Política passa a referenciar `private_probe.is_doorbell_member` | PASS |
| P6 | Trigger passa a referenciar `private_probe.set_updated_at` | PASS |
| P7 | DEFAULT passa a referenciar `private_probe.gen_short_code(8)` | PASS |
| P8 | Com USAGE+EXECUTE, SELECT legítimo funciona | PASS |
| P9 | INSERT com DEFAULT movido gera código de 8 caracteres | PASS |
| P10 | Rollback restaura funções em `public` | PASS |
| P11 | Sem USAGE, política e DEFAULT funcionam só com EXECUTE | PASS |
| P12 | Sem USAGE, chamada SQL direta qualificada é negada no schema | PASS |

Conclusão da sonda: EXECUTE de `authenticated` é necessário; USAGE em
`private` não é. A migration final, portanto, não concede USAGE a
nenhum papel da API.

## 5. Runner principal — 157/157

Evidências completas: `testes/results.txt` e
`testes/runner_stdout.txt`. Abaixo, os grupos e os resultados
individuais relevantes; todos os 157 testes passaram.

### 5.1 Cadastro, criação e short_code

- T01: trigger `handle_new_user` criou 6 profiles.
- T02: A inseriu campainha sem RETURNING (fluxo F1 Opção 2).
- T04: `short_code` gerado pelo DEFAULT no formato esperado.
- T03: trigger `add_owner_as_member` inseriu A como owner.
- S3: `service_role` inseriu ring_event pela via de API simulada.

### 5.2 Múltiplos proprietários, membros e A1

- T05a/T05b: B promovido a co-proprietário e editou a campainha.
- T06a/T06b: troca de `owner_id` negada para co-proprietário e para
  `service_role`.
- T07a–T07c: membro comum D promovido, removido e reinserido.
- T08a/T08b: proprietário C removido quando havia outros e reinserido.
- T09a–T09e: remoção até sobrar um proprietário; último proprietário
  não remove a própria membership (DELETE 0), inclusive dono único.
- T19a0–T19c: exclusão de campainha com múltiplos donos, cascata de
  memberships e exclusão por dono único.

### 5.3 Não-membros, eventos e mensagens

- T10a–T10d: E não vê campainha, membros ou ring_events e não edita.
- T10e: usuário reinserido volta a ver a campainha.
- T11a/T11b: membro D lê ring_events e messages.
- T11c: E não lê messages.

### 5.4 Storage

- T12a: membro comum não insere foto (RLS).
- T12b/T12c: proprietário faz upload; membro lê.
- T12d: não-membro não lê.
- T12e/T12g: proprietário substitui e exclui a foto.
- T12f: membro comum não exclui a foto (DELETE 0).
- T12h: caminho não-UUID negado por RLS, sem erro de cast UUID.
- T12i: arquivo na raiz/pasta NULL negado por RLS.

### 5.5 Chamadas diretas e fronteira RPC modelada

- T13-*: `anon` não chama nenhuma das 11 funções diretamente.
- T14a–T14r: `authenticated` não chama helpers, `gen_short_code` nem
  triggers diretamente; erro é `permission denied for schema private`.
- T14l: `authenticated` não chama `get_public_doorbell`.
- T14m–T14o: `service_role` não chama triggers nem `gen_short_code`
  diretamente por nome qualificado.
- T14p: `service_role` chama `get_public_doorbell` e recebe 1 linha
  com 9 campos.
- TRPC1: 10 funções internas em `private`.
- TRPC2: em `public` resta só `get_public_doorbell` das 11.
- TRPC-usage-*: USAGE/CREATE em `private` = `false|false` para `anon`,
  `authenticated` e `service_role`.
- TRPC-service-*: `service_role` não chama os cinco helpers.
- TRPC-anon-tabela: `anon` não lê `doorbells`.

### 5.6 Triggers sem EXECUTE direto

- T15a/T15b: cadastro por `service_role` cria profile via trigger.
- T15c/T15d: criação de campainha dispara `add_owner_as_member`.
- T15g/T15h: UPDATE por proprietário e por `service_role` dispara
  `set_updated_at`.
- T06a/T06b: `prevent_owner_id_change` nega troca de `owner_id`.

### 5.7 `is_last_owner` / oráculo

A lógica da guarda foi avaliada como dono (`postgres`) com `auth.uid()`
simulado, porque `authenticated` não tem USAGE para chamada direta
(T14q). As remoções reais foram executadas como `authenticated`.

- TB0: campainha-oráculo criada com A dono único.
- TB1: não-membro E recebe `false` sobre A.
- TB2: membro/dono A recebe `true` sobre si quando é último dono.
- TB3: E recebe `false` sobre si; nada é revelado.
- TB4: B promovido a co-dono.
- TB5/TB6: com dois donos, respostas sobre A/B são `false`.
- TB7: B remove A quando A não é o último dono.
- TB8: B, último dono, não se remove (DELETE 0).
- TB9: limpeza da campainha-oráculo.

### 5.8 `gen_short_code`

Comprimentos avaliados como dono para testar a lógica, pois chamada
direta por papéis da API é negada por falta de USAGE (T14g/T14o). O
DEFAULT real foi provado em T02/T04 e TC12.

- TC1/TC2: usa `extensions.gen_random_bytes` qualificado e nenhum uso
  sem qualificar.
- TC3: códigos gerados têm 8 caracteres do alfabeto original.
- TC4: códigos gerados são únicos entre si.
- TC5: nenhum `short_code` com caractere ambíguo no banco.
- TC-len5: comprimento 5 rejeitado com erro controlado.
- TC-len6: comprimento 6 aceito.
- TC-len8: comprimento 8 aceito.
- TC-len12: comprimento 12 aceito.
- TC-len13: comprimento 13 rejeitado com erro controlado.
- TC-len-null: NULL rejeitado com erro controlado.
- TC12: `service_role` insere campainha e o DEFAULT
  `private.gen_short_code(8)` funciona.

### 5.9 F1, search_path, privilégios e políticas

- TF1: `INSERT ... RETURNING` continua falhando por RLS; F1 inalterado.
- TF2: nenhuma linha parcial após a falha.
- T16a/T16b: as 11 funções têm `search_path` vazio; nenhuma ficou sem.
- T17-*: matriz completa de EXECUTE por função/papel confere com o
  desenho (33 verificações).
- T18a: exatamente 17 políticas.
- T18b: conjunto das 17 políticas idêntico ao da 0001.
- T18c: `members_delete_owner_or_self` mantém a condição A1.
- T18d: `doorbells_select_member` mantém helper de membership e não
  usa `owner_id`.

### 5.10 Funções futuras

- TDEF-public-*: função-sonda futura em `public` não é executável por
  `anon`, `authenticated` ou `service_role` sem grant explícito.
- TDEF-private-*: idem em `private`.
- As funções-sonda foram removidas ao fim de cada verificação.

## 6. Validação estática e capturas

Validação estática: **50 verificações OK, 0 falhas**
(`testes/validacao_estatica.txt`). Inclui delimitadores/parênteses,
45 statements, ausência de CREATE/ALTER TABLE, DROP, CREATE/DROP/ALTER
POLICY, CREATE/DROP TRIGGER, CREATE INDEX e DML fora dos corpos de
função; 11 funções redefinidas; 10 em `private`; só
`get_public_doorbell` em `public`; 10 `SET SCHEMA`; ausência de
`REVOKE ON ALL FUNCTIONS IN SCHEMA`; ausência de GRANT USAGE/CREATE em
`private`; limite 6–12; defaults futuros; `search_path` vazio nas 11;
`extensions.gen_random_bytes`; guarda de `is_last_owner`; referências
qualificadas; REVOKE por função; hash da 0001.

Capturas e diffs:

- `testes/privileges_before.txt`: pós-0001.
- `testes/exposure_0002_anterior.txt`: contraste com a 0002 anterior,
  incluindo `service_role` ainda com EXECUTE nos helpers.
- `testes/privileges_after.txt`: estado final revisado.
- `testes/policies_before.txt` / `policies_after.txt`.
- `testes/references_before.txt` / `references_after.txt`.
- `testes/policies_normalized_diff.txt`: 0 bytes.
- `testes/references_normalized_diff.txt`: 0 bytes.
- `testes/diff_0002_anterior_revisada.txt`: diff completo entre a 0002
  anterior e a revisada.
- `testes/setup_stdout.txt` / `setup_stderr.txt`: saída do setup.
- `testes/postgres_version.txt`: versão do servidor de teste.

## 7. Não executado / fora do ambiente isolado

Nenhum teste obrigatório do ambiente isolado ficou pendente. Não foram
executados, por desenho e por limite da tarefa:

- chamada HTTP RPC real via PostgREST;
- Security Advisor no painel;
- smoke test no Supabase real;
- aplicação da 0002 revisada em `toq-by-oppa-dev`;
- M1, interface ou deploy.

Essas verificações dependem de autorização futura e estão listadas em
`RESSALVAS_REVISAO.md` e `SECURITY_ADVISOR.md`.
