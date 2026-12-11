# TOQ by OPPA — Comparação de Privilégios (revisão RPC da 0002)

## Identificação

- Migration base congelada: `0001_init.sql` Revisão 2 — SHA-256
  `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`.
- Migration anterior não aplicada: SHA-256
  `7d593239628a15adb1de367442dd2eb1c5612f310b505a06cce0add73d91c70d`.
- Migration revisada: `supabase/migrations/0002_security_hardening.sql`
  neste pacote, 420 linhas — SHA-256 `5000fde173a397d938aeae605629dfe818f19cd5fc650b55780bd81b727633d8`.
- Fontes: `testes/privileges_before.txt`,
  `testes/exposure_0002_anterior.txt`, `testes/privileges_after.txt` e
  matriz `has_function_privilege` do runner de testes.
- Legenda: `S` = pode executar; `N` = negado. `postgres`, dono das
  funções, sempre pode executá-las implicitamente e não aparece como
  papel da API.

> Os stubs modelam os default privileges de projetos Supabase
> existentes: funções novas em `public` recebem EXECUTE direto de
> `anon`, `authenticated` e `service_role`, além do EXECUTE global a
> `PUBLIC` do PostgreSQL. Isso é importante porque revogar só de
> `PUBLIC` não remove grants diretos já concedidos.

---

## 1. Schema e EXECUTE

### 1.1 Antes: estado pós-0001

Todas as funções estavam em `public`. Exceto `get_public_doorbell`,
todas eram executáveis pelos três papéis da API.

| Função | Schema | anon | authenticated | service_role |
|---|---|---:|---:|---:|
| `gen_short_code(int)` | public | S | S | S |
| `set_updated_at()` | public | S | S | S |
| `handle_new_user()` | public | S | S | S |
| `add_owner_as_member()` | public | S | S | S |
| `prevent_owner_id_change()` | public | S | S | S |
| `is_doorbell_member(uuid)` | public | S | S | S |
| `is_doorbell_owner(uuid)` | public | S | S | S |
| `is_last_owner(uuid, uuid)` | public | S | S | S |
| `is_doorbell_member_by_folder(text)` | public | S | S | S |
| `is_doorbell_owner_by_folder(text)` | public | S | S | S |
| `get_public_doorbell(text)` | public | N | N | S |

### 1.2 Contraste: 0002 anterior

A 0002 anterior mantinha todas as funções em `public`. Ela já negava
`anon` em todas e restringia triggers/`get_public_doorbell`, mas os
cinco helpers continuavam em schema exposto com EXECUTE para
`authenticated`, portanto chamáveis via RPC por autenticados se
`public` estivesse exposto (premissa padrão).

Além disso, ao modelar os grants diretos de default privileges do
Supabase, observa-se que a 0002 anterior não revogava explicitamente
`service_role` dos cinco helpers; um grant direto pré-existente de
`service_role` poderia permanecer. A revisada revoga todos os papéis
antes de conceder apenas o necessário.

### 1.3 Depois: 0002 revisada

| Função | Schema | anon | authenticated | service_role | Motivo do EXECUTE mantido |
|---|---|---:|---:|---:|---|
| `gen_short_code(int)` | private | N | S | S | DEFAULT avaliado no INSERT |
| `set_updated_at()` | private | N | N | N | Trigger não precisa de EXECUTE |
| `handle_new_user()` | private | N | N | N | Trigger não precisa de EXECUTE |
| `add_owner_as_member()` | private | N | N | N | Trigger não precisa de EXECUTE |
| `prevent_owner_id_change()` | private | N | N | N | Trigger não precisa de EXECUTE |
| `is_doorbell_member(uuid)` | private | N | S | N | Políticas de SELECT |
| `is_doorbell_owner(uuid)` | private | N | S | N | Políticas de escrita/membros |
| `is_last_owner(uuid, uuid)` | private | N | S | N | Política de DELETE de membros |
| `is_doorbell_member_by_folder(text)` | private | N | S | N | Política de leitura do Storage |
| `is_doorbell_owner_by_folder(text)` | private | N | S | N | Políticas de escrita do Storage |
| `get_public_doorbell(text)` | public | N | N | S | Fronteira do servidor |

`service_role` não recebe EXECUTE nos helpers porque ignora RLS
(BYPASSRLS) e não precisa avaliá-los para acessar tabelas. Ele mantém
EXECUTE em `gen_short_code` para inserts administrativos com DEFAULT
e em `get_public_doorbell` para a rota pública do servidor.

---

## 2. USAGE no schema `private`

Resultado final: **nenhum papel da API tem USAGE ou CREATE em
`private`** (`anon`, `authenticated` e `service_role`: `false|false`
em `testes/privileges_after.txt` e nos testes TRPC-usage-*).

A sonda em PostgreSQL 17.12 distinguiu os dois privilégios:

- **EXECUTE** nos helpers é necessário para `authenticated`, porque a
  expressão da política é avaliada no contexto do usuário da consulta,
  mesmo sendo SECURITY DEFINER. Revogar esse EXECUTE fez um SELECT
  legítimo falhar com `permission denied for function
  is_doorbell_member` (sonda P2).
- **USAGE** não é necessário para políticas, triggers ou DEFAULT já
  resolvidos ao OID da função. Sem USAGE, SELECT via política e INSERT
  com DEFAULT funcionaram só com EXECUTE (sonda P11).
- Sem USAGE, uma chamada SQL direta qualificada a `private.*` é negada
  com `permission denied for schema private`, mesmo quando o papel tem
  EXECUTE na função (sonda P12 e testes T13/T14/TRPC-service-*).

Portanto, a migration revoga ALL em `private` de `public`, `anon`,
`authenticated` e `service_role` e não concede USAGE a ninguém. A
proteção RPC principal continua sendo `private` não estar entre os
schemas expostos da Data API; a ausência de USAGE é uma segunda
barreira para chamadas SQL diretas qualificadas.

## 3. `search_path` e SECURITY DEFINER

| Função | search_path pós-0001 | search_path revisada | SECURITY DEFINER |
|---|---|---|---|
| `gen_short_code` | não definido | vazio | não |
| `set_updated_at` | não definido | vazio | não |
| `handle_new_user` | public | vazio | sim |
| `add_owner_as_member` | public | vazio | sim |
| `prevent_owner_id_change` | public | vazio | sim |
| `is_doorbell_member` | public | vazio | sim |
| `is_doorbell_owner` | public | vazio | sim |
| `is_last_owner` | public | vazio | sim |
| `is_doorbell_member_by_folder` | public | vazio | sim |
| `is_doorbell_owner_by_folder` | public | vazio | sim |
| `get_public_doorbell` | public | vazio | sim |

Nenhuma função mudou de SECURITY DEFINER/INVOKER. Referências internas
passaram a ser qualificadas com `private.*`, `public.*`, `auth.uid()` ou
`extensions.gen_random_bytes`, conforme o caso.

---

## 4. Default privileges de funções futuras

Depois da revisada, para funções futuras **criadas por `postgres`**:

- revogado o EXECUTE global a `PUBLIC` (default global, sem
  `IN SCHEMA`, porque default por schema não remove o global);
- revogados os EXECUTE diretos automáticos de `anon`,
  `authenticated` e `service_role` em `public`;
- revogados os EXECUTE diretos automáticos de `anon`,
  `authenticated` e `service_role` em `private`.

Na captura posterior, resta apenas a entrada global
`postgres|(global)|f|{postgres=X/postgres}`; as entradas por schema
com grants automáticos desapareceram. Consequência: uma função futura
criada por `postgres` em `public` ou `private` nasce sem EXECUTE para
os papéis da API. Se ela deva ser
chamável, a migration que a criar deve conceder EXECUTE explicitamente
ao papel correto. Funções criadas por outro papel não são cobertas.

---

## 5. Políticas, triggers e DEFAULT

As 17 políticas mantêm nome, tabela, comando, papéis e semântica. A
única diferença textual esperada é a qualificação dos helpers:
`public.is_*` passa a `private.is_*`, porque `ALTER FUNCTION ... SET
SCHEMA` move o mesmo OID referenciado pelas políticas.

O mesmo vale para:

- triggers que chamam `set_updated_at`, `handle_new_user`,
  `add_owner_as_member` e `prevent_owner_id_change`;
- DEFAULT `doorbells.short_code`, que passa a exibir
  `private.gen_short_code(8)`.

As capturas `references_before.txt`/`references_after.txt` e os diffs
normalizados em `testes/` evidenciam que, removendo apenas a
qualificação `private.` das definições posteriores, políticas e
referências ficam idênticas às anteriores: ambos os arquivos de diff
normalizado têm 0 bytes.
