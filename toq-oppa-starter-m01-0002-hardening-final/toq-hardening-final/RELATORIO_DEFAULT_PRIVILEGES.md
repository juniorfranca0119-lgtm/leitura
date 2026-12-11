# TOQ by OPPA — Ponto 2: default privileges da migration 0002 final

## Identificação

- Migration final: `supabase/migrations/0002_security_hardening.sql`
  neste pacote, 461 linhas — SHA-256
  `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a`.
- Este ponto gerou a **única alteração de SQL** em relação à 0002
  revisada (SHA-256
  `5000fde173a397d938aeae605629dfe818f19cd5fc650b55780bd81b727633d8`):
  duas instruções novas na seção 8 (diff completo em
  `testes/diff_0002_revisada_final.txt`).

## 1. O que a seção 8 faz

```sql
alter default privileges for role postgres
  revoke execute on functions from public;
alter default privileges for role postgres in schema public
  revoke execute on functions from anon, authenticated, service_role;
alter default privileges for role postgres in schema private
  revoke execute on functions from anon, authenticated, service_role;
create schema if not exists extensions;
alter default privileges for role postgres in schema extensions
  grant execute on functions to public;
```

As três primeiras linhas já existiam na 0002 revisada. As duas
últimas são a correção mínima desta revisão final.

## 2. Mecânica comprovada (sonda D1–D7, 15/15)

Testes em bancos descartáveis do cluster PostgreSQL 17.12 isolado
(`testes/probe_default_privileges.py`):

- **D1** — Baseline: função nova criada por `postgres` nasce com
  `EXECUTE` para `PUBLIC` (default embutido do PostgreSQL).
- **D2** — `ALTER DEFAULT PRIVILEGES ... IN SCHEMA s REVOKE EXECUTE
  ... FROM PUBLIC` **não** remove esse default: defaults por schema
  só somam privilégios ao default global. Ou seja, não existe forma
  de fechar o `PUBLIC` apenas em `public`/`private`; o revoke
  precisa ser global. A linha global da 0002 é necessária, não
  excessiva por descuido.
- **D3** — O revoke global fecha funções futuras de `postgres` em
  **todos** os schemas (`public`, `private`, `auth`, `extensions`
  testados).
- **D4** — Um `GRANT` por schema soma de volta só naquele schema:
  restaurar em `extensions` não reabre `public`.
- **D5** — Defaults de `postgres` não afetam funções criadas por
  outro papel: função criada por papel distinto mantém `EXECUTE`
  para `PUBLIC`.
- **D6** — Risco concreto do alcance global: instalar uma extensão
  real (`pg_trgm`) como `postgres` após o revoke global faz suas
  funções nascerem sem `EXECUTE` para `PUBLIC`/`authenticated`
  (`similarity()` inacessível sem grant explícito).
- **D7** — Com o restore restrito a `extensions`, a mesma instalação
  nasce utilizável normalmente, e função nova em `public` continua
  fechada.

## 3. Análise de alcance por schema

| Schema | Funções futuras de `postgres` | Avaliação |
|---|---|---|
| `public` (exposto) | Sem EXECUTE automático (PUBLIC e papéis da API revogados) | Objetivo central: função nova não nasce chamável via RPC. Grant explícito passa a ser obrigatório. |
| `private` (interno) | Sem EXECUTE automático | Correto: helpers futuros nascem fechados; conceder só o mínimo (ex.: `authenticated` se uma política precisar). |
| `extensions` (não exposto) | EXECUTE para PUBLIC restaurado por default | Correção desta revisão. Funções de biblioteca de extensões dependem convencionalmente de EXECUTE amplo; o schema não é servido pela Data API, logo não há exposição RPC. Sem o restore, instalar/atualizar extensão como `postgres` quebraria silenciosamente o uso pela aplicação (D6). |
| `auth`, `storage`, `realtime` (plataforma) | Sem EXECUTE automático para funções de `postgres` | Mantido fechado (fail-closed). As funções internas desses schemas são criadas e mantidas pelos papéis da plataforma (`supabase_auth_admin`, `supabase_storage_admin`, `supabase_admin` etc.), **não** por `postgres`, portanto não são afetadas (D5). Uma função customizada que alguém crie nesses schemas como `postgres` precisará de grant explícito — comportamento desejado. |
| `graphql_public` (exposto) | Sem EXECUTE automático | Correto: schema exposto não deve receber restore. |
| Schemas futuros/customizados | Sem EXECUTE automático (global) | Fail-closed por padrão; quem criar schema novo decide os grants explicitamente. Se um schema futuro for de biblioteca como `extensions`, avaliar restore pontual semelhante, nunca em schema exposto. |

Observações importantes:

- Default privileges **não alteram objetos existentes**. Funções já
  criadas (incluindo `extensions.gen_random_bytes` e as funções
  internas da plataforma) mantêm seus ACLs atuais.
- A linha `create schema if not exists extensions;` é apenas
  defensiva: no Supabase o schema já existe (é onde o `pgcrypto`
  está, e a 0001 depende dele); sem a linha, o `ALTER DEFAULT
  PRIVILEGES IN SCHEMA extensions` falharia num ambiente sem o
  schema — e, pela atomicidade, a migration inteira falharia sem
  aplicar nada (ver `RELATORIO_ATOMICIDADE.md`). Criar o schema
  vazio, se ausente, não concede privilégio a ninguém.
- Tabelas e sequências não são tocadas: a 0002 trata só de funções.
  Os defaults de tabelas em `public` seguem a configuração do
  projeto/plataforma (que, nas mudanças recentes do Supabase, caminha
  para grants explícitos em tabelas novas). Nada aqui amplia ou
  reduz privilégio de tabela.

## 4. Compatibilidade com migrations futuras

- Toda função futura criada por `postgres` (o papel das migrations
  via CLI e do SQL Editor) que deva ser chamável precisa de
  `GRANT EXECUTE` explícito na mesma migration, para o papel exato
  (`authenticated`, `service_role` etc.), nunca para `PUBLIC` em
  schema exposto.
- Esquecer o grant falha fechado: `permission denied for function`
  no primeiro uso/teste, em vez de exposição silenciosa. É a troca
  deliberada registrada desde a 0002 revisada.
- Funções de trigger futuras não precisam de grant (trigger não faz
  checagem de ACL de chamada direta), como já demonstrado.
- Helpers futuros de RLS em `private` precisarão de `EXECUTE` para
  `authenticated` (sem `USAGE` em `private`), seguindo o padrão
  atual.
- Instalar/atualizar extensões como `postgres` volta a funcionar
  como o ecossistema espera, graças ao restore em `extensions`.
  Extensão instalada em outro schema (ex.: `public`) terá funções
  fechadas e exigirá grants explícitos — mais um motivo para manter
  extensões em `extensions`, como já é o padrão do projeto.

## 5. `postgres` versus outros proprietários

Os defaults alterados valem somente para objetos criados pelo papel
`postgres`. Não cobrem:

- funções criadas por papéis internos da plataforma
  (`supabase_admin`, `supabase_auth_admin`,
  `supabase_storage_admin`, etc.) — comportamento correto, pois são
  objetos gerenciados pela plataforma;
- funções criadas por qualquer outro papel customizado (D5) — se um
  dia outro papel passar a criar funções do projeto, seus defaults
  precisam de revisão própria equivalente;
- objetos criados por extensões cujo dono não seja `postgres`.

Isso é uma limitação conhecida e documentada, não um vazamento: o
caminho normal de mudança do projeto (migrations como `postgres`)
está fechado por padrão.

## 6. Impactos em integrações e serviços internos

- **Auth/Storage/Realtime:** funções internas existentes intactas;
  futuras funções da plataforma são criadas pelos papéis dela, fora
  do alcance destes defaults. Nenhum impacto esperado.
- **PostgREST/Data API:** nenhum objeto existente muda de ACL por
  causa dos defaults; apenas funções futuras de `postgres` deixam de
  nascer executáveis. O cache de schema do PostgREST não é afetado
  por default privileges.
- **Extensões:** impacto positivo da correção (D6→D7). Sem ela,
  havia risco real de quebra silenciosa em instalação/atualização
  futura de extensão como `postgres`.
- **Dashboard (criar função pela UI):** executa como `postgres`;
  função nova em `public` nascerá sem EXECUTE para a API até grant
  explícito. É o comportamento seguro desejado, mas deve ser
  conhecido por quem operar o painel.

## 7. Conclusão do ponto 2

O revoke global é mecanicamente necessário (D2) e seu alcance foi
delimitado pela menor correção possível: restore de default apenas
em `extensions`, schema não exposto e de biblioteca. `public`,
`private`, schemas da plataforma e schemas expostos permanecem
fail-closed para funções futuras de `postgres`. Nenhum privilégio
existente foi ampliado; nenhum grant novo foi dado a objeto
existente.
