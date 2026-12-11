# TOQ by OPPA — Relatório final de segurança da migration 0002

## Parecer: **APTO COM RESSALVAS**

A migration `0002_security_hardening.sql` final está tecnicamente
pronta para ser submetida à autorização formal do senhor Jun. Os
três pontos pendentes da auditoria foram analisados; um deles gerou
uma correção mínima de SQL, os outros dois foram resolvidos por
análise, demonstração e procedimento documentado. As ressalvas
restantes são verificações que dependem do Supabase real/painel e
condições operacionais — não defeitos conhecidos do SQL. Por isso o
parecer não é APTO pleno: confirmar a configuração real da Data API
e executar Advisor/RPC/smoke test exige o projeto real, fora dos
limites desta tarefa.

**Esta revisão não autoriza aplicação.** A 0002 continua sem
aplicação, a 0001 permanece congelada e a M1 permanece bloqueada.

## Identificação e hashes

| Arquivo | Linhas | SHA-256 |
|---|---:|---|
| `0001_init.sql` Revisão 2 (congelada, aplicada) | 535 | `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e` |
| `0002_security_hardening.sql` anterior (não aplicada, preservada) | — | `7d593239628a15adb1de367442dd2eb1c5612f310b505a06cce0add73d91c70d` |
| `0002_security_hardening.sql` revisada/RPC (não aplicada, preservada) | 420 | `5000fde173a397d938aeae605629dfe818f19cd5fc650b55780bd81b727633d8` |
| **`0002_security_hardening.sql` final (este pacote)** | **461** | **`1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a`** |

Hash da 0001 conferido no início e no fim: inalterada. Versões
anteriores preservadas em `~/workspace/toq-hardening/` e
`~/workspace/toq-hardening-revisao/`; diff revisada→final em
`testes/diff_0002_revisada_final.txt`.

## O que foi analisado

### Ponto 1 — Exposição do schema `private` (`RELATORIO_DATA_API_PRIVATE.md`)

- Padrão documentado do Supabase: schemas expostos da Data API são
  `public, graphql_public`; schema customizado só é exposto por ação
  deliberada (adicionar à lista + grants). `private`, criado pela
  migration, não entra automaticamente.
- Defesa em profundidade demonstrada: mesmo se `private` fosse
  exposto por engano, sem `USAGE` os papéis da API não conseguem
  chamar os helpers (`permission denied for schema private`),
  enquanto políticas/DEFAULT seguem funcionando por OID.
- Caminhos alternativos avaliados: RPC em `public` (só
  `get_public_doorbell`, só `service_role`), GraphQL, headers de
  schema não exposto (PGRST106), conexão direta (papéis da API sem
  login), Storage/Realtime e o restore em `extensions`. Nenhum
  reabre os helpers na configuração final.
- Entregues instruções precisas de confirmação pré-aplicação:
  Dashboard (Data API → "Exposed schemas"), consulta somente de
  leitura ao `rolconfig` do `authenticator`, conferência de
  `has_schema_privilege` e teste HTTP somente de leitura com
  `Accept-Profile: private`, incluindo o que fazer se `private`
  aparecer exposto (não aplicar).
- **Não verificado** (sem acesso ao painel, por limite da tarefa):
  a lista real de schemas expostos do `toq-by-oppa-dev`.

### Ponto 2 — Default privileges (`RELATORIO_DEFAULT_PRIVILEGES.md`)

- Mecânica comprovada (sonda D1–D7, 15/15): revoke por schema não
  remove o default global de `PUBLIC` — o revoke global é
  necessário; ele alcança todos os schemas para funções futuras de
  `postgres`; grant por schema soma de volta só naquele schema;
  outros papéis criadores não são cobertos.
- Risco encontrado: extensão real (`pg_trgm`) instalada como
  `postgres` após o revoke global nasce com funções sem `EXECUTE`
  para `PUBLIC`/`authenticated` (D6) — quebra silenciosa futura.
- **Correção mínima aplicada** (única mudança de SQL): restore de
  default `EXECUTE` para `PUBLIC` restrito ao schema `extensions`
  (não exposto, de biblioteca), com `create schema if not exists
  extensions` defensivo. `public`, `private`, `auth`, `storage`,
  `realtime` e `graphql_public` permanecem fail-closed; nenhum
  privilégio existente foi ampliado.
- Compatibilidade: migrations futuras precisam de `GRANT EXECUTE`
  explícito para função chamável (falha fechado se esquecer);
  serviços internos da plataforma criam funções com papéis próprios,
  fora do alcance destes defaults; objetos existentes intactos.

### Ponto 3 — Aplicação atômica (`RELATORIO_ATOMICIDADE.md`)

- Inventário: 47 instruções, todas transacionais, nenhuma exige
  execução fora de transação, nenhum `BEGIN`/`COMMIT` no arquivo —
  formato correto, sem alteração necessária neste ponto.
- Método recomendado: `supabase db push` (CLI), que executa a
  migration em transação junto com o registro em
  `supabase_migrations.schema_migrations`. Alternativa: SQL Editor
  com wrapper manual `BEGIN; arquivo; insert histórico; COMMIT;`
  numa única execução.
- Demonstrado (A0–A6, 7/7): sucesso integral; rollback integral em
  falha no meio e em falha no histórico; estado parcial apenas no
  método errado (autocommit); `COMMIT` interno quebraria a
  atomicidade com o histórico — por isso o arquivo não o contém.

## O que foi alterado localmente

Somente a seção 8 da 0002 (duas instruções) e comentários de
cabeçalho/atomicidade, conforme diff. Nenhuma outra instrução
mudou: schema `private`, movimentação das 10 funções internas,
redefinições com `search_path` vazio, ACLs, guarda de
`is_last_owner`, limite 6–12 de `gen_short_code`,
`get_public_doorbell` só `service_role` e semântica das 17
políticas estão como na versão revisada validada.

## O que foi testado

PostgreSQL 17.12 isolado, socket local, stubs, dados fictícios;
suíte completa repetida contra o arquivo final (hash acima):

| Conjunto | Resultado |
|---|---:|
| Sonda RPC/USAGE | 13/13 PASS |
| Runner principal (RLS/Storage/triggers/privilégios/short_code/regressão) | 157/157 PASS |
| Sonda de default privileges (D1–D7) | 15/15 PASS |
| Atomicidade (A0–A6) | 7/7 PASS |
| Defaults no estado final + defesa em profundidade (FDEF) | 23/23 PASS |
| Validação estática | 50 verificações, 0 falhas |
| Diffs normalizados (17 políticas; referências) | 0 bytes; 0 bytes |
| **FAIL / pendentes no ambiente isolado** | **0 / 0** |

Detalhes em `RELATORIO_TESTES_FINAIS.md`; evidências em `testes/`.

## O que não foi possível verificar

- Lista real de schemas expostos e qualquer configuração do painel
  do `toq-by-oppa-dev` (instruções entregues; confirmação é
  pré-condição de aplicação).
- RPC HTTP real via PostgREST, Security Advisor no painel e smoke
  test no projeto real (somente após futura aplicação autorizada).
- Estado real do histórico de migrations do projeto (premissa
  pós-0001 a confirmar antes de aplicar).

## Ressalvas que ainda dependem do Supabase real

Resumo; detalhe em `RESSALVAS_FINAIS.md`:

1. Confirmar `private` fora dos schemas expostos (R1).
2. Confirmar estado pós-0001 e que nenhuma 0002 anterior foi
   aplicada (R2).
3. Após futura aplicação: Security Advisor, testes RPC, smoke test
   e monitoramento de logs (R3).
4. Testes foram isolados com stubs, não no Supabase real (R4).
5. Defaults só cobrem funções futuras de `postgres`; invariantes
   operacionais: nunca expor `private`, nunca conceder USAGE nele
   aos papéis da API, aplicar só pelo procedimento atômico
   (R5–R9).
6. Fora do escopo e inalteradas: A3 (retenção LGPD), F1 (M1), M2,
   M5/M6, M7 e achados baixos aplicáveis.

## Justificativa do parecer

APTO COM RESSALVAS porque: (i) o SQL final preserva integralmente o
comportamento aprovado (215/215 testes isolados, políticas
idênticas), (ii) o único risco de alcance encontrado (defaults em
`extensions`) foi corrigido com a menor alteração possível e
revalidado, (iii) a atomicidade está garantida pelo procedimento
recomendado e demonstrada, inclusive os modos de falha a evitar, e
(iv) restam apenas verificações que, por limite expresso da tarefa,
dependem do painel/projeto real — documentadas com instruções
precisas como pré-condições de aplicação, sem nenhum defeito
conhecido pendente no arquivo.

## Confirmações

- 0001 inalterada (hash no início e no fim idêntico).
- Nada executado no Supabase real; `toq-by-oppa-dev` não modificado;
  nenhum `db push`/`apply_migration`; nenhum login no dashboard.
- Nenhum commit/push/PR no GitHub; visibilidade e configurações do
  repositório intactas.
- Credenciais e `.env.local` não alterados nem copiados; nenhum
  segredo em arquivos ou relatórios.
- M1 não iniciada; nenhum deploy.
- Aguardar autorização formal e específica do senhor Jun antes de
  qualquer aplicação no banco.
