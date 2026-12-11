# TOQ by OPPA — Security Advisor (revisão RPC da 0002)

> **RESSALVA IMPORTANTE — LEIA PRIMEIRO.** O Security Advisor é um
> recurso da plataforma Supabase e **NÃO foi executado** nesta revisão.
> Ele não pode ser executado num cluster PostgreSQL isolado e nenhum
> teste aqui tocou o projeto real `toq-by-oppa-dev`. Este documento
> separa **achados comprovados localmente** de **expectativas sobre o
> painel**, que só poderão ser confirmadas no dashboard após uma
> futura aplicação autorizada da 0002 revisada. Não se afirma que o
> Security Advisor foi corrigido.

## Identificação

- Migration base congelada: `0001_init.sql` Revisão 2 — SHA-256
  `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`.
- Migration anterior não aplicada: `0002_security_hardening.sql` —
  SHA-256 `7d593239628a15adb1de367442dd2eb1c5612f310b505a06cce0add73d91c70d`.
- Migration revisada: `supabase/migrations/0002_security_hardening.sql`
  neste pacote, 420 linhas — SHA-256 `5000fde173a397d938aeae605629dfe818f19cd5fc650b55780bd81b727633d8`. Deve ser conferido antes
  de qualquer aplicação.

---

## 1. Achados comprovados localmente

### 1.1 Helpers SECURITY DEFINER em schema exposto

Na 0001 e na 0002 anterior, os cinco helpers de RLS/Storage estavam
em `public`:

- `is_doorbell_member(uuid)`
- `is_doorbell_owner(uuid)`
- `is_last_owner(uuid, uuid)`
- `is_doorbell_member_by_folder(text)`
- `is_doorbell_owner_by_folder(text)`

Na 0002 anterior, `authenticated` mantinha EXECUTE nesses helpers
porque as políticas precisam invocá-los. Como `public` é o schema
exposto por padrão na Data API, isso também os tornava candidatos a
chamada RPC por usuários autenticados. Os testes anteriores T14a–T14f
confirmaram chamadas SQL diretas; a exposição RPC é a consequência
de schema exposto + EXECUTE, modelada nesta revisão sem PostgREST.

**Correção na 0002 revisada:** os cinco helpers foram movidos para o
schema interno `private`, mantendo EXECUTE apenas para
`authenticated` (necessário à avaliação das políticas) e sem EXECUTE
para `anon` ou `service_role`. Nenhum papel da API recebe USAGE ou
CREATE em `private`; a sonda provou que USAGE não é necessário para
políticas já resolvidas ao OID e que, sem USAGE, chamadas SQL diretas
qualificadas são negadas no schema. A proteção RPC depende da premissa
de que `private` não esteja configurado como schema exposto da Data API.

### 1.2 `gen_short_code` e funções de trigger em `public`

Na 0002 anterior, `gen_short_code` permanecia em `public` com EXECUTE
para `authenticated` e `service_role`, portanto também era chamável
via RPC por autenticados, sem limite de comprimento. As funções de
trigger permaneciam em `public`, embora sem EXECUTE para os papéis da
API.

**Correção na 0002 revisada:** `gen_short_code` e as quatro funções de
trigger também foram movidas para `private`. `gen_short_code` aceita
somente comprimentos de 6 a 12 e mantém EXECUTE apenas para
`authenticated` e `service_role`, por causa do DEFAULT da coluna; sem
USAGE em `private`, nenhum dos dois consegue chamá-la diretamente por
nome qualificado. As funções de trigger continuam sem EXECUTE direto
para qualquer papel da API.

### 1.3 `search_path` mutável

Na 0001, `gen_short_code` e `set_updated_at` não tinham
`search_path` definido; as demais funções usavam
`search_path = public`.

**Correção mantida na 0002 revisada:** as 11 funções usam
`search_path = ''` e referências qualificadas. Isso trata localmente
a causa do aviso `Function Search Path Mutable`; a confirmação no
painel continua pendente.

### 1.4 Defaults de EXECUTE para funções futuras

Sem alteração dos default privileges, funções futuras criadas por
`postgres` podem nascer executáveis pelos papéis da API:

- o PostgreSQL concede EXECUTE a `PUBLIC` por um default global;
- em projetos Supabase existentes, funções novas em `public` também
  podem receber EXECUTE direto de `anon`, `authenticated` e
  `service_role`.

**Correção na 0002 revisada:** revoga o default global de EXECUTE
para `PUBLIC` nas funções futuras criadas por `postgres` e revoga os
defaults diretos de `anon`, `authenticated` e `service_role` em
`public` e `private`. Funções futuras que devam ser chamáveis
precisarão de `GRANT EXECUTE` explícito na migration que as criar.
Funções criadas por outro papel não são cobertas por essas linhas.

---

## 2. Expectativas sobre o Security Advisor (não verificadas)

| Regra/achado | Expectativa após futura aplicação | Estado da evidência |
|---|---|---|
| `Function Search Path Mutable` em `gen_short_code`/`set_updated_at` | Deixar de ser sinalizado | Causa corrigida e testada localmente; painel não consultado |
| SECURITY DEFINER executável por `anon` em schema exposto | Helpers/triggers não devem ser sinalizados; `get_public_doorbell` continua só `service_role` | Schema/ACL testados localmente; painel não consultado |
| SECURITY DEFINER executável por `authenticated` em schema exposto | Helpers em `private` não devem ser sinalizados se `private` não estiver exposto | Depende da configuração real de schemas expostos; painel não consultado |
| `Extension in Public` | Sem aviso esperado (`pgcrypto` em `extensions`) | Não alterado pela revisão |
| `RLS Disabled in Public` | Sem aviso esperado nas 6 tabelas da aplicação | RLS/políticas testados localmente; painel não consultado |
| Auth/MFA/senha vazada/versão do Postgres | Sem mudança | Configurações de plataforma/painel, fora da migration |
| Retenção LGPD de 90 dias (A3) | Sem mudança | Pendência conhecida, fora desta revisão |

Os nomes e códigos exatos dos lints podem variar conforme a versão
do Advisor. Por isso, a tabela acima é uma expectativa fundamentada,
não um resultado do painel.

---

## 3. Verificações obrigatórias após futura aplicação

Somente após autorização formal e aplicação no projeto real:

1. Confirmar nas configurações da Data API que `private` **não** está
   entre os schemas expostos.
2. Executar o Security Advisor e registrar os avisos restantes.
3. Testar RPC dos helpers como `anon` e `authenticated`: o esperado
   é função não encontrada/não exposta, não um resultado booleano.
4. Testar `get_public_doorbell` como `anon`/`authenticated` (negado)
   e pelo servidor com `service_role` (permitido).
5. Fazer smoke test funcional: cadastro/profile, criação de
   campainha e `short_code`, edição por co-proprietário, remoção de
   membro/owner, proteção do último owner, leitura de eventos e
   mensagens, Storage e imutabilidade de `owner_id`.
6. Monitorar logs por `permission denied for function` e
   `permission denied for schema private`.

Sem essas verificações, não se deve declarar o Advisor corrigido nem
a exposição RPC confirmada no projeto real.
