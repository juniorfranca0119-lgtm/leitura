# TOQ by OPPA — Comparação de Privilégios (antes/depois da 0002)

## Identificação

- **Migration base (congelada):** `0001_init.sql` Revisão 2 — SHA-256
  `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`.
- **Migration complementar:** `0002_security_hardening.sql` — SHA-256
  `7d593239628a15adb1de367442dd2eb1c5612f310b505a06cce0add73d91c70d`.
- **Fonte dos dados:** `testes/privileges_before.txt` e
  `testes/privileges_after.txt` (capturados no cluster PostgreSQL
  17.12 isolado, antes e depois da 0002), confirmados pelo teste T17
  (`has_function_privilege`, 33/33 PASS).
- **Legenda:** `S` = sim (pode executar), `N` = não (negado).
  `postgres` é o dono das funções e sempre pode executá-las
  (implícito); não aparece na matriz de papéis.

---

## 1. EXECUTE por função e papel

### 1.1 Antes (0001 Rev. 2)

| Função | anon | authenticated | service_role |
|---|---|---|---|
| `add_owner_as_member()` | S | S | S |
| `gen_short_code(int)` | S | S | S |
| `get_public_doorbell(text)` | N | N | S |
| `handle_new_user()` | S | S | S |
| `is_doorbell_member(uuid)` | S | S | S |
| `is_doorbell_member_by_folder(text)` | S | S | S |
| `is_doorbell_owner(uuid)` | S | S | S |
| `is_doorbell_owner_by_folder(text)` | S | S | S |
| `is_last_owner(uuid, uuid)` | S | S | S |
| `prevent_owner_id_change()` | S | S | S |
| `set_updated_at()` | S | S | S |

Na 0001, todas as funções (exceto `get_public_doorbell`, já restrita)
tinham EXECUTE para PUBLIC por padrão — ou seja, qualquer papel,
inclusive `anon`, podia chamá-las diretamente.

### 1.2 Depois (0002)

| Função | anon | authenticated | service_role | Mudança |
|---|---|---|---|---|
| `add_owner_as_member()` | N | N | N | Revogado de todos |
| `gen_short_code(int)` | N | S | S | Revogado de `anon` |
| `get_public_doorbell(text)` | N | N | S | Sem mudança |
| `handle_new_user()` | N | N | N | Revogado de todos |
| `is_doorbell_member(uuid)` | N | S | N | Revogado de `anon` e `service_role` |
| `is_doorbell_member_by_folder(text)` | N | S | N | Revogado de `anon` e `service_role` |
| `is_doorbell_owner(uuid)` | N | S | N | Revogado de `anon` e `service_role` |
| `is_doorbell_owner_by_folder(text)` | N | S | N | Revogado de `anon` e `service_role` |
| `is_last_owner(uuid, uuid)` | N | S | N | Revogado de `anon` e `service_role` |
| `prevent_owner_id_change()` | N | N | N | Revogado de todos |
| `set_updated_at()` | N | N | N | Revogado de todos |

### 1.3 Resumo das mudanças de EXECUTE

- **`anon`: perdeu EXECUTE em 10 funções** (todas, exceto
  `get_public_doorbell`, que já não tinha). Após a 0002, `anon` não
  executa nenhuma das 11 funções.
- **`authenticated`: perdeu EXECUTE em 4 funções** (as de trigger:
  `set_updated_at`, `handle_new_user`, `add_owner_as_member`,
  `prevent_owner_id_change`) e em `get_public_doorbell` (já não
  tinha). Mantém EXECUTE em 6 funções: `gen_short_code` e os 5
  helpers de RLS/Storage.
- **`service_role`: perdeu EXECUTE em 9 funções** (as 4 de trigger e
  os 5 helpers de RLS/Storage). Mantém EXECUTE em 2 funções:
  `gen_short_code` e `get_public_doorbell`.
- **Total de revogações efetivas:** 10 (anon) + 4 (authenticated) +
  9 (service_role) = **23 combinações papel/função** passaram de
  "pode executar" para "negado".

---

## 2. `search_path` por função

| Função | Antes (0001) | Depois (0002) |
|---|---|---|
| `add_owner_as_member()` | `search_path=public` | `search_path=""` (vazio) |
| `gen_short_code(int)` | *(não definido — mutável)* | `search_path=""` (vazio) |
| `get_public_doorbell(text)` | `search_path=public` | `search_path=""` (vazio) |
| `handle_new_user()` | `search_path=public` | `search_path=""` (vazio) |
| `is_doorbell_member(uuid)` | `search_path=public` | `search_path=""` (vazio) |
| `is_doorbell_member_by_folder(text)` | `search_path=public` | `search_path=""` (vazio) |
| `is_doorbell_owner(uuid)` | `search_path=public` | `search_path=""` (vazio) |
| `is_doorbell_owner_by_folder(text)` | `search_path=public` | `search_path=""` (vazio) |
| `is_last_owner(uuid, uuid)` | `search_path=public` | `search_path=""` (vazio) |
| `prevent_owner_id_change()` | `search_path=public` | `search_path=""` (vazio) |
| `set_updated_at()` | *(não definido — mutável)* | `search_path=""` (vazio) |

- **Antes:** 9 funções tinham `search_path=public` (fixo, mas ainda
  permite resolver objetos do schema `public`, gravável por
  `authenticated`); 2 funções (`gen_short_code`, `set_updated_at`)
  não tinham `search_path` definido (mutável — sinalizadas pelo
  Security Advisor como `Function Search Path Mutable`).
- **Depois:** as 11 funções têm `search_path` vazio (`proconfig`
  `{"search_path=\"\""}`), confirmado pelo teste T16a (count=11) e
  T16b (count=0). Todas as referências de schema são qualificadas
  (`public.*`, `auth.uid()`, `extensions.gen_random_bytes`;
  `now()`/`coalesce`/`split_part`/`lower` são do `pg_catalog`, sempre
  resolvido mesmo com `search_path` vazio).

---

## 3. SECURITY DEFINER por função (sem mudança)

| Função | Antes | Depois |
|---|---|---|
| `add_owner_as_member()` | SECURITY DEFINER | SECURITY DEFINER |
| `gen_short_code(int)` | não | não |
| `get_public_doorbell(text)` | SECURITY DEFINER | SECURITY DEFINER |
| `handle_new_user()` | SECURITY DEFINER | SECURITY DEFINER |
| `is_doorbell_member(uuid)` | SECURITY DEFINER | SECURITY DEFINER |
| `is_doorbell_member_by_folder(text)` | SECURITY DEFINER | SECURITY DEFINER |
| `is_doorbell_owner(uuid)` | SECURITY DEFINER | SECURITY DEFINER |
| `is_doorbell_owner_by_folder(text)` | SECURITY DEFINER | SECURITY DEFINER |
| `is_last_owner(uuid, uuid)` | SECURITY DEFINER | SECURITY DEFINER |
| `prevent_owner_id_change()` | SECURITY DEFINER | SECURITY DEFINER |
| `set_updated_at()` | não | não |

Nenhuma função mudou de SECURITY DEFINER: as 9 que já eram,
continuam; as 2 que não eram (`gen_short_code`, `set_updated_at`),
continuam não sendo. Nenhuma nova função SECURITY DEFINER foi criada.

---

## 4. ACL (`proacl`) por função

O `proacl` mostra as concessões explícitas (além do dono `postgres`,
que sempre tem EXECUTE implícito). Antes da 0002, a maioria das
funções tinha `proacl` vazio (EXECUTE para PUBLIC por padrão); só
`get_public_doorbell` tinha ACL explícita.

| Função | ACL antes | ACL depois |
|---|---|---|
| `add_owner_as_member()` | *(vazio — PUBLIC)* | `{postgres=X/postgres}` |
| `gen_short_code(int)` | *(vazio — PUBLIC)* | `{postgres=X/postgres,authenticated=X/postgres,service_role=X/postgres}` |
| `get_public_doorbell(text)` | `{postgres=X/postgres,service_role=X/postgres}` | `{postgres=X/postgres,service_role=X/postgres}` (inalterada) |
| `handle_new_user()` | *(vazio — PUBLIC)* | `{postgres=X/postgres}` |
| `is_doorbell_member(uuid)` | *(vazio — PUBLIC)* | `{postgres=X/postgres,authenticated=X/postgres}` |
| `is_doorbell_member_by_folder(text)` | *(vazio — PUBLIC)* | `{postgres=X/postgres,authenticated=X/postgres}` |
| `is_doorbell_owner(uuid)` | *(vazio — PUBLIC)* | `{postgres=X/postgres,authenticated=X/postgres}` |
| `is_doorbell_owner_by_folder(text)` | *(vazio — PUBLIC)* | `{postgres=X/postgres,authenticated=X/postgres}` |
| `is_last_owner(uuid, uuid)` | *(vazio — PUBLIC)* | `{postgres=X/postgres,authenticated=X/postgres}` |
| `prevent_owner_id_change()` | *(vazio — PUBLIC)* | `{postgres=X/postgres}` |
| `set_updated_at()` | *(vazio — PUBLIC)* | `{postgres=X/postgres}` |

(`X` = EXECUTE; `/postgres` = concedido por `postgres`.)

---

## 5. Políticas (sem mudança)

As 17 políticas são idênticas antes e depois da 0002
(`testes/policies_diff.txt`, 0 bytes; teste T18). A 0002 não altera
nenhuma política. Ver `RELATORIO_TESTES.md` item 18 para a lista.
