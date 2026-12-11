# TOQ by OPPA — Ressalvas finais da migration 0002

## Identificação

- Migration base congelada: `0001_init.sql` Revisão 2 — SHA-256
  `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`
  (conferido no início e no fim desta revisão; inalterada).
- Versões anteriores da 0002, não aplicadas e preservadas:
  `7d593239628a15adb1de367442dd2eb1c5612f310b505a06cce0add73d91c70d`
  (`~/workspace/toq-hardening/`) e
  `5000fde173a397d938aeae605629dfe818f19cd5fc650b55780bd81b727633d8`
  (`~/workspace/toq-hardening-revisao/`).
- Migration final: `supabase/migrations/0002_security_hardening.sql`
  neste pacote, 461 linhas — SHA-256
  `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a`.
- Parecer: **APTO COM RESSALVAS**. 215 testes isolados aprovados,
  0 falhas, nenhum teste obrigatório pendente no ambiente isolado.
  As ressalvas abaixo são verificações que dependem do Supabase
  real/painel e condições operacionais — não defeitos conhecidos do
  SQL.

---

## 1. Ressalvas que dependem do Supabase real

### R1. Confirmar que `private` não está exposto na Data API

A proteção RPC depende de `private` não estar na lista de schemas
expostos. O padrão documentado é `public, graphql_public`, e mesmo
exposição acidental não tornaria os helpers chamáveis sem USAGE
(defesa em profundidade demonstrada). Ainda assim, a configuração
real do `toq-by-oppa-dev` não foi verificada (sem acesso ao painel
nesta tarefa).

**Ação antes de aplicar:** seguir `RELATORIO_DATA_API_PRIVATE.md`
seção 5 (Dashboard → Data API → "Exposed schemas"; complementar:
`rolconfig` do `authenticator` e/ou teste HTTP somente de leitura).
Se `private` estiver exposto, não aplicar; remover da exposição ou
reavaliar. Nunca conceder USAGE em `private` aos papéis da API.

### R2. Confirmar o estado pós-0001

A 0002 final transforma diretamente o estado pós-0001, porque
nenhuma versão anterior da 0002 foi aplicada. Se, contrariando a
premissa, alguma 0002 anterior tiver sido aplicada manualmente em
algum ambiente, esta final não deve ser aplicada sem migration de
transição própria.

**Ação antes de aplicar:** conferir histórico
(`supabase migration list` ou consulta ao
`supabase_migrations.schema_migrations`) e SHA-256 dos arquivos.

### R3. Security Advisor, RPC real e smoke test são futuros

Advisor, RPC HTTP via PostgREST e smoke test no projeto real só
podem ser executados após futura aplicação autorizada
(`SECURITY_ADVISOR.md` seção 3). Não se afirma que avisos do painel
foram corrigidos.

### R4. Testes em PostgreSQL isolado, não no Supabase real

Stubs de `auth`/`storage`/`supabase_realtime`, `auth.uid()` por
variável de sessão (não JWT), `storage.foldername()` reimplementada,
sem PostgREST/Storage/Realtime reais. O comportamento de privilégios,
RLS, triggers e transações testado é do PostgreSQL 17.12, mesma
versão maior do projeto; diferenças de plataforma estão listadas em
`RELATORIO_TESTES_FINAIS.md`.

## 2. Ressalvas operacionais/documentadas

### R5. Default privileges só cobrem funções criadas por `postgres`

Funções futuras criadas por outro papel (plataforma ou customizado)
não são cobertas pelos defaults fechados e exigem revisão própria.
Funções futuras de `postgres` que devam ser chamáveis precisam de
`GRANT EXECUTE` explícito; esquecer falha fechado
(`permission denied`), inclusive para `service_role`. O restore de
default em `extensions` vale só para esse schema não exposto; não
replicar o restore em schema exposto (`public`, `graphql_public`).

### R6. EXECUTE de `authenticated` nos helpers continua necessário

Revogá-lo quebra as políticas RLS (sonda P2). A proteção é
schema não exposto + ausência de USAGE. Se um dia `private` for
exposto **e** USAGE for concedido, a exposição RPC volta
(demonstrado em FDEF-usage-com). Tratar as duas proibições como
invariantes do projeto.

### R7. `is_last_owner` e a guarda de membership

A guarda impede inferência por não-membros; na configuração final,
`authenticated` nem chama a função diretamente (sem USAGE). Se
USAGE/RPC um dia for concedido, membros poderão obter a resposta
verdadeira sobre proprietários da própria campainha, compatível com
membros verem a lista de membros. Se a modelagem de membros mudar,
rever a guarda.

### R8. Funções de trigger sem EXECUTE direto

Triggers disparam sem EXECUTE (provado). Fluxo futuro que precise
chamar uma dessas funções diretamente exigirá grant explícito e
revisão de schema; não conceder por conveniência.

### R9. Atomicidade depende do procedimento

O arquivo é integralmente transacional e sem `BEGIN`/`COMMIT` por
desenho. A garantia só vale com o procedimento recomendado
(`supabase db push`, ou wrapper manual em execução única no SQL
Editor, incluindo o histórico). Autocommit instrução a instrução
deixa estado parcial em caso de falha (A4). Ver
`RELATORIO_ATOMICIDADE.md`.

## 3. Pendências fora do escopo

| ID | Pendência | Estado |
|---|---|---|
| A3 | Retenção LGPD de 90 dias (`pg_cron` comentado) | Não tratada; antes do beta |
| F1 | `INSERT ... RETURNING` tratado na aplicação M1 (Opção 2) | Decidido; esta revisão não altera F1 |
| M2 | Sem política de UPDATE em `doorbell_members` | Não tratada |
| M5/M6 | `get_public_doorbell` retorna `id`/`facade_photo_path` crus; URL assinada é da aplicação | Não tratada |
| M7 | Arquivos órfãos no Storage ao excluir campainha | Não tratada |
| B2–B10 | Achados baixos/dependências da auditoria | Não tratados, exceto quando cobertos pela 0002 |
| B11 | `gen_random_bytes` sem qualificar | Tratado (`extensions.gen_random_bytes`) |

## 4. Condições para futura aplicação

1. Autorização formal e específica do senhor Jun.
2. Confirmar R1 (schemas expostos) e R2 (estado pós-0001/histórico).
3. Conferir SHA-256 da 0001 e da 0002 final imediatamente antes.
4. Aplicar somente em `toq-by-oppa-dev`, se essa for a autorização,
   pelo procedimento atômico recomendado.
5. Depois: Security Advisor, testes RPC, smoke test e monitoramento
   de logs (`SECURITY_ADVISOR.md` seção 3).
6. M1 continua bloqueada; nenhum deploy está autorizado por esta
   revisão.
