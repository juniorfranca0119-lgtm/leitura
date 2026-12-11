# TOQ by OPPA — Security Advisor (revisão final da 0002)

> **RESSALVA IMPORTANTE — LEIA PRIMEIRO.** O Security Advisor é um
> recurso da plataforma Supabase e **NÃO foi executado** nesta
> revisão. Ele não pode ser executado num cluster PostgreSQL isolado
> e nenhum teste aqui tocou o projeto real `toq-by-oppa-dev`. Este
> documento separa **verificações locais** (comprovadas em
> PostgreSQL 17.12 isolado) de **verificações ainda pendentes no
> Supabase real**, que só poderão ser feitas no painel após uma
> futura aplicação autorizada da 0002 final. Não se afirma que o
> Security Advisor foi corrigido.

## Identificação

- Migration base congelada: `0001_init.sql` Revisão 2 — SHA-256
  `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`.
- Versões anteriores da 0002, não aplicadas: SHA-256
  `7d593239628a15adb1de367442dd2eb1c5612f310b505a06cce0add73d91c70d`
  e `5000fde173a397d938aeae605629dfe818f19cd5fc650b55780bd81b727633d8`.
- Migration final: `supabase/migrations/0002_security_hardening.sql`
  neste pacote, 461 linhas — SHA-256
  `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a`.
  Deve ser conferido antes de qualquer aplicação.

---

## 1. Verificações locais (comprovadas)

215 testes executados em PostgreSQL 17.12 isolado, 0 falhas
(`RELATORIO_TESTES_FINAIS.md`). Em relação aos temas do Advisor:

### 1.1 Helpers SECURITY DEFINER fora do schema exposto

Os cinco helpers de RLS/Storage (`is_doorbell_member`,
`is_doorbell_owner`, `is_last_owner`, `is_doorbell_member_by_folder`,
`is_doorbell_owner_by_folder`) estão em `private`, com EXECUTE apenas
para `authenticated` (necessário às políticas) e nenhum papel da API
com USAGE/CREATE em `private`. Chamada SQL direta qualificada como
`authenticated` é negada (`permission denied for schema private`);
políticas e DEFAULT funcionam por referência resolvida ao OID.
A proteção RPC depende de `private` não estar entre os schemas
expostos da Data API — configuração padrão documentada
(`public, graphql_public`) e confirmação instruída em
`RELATORIO_DATA_API_PRIVATE.md`.

### 1.2 `gen_short_code` e funções de trigger em `private`

`gen_short_code` (limitada a 6–12) e as quatro funções de trigger
estão em `private`; triggers sem EXECUTE direto para papéis da API,
disparando normalmente. `get_public_doorbell` é a única função
restante em `public`, executável exclusivamente por `service_role`.

### 1.3 `search_path` imutável

As 11 funções usam `search_path = ''` e referências qualificadas
(inclusive `extensions.gen_random_bytes`). Causa local do aviso
`Function Search Path Mutable` tratada; confirmação no painel
pendente.

### 1.4 Defaults de funções futuras

Funções futuras criadas por `postgres` nascem sem EXECUTE automático
em `public`, `private`, `auth` e `storage` (testado), com restore
restrito a `extensions` (schema não exposto, de biblioteca). Ver
`RELATORIO_DEFAULT_PRIVILEGES.md`. Funções criadas por outros papéis
não são cobertas.

---

## 2. Verificações pendentes no Supabase real (não verificadas)

| Regra/achado | Expectativa após futura aplicação | Estado da evidência |
|---|---|---|
| `Function Search Path Mutable` | Deixar de ser sinalizado | Causa corrigida e testada localmente; painel não consultado |
| SECURITY DEFINER executável por `anon` em schema exposto | Helpers/triggers não sinalizados; `get_public_doorbell` só `service_role` | Schema/ACL testados localmente; painel não consultado |
| SECURITY DEFINER executável por `authenticated` em schema exposto | Helpers em `private` não sinalizados, se `private` não estiver exposto | Depende da configuração real de schemas expostos; confirmação instruída, painel não consultado |
| `Extension in Public` | Sem aviso esperado (`pgcrypto` em `extensions`) | Não alterado por esta revisão |
| `RLS Disabled in Public` | Sem aviso esperado nas 6 tabelas da aplicação | RLS/políticas testados localmente; painel não consultado |
| Auth/MFA/senha vazada/versão do Postgres | Sem mudança | Configurações de plataforma/painel, fora da migration |
| Retenção LGPD de 90 dias (A3) | Sem mudança | Pendência conhecida, fora desta revisão |

Os nomes e códigos exatos dos lints podem variar conforme a versão
do Advisor. A tabela é expectativa fundamentada, não resultado do
painel.

---

## 3. Verificações obrigatórias antes e após futura aplicação

**Antes** (somente leitura, instruções em
`RELATORIO_DATA_API_PRIVATE.md` seção 5):

1. Confirmar em Data API → "Exposed schemas" que `private` não está
   exposto (e, complementarmente, `rolconfig` do `authenticator`
   e/ou teste HTTP com `Accept-Profile: private`).
2. Confirmar estado pós-0001 e que nenhuma 0002 anterior foi
   aplicada; conferir os SHA-256.

**Depois** (somente após autorização formal e aplicação pelo
procedimento atômico de `RELATORIO_ATOMICIDADE.md`):

1. Executar o Security Advisor e registrar os avisos restantes.
2. Testar RPC dos helpers como `anon` e `authenticated`: esperado
   função não encontrada/não exposta, não resultado booleano.
3. Testar `get_public_doorbell` como `anon`/`authenticated`
   (negado) e pelo servidor com `service_role` (permitido).
4. Smoke test funcional completo (cadastro/profile, campainha e
   `short_code`, co-proprietário, remoções, último owner, eventos,
   mensagens, Storage, `owner_id` imutável).
5. Monitorar logs por `permission denied for function` e
   `permission denied for schema private`.

Sem essas verificações, não se deve declarar o Advisor corrigido nem
a exposição RPC confirmada no projeto real.
