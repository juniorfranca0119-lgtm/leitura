# TOQ by OPPA — Ponto 1: exposição do schema `private` na Data API

## Identificação

- Migration final: `supabase/migrations/0002_security_hardening.sql`
  neste pacote, 461 linhas — SHA-256
  `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a`.
- Projeto alvo futuro: `toq-by-oppa-dev` (ref `ijizigvbiagmwamewdri`).
- **Nenhum acesso ao painel ou ao projeto real foi feito nesta
  revisão.** A análise abaixo usa documentação pública oficial do
  Supabase e testes em PostgreSQL 17.12 isolado. A confirmação no
  projeto real é uma instrução pré-aplicação (seção 5), não um fato
  verificado.

## 1. Configuração padrão dos schemas expostos

Segundo a documentação oficial do Supabase ("Using Custom Schemas",
https://supabase.com/docs/guides/api/using-custom-schemas):

> "By default, your database has a `public` schema which is
> automatically exposed on data APIs."

Expor um schema customizado exige **duas ações deliberadas**:

1. adicionar o schema à lista **"Exposed schemas"** nas configurações
   da API (Data API); e
2. conceder privilégios aos papéis da API (`GRANT USAGE ON SCHEMA ...
   TO anon, authenticated, service_role`, grants em tabelas/rotinas e
   default privileges correspondentes).

Na prática dos projetos hospedados, a lista padrão de schemas
expostos é `public, graphql_public` (`graphql_public` atende o
endpoint GraphQL). Um schema novo chamado `private`, criado pela
migration, **não entra automaticamente** nessa lista: ele só passa a
ser servido pelo PostgREST se alguém o adicionar manualmente nas
configurações da Data API.

Aplicável ao `toq-by-oppa-dev`: salvo alteração manual anterior nas
configurações da Data API — que não pôde ser verificada sem acesso ao
painel — o padrão esperado é `public, graphql_public`, sem `private`.
Essa é a premissa da solução, e ela é confirmável em menos de um
minuto pelo passo a passo da seção 5.

## 2. A ausência de USAGE/CREATE é suficiente?

Sim, em camadas:

1. **Schema não exposto (configuração esperada):** o PostgREST só
   serve os schemas da lista de expostos. Requisição nomeando
   `private` (via `Accept-Profile`/`Content-Profile` ou
   `supabase.schema('private')`) é recusada antes de qualquer
   avaliação de privilégio (erro PGRST106, "Invalid schema", cuja
   dica lista os schemas expostos). Os helpers são invisíveis à API.
2. **Mesmo se `private` fosse exposto por engano:** a migration não
   concede `USAGE` nem `CREATE` em `private` a `anon`,
   `authenticated` ou `service_role`, e revoga tudo de `PUBLIC`.
   Sem `USAGE`, o papel não consegue nomear objetos do schema:
   chamada RPC a `private.is_doorbell_member` falha com
   `permission denied for schema private`, apesar de `authenticated`
   ter `EXECUTE` na função (necessário às políticas RLS). Isso foi
   demonstrado no cluster isolado (sonda P12 e teste FDEF-usage-sem:
   chamada SQL direta qualificada negada; políticas e DEFAULT
   continuam funcionando porque as referências já estão resolvidas
   ao OID).
3. **O que quebraria a proteção:** conceder `USAGE` em `private` a
   `authenticated` (com ou sem exposição na Data API). Nesse cenário
   hipotético, demonstrado no teste FDEF-usage-com, o helper passa a
   ser chamável diretamente, porque o `EXECUTE` necessário às
   políticas já existe. Por isso a regra operacional é dupla e deve
   ser tratada como invariante do projeto:
   - nunca adicionar `private` aos schemas expostos da Data API;
   - nunca conceder `USAGE`/`CREATE` em `private` aos papéis da API.

   Se um dia for necessário expor alguma função, ela deve ser criada
   como função de fronteira em `public` (como `get_public_doorbell`),
   nunca movendo helpers de volta nem abrindo `private`.

## 3. Caminhos alternativos de exposição

| Caminho | Avaliação |
|---|---|
| RPC em `public` | Só resta `get_public_doorbell` em `public`, com `EXECUTE` exclusivamente para `service_role`. `anon`/`authenticated` recebem `permission denied`. As demais funções de `public` da 0001 foram movidas para `private`. Funções futuras em `public` criadas por `postgres` nascem sem EXECUTE automático (seção 8 da migration; ver `RELATORIO_DEFAULT_PRIVILEGES.md`). |
| GraphQL (`graphql_public` / pg_graphql) | O endpoint GraphQL reflete tabelas/views e funções dos schemas expostos configurados; `private` não exposto não aparece. `get_public_doorbell` em `public` só é executável por `service_role`, portanto não é chamável por `anon`/`authenticated` via GraphQL. |
| `Accept-Profile`/`Content-Profile` para schema não exposto | Recusado pelo PostgREST (PGRST106) antes de privilégios. |
| Conexão direta ao banco | `anon`/`authenticated`/`service_role` são papéis sem login no Supabase; não há conexão SQL direta com essas credenciais. Quem tem a chave `service_role` já ignora RLS por desenho (BYPASSRLS) — a proteção é guardar a chave no servidor, como já previsto na arquitetura. Quem tem a senha do banco/`postgres` é administrador; fora do modelo de ameaça da API. |
| Storage/Realtime | Políticas de Storage chamam os helpers `*_by_folder` em `private` por OID, sem USAGE, como provado nos testes. Realtime publica `ring_events`/`messages` com RLS; nenhum helper é exposto por esse canal. |
| `extensions` (restore de default, seção 8) | `extensions` não é schema exposto da Data API. O restore de default `EXECUTE` para PUBLIC vale só para funções futuras criadas por `postgres` nesse schema (biblioteca de extensões); não concede USAGE novo a ninguém nem expõe RPC. Ver `RELATORIO_DEFAULT_PRIVILEGES.md`. |

## 4. O que não foi possível verificar

- A lista real de schemas expostos do `toq-by-oppa-dev` (exige
  painel ou Management API com credencial do projeto).
- Se alguém já concedeu `USAGE` em algum schema customizado ou
  alterou defaults manualmente no projeto real.
- Comportamento HTTP real do PostgREST do projeto (versão, cache de
  schema, mensagens de erro) — só após futura aplicação autorizada.

Nenhuma dessas verificações exige alterar configuração; todas são
somente leitura e estão instruídas abaixo.

## 5. Instruções precisas de confirmação pré-aplicação

Executar **antes** de autorizar/aplicar a 0002 final, por quem tem
acesso ao painel do projeto `toq-by-oppa-dev`:

### 5.1 No Dashboard (principal)

1. Abrir o projeto `toq-by-oppa-dev` no Supabase Dashboard.
2. Ir às configurações da Data API. Conforme a versão da interface:
   **Project Settings → Data API** ou **Integrations → Data API →
   Settings**.
3. Ler o campo **"Exposed schemas"** (schemas expostos).
4. **Condição de aprovação:** a lista contém apenas schemas
   esperados (tipicamente `public, graphql_public`) e **não contém
   `private`**.
5. Se `private` aparecer na lista: **não aplicar** a migration;
   remover `private` da lista (salvar) ou reavaliar a solução com o
   responsável técnico antes de qualquer aplicação. Não conceder
   `USAGE` em `private` a nenhum papel da API em hipótese alguma.

### 5.2 Consulta somente de leitura (complementar, SQL Editor)

A configuração de schemas do PostgREST é aplicada ao papel
`authenticator`. Para conferir sem alterar nada, no SQL Editor:

```sql
select rolname, rolconfig
from pg_roles
where rolname = 'authenticator';
```

Na saída, procurar `pgrst.db_schemas=...`: a lista após o `=` são os
schemas expostos. **Condição de aprovação:** `private` não está na
lista. Se `pgrst.db_schemas` não aparecer em `rolconfig`, vale o
padrão da plataforma (`public, graphql_public`) — ainda assim,
confirmar visualmente pelo item 5.1, que é a fonte primária.

Conferência adicional de privilégios (somente leitura; executar
**depois** da futura aplicação, ou antes para registrar o estado
pós-0001):

```sql
select has_schema_privilege('anon', 'private', 'USAGE')          as anon_usage,
       has_schema_privilege('authenticated', 'private', 'USAGE') as auth_usage,
       has_schema_privilege('service_role', 'private', 'USAGE')  as svc_usage;
```

Após a 0002 final, os três valores devem ser `false`. (Antes da
aplicação, o schema `private` ainda não existe e a consulta retorna
erro de schema inexistente — comportamento esperado.)

### 5.3 Teste HTTP somente de leitura (opcional, sem aplicar nada)

Com a URL do projeto e a chave pública (anon/publishable), uma
requisição nomeando o schema `private` deve ser recusada e a
resposta lista os schemas expostos:

```bash
curl -s "$SUPABASE_URL/rest/v1/" \
  -H "apikey: $SUPABASE_ANON_KEY" \
  -H "Accept-Profile: private"
```

Esperado: erro PGRST106 ("Invalid schema: private") com a dica dos
schemas expostos, **sem** `private` na lista. Se `private` aparecer
como exposto, parar e tratar como no item 5.1.5. Este teste não
altera dados nem configuração; usa apenas a chave pública.

## 6. Conclusão do ponto 1

A solução está correta sob a configuração padrão documentada e tem
defesa em profundidade (sem USAGE, mesmo exposição acidental do
schema não torna os helpers chamáveis). A única pendência é a
confirmação visual/consulta no projeto real antes da aplicação,
instruída acima. Nenhuma alteração de SQL decorre deste ponto.
