# TOQ by OPPA — Security Advisor (mapeamento)

> **RESSALVA IMPORTANTE — LEIA PRIMEIRO.** O Security Advisor é um
> recurso da plataforma Supabase e **NÃO foi executado** neste trabalho.
> Ele não pode ser executado num cluster PostgreSQL isolado: o Advisor
> é um conjunto de verificações do painel do Supabase sobre o projeto
> real (`toq-by-oppa-dev`). Nenhum teste aqui tocou o projeto real.
> Este documento é um **mapeamento**: cada achado conhecido da
> auditoria é associado à regra correspondente do Advisor, e indica-se
> se a migration complementar 0002 a resolve **em tese**. A confirmação
> no Advisor só poderá ser feita no dashboard do Supabase **após uma
> futura aplicação** da 0002 (que depende de aprovação formal).

Base: migration `0001_init.sql` Revisão 2 (SHA-256
`ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`,
535 linhas) + migration complementar `0002_security_hardening.sql`
(SHA-256 `7d593239628a15adb1de367442dd2eb1c5612f310b505a06cce0add73d91c70d`,
377 linhas).

---

## 1. Avisos tratados pela 0002 (em tese)

### 1.1 `Function Search Path Mutable` — TRATADO (em tese)

- **Regra do Advisor:** funções sem `search_path` explícito usam o
  `search_path` da sessão do chamador; um atacante que controle o
  `search_path` pode fazer a função resolver nomes não qualificados
  para objetos maliciosos (ex.: uma função `gen_random_bytes`
  plantada num schema anterior). O Advisor sinaliza funções que não
  têm `search_path` definido.
- **Achado na 0001 (B11 e achado correlato):**
  - `gen_short_code(integer)`: sem `search_path`; usava
    `gen_random_bytes` sem qualificar.
  - `set_updated_at()`: sem `search_path`.
  - As outras 9 funções já tinham `SET search_path = public`
    (fixo), por isso **não** eram sinalizadas por esta regra — mas
    `search_path = public` ainda permite que objetos no schema
    `public` (gravável por `authenticated`) sejam resolvidos, o que
    é menos seguro que um `search_path` vazio.
- **Correção na 0002:** as 11 funções passam a ter
  `SET search_path = ''` e todas as referências de schema são
  qualificadas (`public.*`, `auth.uid()`, `extensions.gen_random_bytes`,
  `now()`/`coalesce`/`split_part`/`lower` do `pg_catalog`, que é
  sempre pesquisado mesmo com `search_path` vazio).
- **Evidência (isolado):** testes T16a/T16b confirmam que as 11
  funções têm `search_path` vazio após a 0002 (ver
  `RELATORIO_TESTES.md`); TC1/TC2 confirmam que `gen_short_code`
  usa `extensions.gen_random_bytes` qualificado.
- **Confirmação no Advisor:** pendente — só no dashboard, após
  futura aplicação. Espera-se que a regra deixe de sinalizar
  `gen_short_code` e `set_updated_at`.

### 1.2 Excesso de EXECUTE em funções SECURITY DEFINER — TRATADO (em tese)

- **Regra do Advisor (relacionada):** não há uma regra do Advisor
  com o nome exato "excesso de EXECUTE"; o Advisor sinaliza
  principalmente `search_path` mutável e RLS. A restrição de EXECUTE
  aqui é **endurecimento** (defesa em profundidade) mapeado às
  boas práticas de privilégio mínimo, e reduz a superfície de
  oráculos de informação (ex.: `is_last_owner` consultável por
  qualquer autenticado).
- **Achado na 0001:** as 8 funções SECURITY DEFINER
  (`add_owner_as_member`, `handle_new_user`, `is_doorbell_member`,
  `is_doorbell_member_by_folder`, `is_doorbell_owner`,
  `is_doorbell_owner_by_folder`, `is_last_owner`,
  `prevent_owner_id_change`) tinham EXECUTE para PUBLIC (padrão),
  ou seja, executáveis por `anon`, `authenticated` e `service_role`.
- **Correção na 0002:**
  - Funções de trigger (`set_updated_at`, `handle_new_user`,
    `add_owner_as_member`, `prevent_owner_id_change`): EXECUTE
    revogado de PUBLIC, `anon`, `authenticated` e `service_role`
    (os triggers disparam sem EXECUTE — comprovado nos testes
    T15a–T15h e na sonda `probe_trigger_execute.py`).
  - Helpers de RLS/Storage (`is_doorbell_member`,
    `is_doorbell_owner`, `is_last_owner`,
    `is_doorbell_member_by_folder`, `is_doorbell_owner_by_folder`):
    EXECUTE revogado de PUBLIC e `anon`, mantido só para
    `authenticated` (as políticas os chamam durante consultas de
    usuários autenticados).
  - `gen_short_code`: EXECUTE revogado de PUBLIC e `anon`, mantido
    para `authenticated` e `service_role` (o DEFAULT da coluna é
    avaliado durante o INSERT).
  - `get_public_doorbell`: EXECUTE reafirmado só para `service_role`
    (já era assim na 0001).
  - `is_last_owner`: além da revogação, ganhou guarda de membership
    (só responde de forma verdadeira a membros da campainha).
- **Evidência (isolado):** testes T13 (anon negado em todas as 11),
  T14 (authenticated: só as permitidas respondem), T17 (matriz de
  privilégios efetivos por função e papel), TB1–TB9 (oráculo
  `is_last_owner` fechado).
- **Confirmação no Advisor:** não aplicável diretamente (não há
  regra de EXECUTE no Advisor); a confirmação é pelos testes de
  privilégio (T17) e pela comparação antes/depois
  (`COMPARACAO_PRIVILEGIOS.md`).

---

## 2. Avisos NÃO tratados pela 0002 (fora do escopo)

### 2.1 `Auth: Leaked Password Protection Disabled` — NÃO TRATADO

- **Regra do Advisor:** proteção contra senhas vazadas (HaveIBeenPwned)
  desativada no Auth.
- **Status:** configuração do painel de Auth do Supabase, não de SQL.
  A 0002 não a altera (não é escopo de migration). Deve ser avaliada
  no dashboard do projeto real, separadamente, quando o Auth for
  configurado para produção. Não é um bloqueio para a M1 em dev.

### 2.2 `Auth: MFA options` / configurações de Auth — NÃO TRATADO

- Configurações de MFA e de provedor de e-mail são do painel de Auth.
  Fora do escopo da 0002.

### 2.3 `Postgres version` / versão do banco — NÃO TRATADO

- O projeto real usa PostgreSQL 17.12 (conforme informado). A 0002
  não altera a versão. Nenhuma ação de SQL aqui.

### 2.4 `Extension in Public` — NÃO APLICÁVEL (não é aviso)

- `pgcrypto` está instalado no schema `extensions` (não em `public`),
  tanto no projeto real quanto no cluster isolado (os stubs instalam
  `pgcrypto` em `extensions`). A 0002 não move extensões e não cria
  extensões. Nenhum aviso esperado.

### 2.5 `RLS Disabled in Public` — NÃO APLICÁVEL (não é aviso)

- As 6 tabelas da aplicação têm RLS habilitado na 0001 e a 0002 não
  o altera. O teste T18 confirma as 17 políticas presentes e
  inalteradas.

### 2.6 `Security Definer View` — NÃO APLICÁVEL

- Não há views na 0001 nem na 0002.

### 2.7 `Auth Users Exposed` — NÃO APLICÁVEL

- Não há exposição direta de `auth.users`; `profiles` é tabela
  própria com RLS de acesso próprio. A 0002 não altera isso.

### 2.8 Retenção LGPD de 90 dias (A3) — NÃO TRATADO (pendência conhecida)

- O `pg_cron` de retenção continua comentado na 0001. Não é um aviso
  do Advisor; é pendência documentada para antes do beta. Fora do
  escopo da 0002.

### 2.9 `gen_short_code`: viés de módulo / colisão (B9) — NÃO TRATADO

- O `gen_short_code` usa `byte % 31` (viés de módulo desprezível
  para 8 caracteres) e a colisão de `short_code` é tratada por
  restrição UNIQUE + retry na aplicação (decisão F1/Opção 2). A 0002
  preserva o algoritmo (mesmo alfabeto e comprimento) e não o
  altera. Não é um aviso do Advisor.

---

## 3. Resumo

| Regra / achado | Status após a 0002 (em tese) | Confirmação |
|---|---|---|
| Function Search Path Mutable (`gen_short_code`, `set_updated_at`) | Tratado | T16a/T16b; confirmar no Advisor após aplicação |
| EXECUTE excessivo em SECURITY DEFINER | Tratado (endurecimento) | T13/T14/T17; sem regra direta no Advisor |
| Oráculo `is_last_owner` | Tratado (guarda de membership) | TB1–TB9 |
| Leaked Password Protection / MFA / Auth | Não tratado (painel) | Dashboard, fora da migration |
| Postgres version | Não tratado (plataforma) | Dashboard |
| Extension in Public / RLS / Views / Auth Users | Não aplicável | T18 |
| Retenção LGPD 90 dias (A3) | Não tratado (pendência p/ beta) | — |
| Viés de módulo `short_code` (B9) | Não tratado (preservado) | TC3–TC5 |

**Conclusão:** a 0002 trata, em tese, o aviso de `search_path`
mutável e o excesso de EXECUTE. Os demais itens são configurações de
painel ou pendências já conhecidas, fora do escopo desta migration.
A confirmação definitiva no Security Advisor só é possível no
dashboard do Supabase após futura aplicação da 0002 (que depende de
aprovação formal).
