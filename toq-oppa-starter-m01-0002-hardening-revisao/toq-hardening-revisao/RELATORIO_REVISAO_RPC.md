# TOQ by OPPA — Relatório da revisão RPC da migration 0002

## 1. Parecer

**APTO COM RESSALVAS** para revisão do senhor Jun.

A 0002 revisada resolve localmente o problema principal: os helpers
internos deixam o schema exposto `public`, passam para `private`, e
nenhum papel da API recebe USAGE ou CREATE em `private`. As operações
legítimas protegidas por RLS/Storage e o DEFAULT de `short_code`
continuam funcionando nos testes em PostgreSQL 17.12 isolado.

Este parecer **não** autoriza aplicação no Supabase real, não inicia a
M1 e não autoriza deploy. A aplicação futura continua dependendo de
autorização formal e específica, da confirmação de que `private` não
está exposto na Data API e das verificações pós-aplicação listadas em
`RESSALVAS_REVISAO.md` e `SECURITY_ADVISOR.md`.

### Identificação e hashes

| Arquivo | Linhas | SHA-256 |
|---|---:|---|
| `0001_init.sql` Revisão 2 (congelada) | 535 | `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e` |
| `0002_security_hardening.sql` anterior (não aplicada) | 375 | `7d593239628a15adb1de367442dd2eb1c5612f310b505a06cce0add73d91c70d` |
| `0002_security_hardening.sql` revisada | 420 | `5000fde173a397d938aeae605629dfe818f19cd5fc650b55780bd81b727633d8` |

O hash da 0001 foi conferido no início e no fim e permaneceu idêntico.
A 0002 anterior foi preservada em `~/workspace/toq-hardening/`; a
revisada está em `supabase/migrations/0002_security_hardening.sql`
neste pacote. O diff completo está em
`testes/diff_0002_anterior_revisada.txt` (527 linhas de diff).

### Premissa de partida

A 0002 anterior nunca foi aplicada. Portanto, a revisada transforma
diretamente o estado **pós-0001** — funções em `public`, com EXECUTE
amplo — para o estado endurecido. Ela não é uma migration incremental
para um banco onde a 0002 anterior já tenha sido aplicada.

---

## 2. Problema encontrado

Na 0002 anterior, os cinco helpers abaixo permaneciam em `public` com
EXECUTE para `authenticated`, porque as políticas RLS/Storage precisam
invocá-los:

- `is_doorbell_member(uuid)`
- `is_doorbell_owner(uuid)`
- `is_last_owner(uuid, uuid)`
- `is_doorbell_member_by_folder(text)`
- `is_doorbell_owner_by_folder(text)`

Como `public` é o schema exposto por padrão na Data API/PostgREST,
EXECUTE em `public` também torna a função candidata a chamada RPC por
usuários autenticados. Isso permitiria sondar membership/propriedade
por UUID e caminhos de Storage fora do fluxo normal da aplicação.

Problemas associados:

1. `gen_short_code` também estava em `public`, executável por
   `authenticated`/`service_role`, sem limite de comprimento.
2. As funções de trigger estavam em `public`, embora sem EXECUTE para
   papéis da API.
3. Ao modelar os default privileges de projetos Supabase existentes,
   a 0002 anterior deixava `service_role` com EXECUTE direto nos cinco
   helpers, porque não o revogava explicitamente. A captura de
   contraste `testes/exposure_0002_anterior.txt` mostra isso.
4. Funções futuras criadas por `postgres` poderiam nascer executáveis
   pelos papéis da API pelo default global de PUBLIC e/ou pelos
   defaults diretos em `public`.

A busca no código atual da aplicação não encontrou chamadas `.rpc()` nem
chamadas diretas aos helpers; `ARQUITETURA.md` prevê apenas
`get_public_doorbell(code)` pelo servidor com service role. Logo, mover
os helpers não quebra um contrato atual da aplicação.

---

## 3. Mecanismos demonstrados pela sonda

A sonda `testes/probe_rpc_mechanisms.py` rodou depois da 0001 e antes
da 0002 revisada, em PostgreSQL 17.12 isolado. Resultado: **13/13**.

| Sonda | Resultado | Conclusão |
|---|---|---|
| P1–P3 | Revogar EXECUTE de `is_doorbell_member` fez SELECT legítimo falhar com `permission denied for function`; restaurar EXECUTE fez voltar a funcionar | Não é seguro simplesmente revogar EXECUTE de `authenticated` |
| P4–P9 | `ALTER FUNCTION ... SET SCHEMA` moveu helper, trigger e DEFAULT; política/trigger/DEFAULT passaram a exibir o novo schema e as operações funcionaram | Dependências apontam para o OID; não é preciso recriar políticas/triggers |
| P10 | Rollback restaurou as funções em `public` | A sonda não alterou o estado de partida |
| P11 | Sem USAGE no schema interno, SELECT via política e INSERT com DEFAULT funcionaram só com EXECUTE | USAGE não é necessário para referências já resolvidas ao OID |
| P12 | Sem USAGE, chamada SQL direta qualificada foi negada com `permission denied for schema` | Não conceder USAGE fecha também a chamada SQL direta qualificada |

Distinção essencial:

- **EXECUTE** é necessário para `authenticated` avaliar políticas e
  para `authenticated`/`service_role` avaliarem o DEFAULT.
- **USAGE** seria necessário para nomear/chamar `private.funcao(...)`
  numa chamada SQL direta. Como políticas/triggers/DEFAULT já guardam
  a referência resolvida, USAGE pode ser negado a todos os papéis da
  API sem quebrar o comportamento aprovado.

---

## 4. Solução adotada

### 4.1 Schema interno `private`

A migration cria `private`, revoga ALL nesse schema de `public`,
`anon`, `authenticated` e `service_role`, e **não concede USAGE nem
CREATE a nenhum papel da API**.

Premissa documentada: `private` não pode estar configurado como schema
exposto da Data API. Por padrão, `public` é exposto; um schema
customizado só é exposto se for adicionado à configuração. Essa
configuração real não foi verificada no painel nesta tarefa e precisa
ser confirmada antes de futura aplicação.

### 4.2 Dez funções internas movidas

Com `ALTER FUNCTION ... SET SCHEMA private`, preservando OID e
dependências:

- `gen_short_code(int)`
- `set_updated_at()`
- `handle_new_user()`
- `add_owner_as_member()`
- `prevent_owner_id_change()`
- `is_doorbell_member(uuid)`
- `is_doorbell_owner(uuid)`
- `is_last_owner(uuid, uuid)`
- `is_doorbell_member_by_folder(text)`
- `is_doorbell_owner_by_folder(text)`

Depois, as 11 funções são redefinidas com `search_path = ''` e
referências qualificadas. Nenhuma política, trigger, tabela, coluna,
índice, bucket ou publicação Realtime é criada/alterada/removida.

### 4.3 `get_public_doorbell` permanece em `public`

`public.get_public_doorbell(text)` é a função de fronteira do servidor
e preserva o contrato previsto para chamada pelo servidor. Continua
SECURITY DEFINER, com `search_path` vazio, contrato/colunas inalterados
e EXECUTE somente para `service_role`. `anon` e `authenticated` são
negados.

### 4.4 EXECUTE mínimo

| Grupo | EXECUTE final | Motivo |
|---|---|---|
| 5 helpers RLS/Storage | só `authenticated` | Avaliação das políticas no contexto do usuário |
| `gen_short_code` | `authenticated`, `service_role` | DEFAULT avaliado no INSERT |
| 4 funções de trigger | nenhum papel da API | Trigger dispara sem EXECUTE direto |
| `get_public_doorbell` | só `service_role` | Fronteira do servidor |

`service_role` não recebe EXECUTE nos helpers porque ignora RLS
(BYPASSRLS) e não precisa avaliá-los. A migration revoga explicitamente
`public`, `anon`, `authenticated` e `service_role` de cada função antes
de conceder apenas o necessário, removendo também grants diretos
pré-existentes. Não foi usado `REVOKE EXECUTE ON ALL FUNCTIONS IN
SCHEMA public`.

### 4.5 `is_last_owner` e inferência sobre terceiros

A guarda de membership foi mantida: se `auth.uid()` não é membro da
campainha, `private.is_last_owner(p_doorbell, p_user)` retorna `false`
sem revelar se `p_user` é proprietário ou último proprietário.

Na configuração final, `authenticated` também não consegue chamar a
função diretamente, por falta de USAGE em `private`. A lógica da guarda
foi testada como dono com `auth.uid()` simulado (TB1–TB6) e pelas
operações reais de remoção como `authenticated` (TB7/TB8 e T07–T09):

- remover membro comum funciona;
- remover outro proprietário funciona quando existe outro;
- último proprietário não remove a própria membership;
- regra A1 permanece válida;
- múltiplos proprietários continuam permitidos;
- nenhum índice único de proprietário foi criado.

### 4.6 `gen_short_code` limitado

`private.gen_short_code(len)`:

- aceita somente comprimentos de 6 a 12;
- rejeita 5, 13 e NULL com erro controlado SQLSTATE `22023`;
- gera 6, 8 e 12 caracteres nos testes;
- preserva o alfabeto de 31 caracteres sem `0/o/1/l/i`;
- preserva o padrão de 8 caracteres do DEFAULT;
- usa `extensions.gen_random_bytes` qualificado;
- mantém `search_path` vazio e SECURITY INVOKER;
- unicidade continua pela constraint UNIQUE de `doorbells.short_code`.

Mover `gen_short_code` para `private` foi preferido a mantê-la em
`public` só com limite de comprimento, porque o DEFAULT funciona sem
USAGE e assim ela também sai da superfície RPC.

### 4.7 Funções futuras

Para funções futuras criadas por `postgres`, a migration:

- revoga o default global de EXECUTE para PUBLIC;
- revoga defaults diretos de `anon`, `authenticated` e `service_role`
  em `public`;
- revoga defaults diretos dos mesmos papéis em `private`.

Consequência deliberada: função futura que deva ser chamável precisará
de `GRANT EXECUTE` explícito. Funções criadas por outro papel não são
cobertas e exigem revisão própria.

---

## 5. Auditoria individual das 11 funções

| Função | Schema final | Definer? | EXECUTE API | Observação |
|---|---|---:|---|---|
| `gen_short_code` | private | não | authenticated, service_role | Limite 6–12; DEFAULT preservado |
| `set_updated_at` | private | não | nenhum | Trigger; semântica da 0001 |
| `handle_new_user` | private | sim | nenhum | Trigger auth → profile |
| `add_owner_as_member` | private | sim | nenhum | Trigger de criação de owner |
| `prevent_owner_id_change` | private | sim | nenhum | `owner_id` imutável, inclusive service_role |
| `is_doorbell_member` | private | sim | authenticated | Helper RLS |
| `is_doorbell_owner` | private | sim | authenticated | Helper RLS |
| `is_last_owner` | private | sim | authenticated | Guarda de membership + A1 |
| `is_doorbell_member_by_folder` | private | sim | authenticated | Cast seguro de pasta |
| `is_doorbell_owner_by_folder` | private | sim | authenticated | Cast seguro de pasta |
| `get_public_doorbell` | public | sim | service_role | Contrato inalterado |

Nenhuma função mudou de SECURITY DEFINER/INVOKER. As definições de
trigger preservam a semântica da 0001; as diferenças são schema,
`search_path` vazio e referências qualificadas.

---

## 6. Alternativas avaliadas

### Revogar EXECUTE de `authenticated` e manter em `public`

Rejeitada. A sonda P2 provou que quebra SELECT legítimo protegido por
RLS. O mesmo raciocínio vale para UPDATE/DELETE e políticas de Storage
que chamam helpers.

### Manter helpers em `public` e confiar só na guarda de `is_last_owner`

Rejeitada. A guarda reduz inferência em `is_last_owner`, mas os demais
helpers continuariam chamáveis via RPC por autenticados e revelariam
membership/propriedade por UUID.

### Mover para `private` concedendo USAGE a `authenticated`

Funciona e é um padrão comum, mas não é o menor privilégio neste caso.
A sonda P11 provou que USAGE não é necessário para políticas/DEFAULT
já resolvidos. Sem USAGE, também a chamada SQL direta qualificada é
negada. Por isso a versão final não concede USAGE.

### Recriar funções e políticas no novo schema

Desnecessário e mais arriscado. `ALTER FUNCTION ... SET SCHEMA`
preserva o OID referenciado por políticas, triggers e DEFAULT. Os
diffs normalizados de políticas/referências têm 0 bytes.

### Mover também `get_public_doorbell` para `private`

Rejeitada nesta revisão. Ela é a função de fronteira destinada ao
servidor, já restrita a `service_role`, e a arquitetura prevê sua
chamada pelo servidor. Movê-la exigiria mudar o contrato de chamada e
não traria ganho proporcional.

---

## 7. Diferenças em relação à 0002 anterior

1. Cria schema `private` e nega USAGE/CREATE a todos os papéis da API.
2. Move 10 funções internas de `public` para `private`.
3. Mantém apenas `get_public_doorbell` em `public`, só service_role.
4. Revoga explicitamente `service_role` dos helpers, corrigindo o grant
   direto que poderia restar pelos default privileges modelados.
5. Limita `gen_short_code` a 6–12 caracteres, com erro controlado.
6. Fecha defaults de EXECUTE de funções futuras criadas por `postgres`
   (global PUBLIC + diretos em `public`/`private`).
7. Mantém `search_path` vazio, referências qualificadas, guarda de
   `is_last_owner`, triggers sem EXECUTE e semântica das 17 políticas.
8. Não altera F1: `INSERT ... RETURNING` continua tratado na aplicação
   M1 pela Opção 2 já decidida.

---

## 8. Testes e integridade

Ambiente: PostgreSQL 17.12 isolado, somente socket Unix local, sem TCP,
sem conexão com o Supabase real, stubs de `auth`/`storage`/
`supabase_realtime`, somente dados fictícios.

| Conjunto | Resultado |
|---|---:|
| Sonda de mecanismos RPC/USAGE | 13/13 PASS |
| Runner principal | 157/157 PASS |
| Validação estática | 50 verificações, 0 falhas |
| Diff normalizado das 17 políticas | 0 bytes |
| Diff normalizado de referências | 0 bytes |
| Testes obrigatórios pendentes no ambiente isolado | 0 |

Detalhes, modelagem honesta de RPC e lista de evidências estão em
`RELATORIO_TESTES_REVISAO.md`.

---

## 9. Confirmações de limites

- Nada foi executado no Supabase real.
- Nenhum `supabase db push`, `apply_migration` ou equivalente remoto
  foi executado.
- O projeto `toq-by-oppa-dev` não foi modificado.
- A migration 0001 não foi alterada; hash inicial e final idênticos.
- Nenhum commit ou push foi feito no GitHub; visibilidade e
  configurações do repositório não foram alteradas.
- Credenciais e `.env.local` não foram alterados nem copiados.
- M1 não foi iniciada; nenhum deploy foi feito.
- A preparação/validação local não autoriza aplicação futura.
