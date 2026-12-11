# TOQ by OPPA — Ressalvas da revisão RPC da 0002

## Identificação

- Migration base congelada: `0001_init.sql` Revisão 2 — SHA-256
  `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`.
- Migration anterior não aplicada: SHA-256
  `7d593239628a15adb1de367442dd2eb1c5612f310b505a06cce0add73d91c70d`.
- Migration revisada: `supabase/migrations/0002_security_hardening.sql`
  neste pacote, 420 linhas — SHA-256 `5000fde173a397d938aeae605629dfe818f19cd5fc650b55780bd81b727633d8`.
- Parecer: **APTO COM RESSALVAS**. Testes: sonda 13/13, runner
  principal 157/157, validação estática 50 verificações e 0 falhas.
  Nenhum teste obrigatório ficou pendente no ambiente isolado; as
  verificações no Supabase real/PostgREST/Advisor são futuras e estão
  listadas abaixo.

---

## 1. Ressalvas desta revisão

### R1. `private` não pode estar exposto na Data API

A proteção RPC dos helpers depende de `private` não estar configurado
como schema exposto do PostgREST/Data API. Nos testes isolados não há
PostgREST; a exposição foi modelada por schema + EXECUTE/USAGE (USAGE final: nenhum papel da API). Não
foi possível confirmar a configuração real do projeto sem acesso ao
painel, e nenhum acesso ao painel foi feito nesta tarefa.

**Ação antes de aplicar:** confirmar nas configurações da Data API
que os schemas expostos não incluem `private`. Se incluírem, remover
`private` da exposição antes de aplicar ou reavaliar a solução.

### R2. Testes em PostgreSQL isolado, não no Supabase real

Os testes usam PostgreSQL 17.12 isolado, socket local, stubs de
`auth`/`storage`/`supabase_realtime` e dados fictícios. Diferenças
relevantes: `auth.uid()` lê variável de sessão, não JWT;
`storage.foldername()` é reimplementada; não há PostgREST, Storage
real, Realtime real nem Security Advisor.

**Ação após futura aplicação autorizada:** smoke test no projeto real
e testes RPC como `anon`, `authenticated` e servidor/`service_role`.

### R3. Security Advisor não executado

O Advisor é recurso do painel e não foi executado. `SECURITY_ADVISOR.md`
separa achados comprovados localmente de expectativas. Não se deve
afirmar que avisos foram corrigidos no painel sem consultá-lo após
futura aplicação.

### R4. Premissa de estado pós-0001

A 0002 revisada foi preparada para transformar o estado pós-0001,
porque a 0002 anterior nunca foi aplicada. Se, contrariando essa
premissa, a 0002 anterior tiver sido aplicada manualmente em algum
ambiente, esta revisada não deve ser aplicada sem uma migration de
transição própria: as funções já estariam redefinidas em `public` com
outros privilégios e a premissa de partida seria diferente.

### R5. Default privileges só cobrem funções criadas por `postgres`

A revogação de defaults de EXECUTE vale para funções futuras criadas
pelo papel `postgres`. Funções criadas por outro papel, por extensão
ou por automação da plataforma podem nascer com outros privilégios e
precisam de revisão própria.

Consequência operacional deliberada: funções futuras criadas por
`postgres` que devam ser chamáveis precisarão de `GRANT EXECUTE`
explícito. Se uma migration futura esquecer o grant, a chamada
falhará com `permission denied for function` em vez de nascer exposta.

### R6. EXECUTE de `authenticated` nos helpers continua necessário

Não é seguro simplesmente revogar EXECUTE de `authenticated` nos
helpers: a sonda P2 demonstrou que isso quebra consultas legítimas
protegidas por RLS. A revisada mantém esse EXECUTE, move os helpers
para `private` e não concede USAGE em `private` a nenhum papel da API.
Se `private` for exposto no futuro na Data API, a exposição RPC volta
a ser possível para autenticados, porque o EXECUTE necessário às
políticas continuará existindo.

### R7. `is_last_owner` continua dependendo da guarda de membership

A guarda impede inferência por não-membros. Na configuração final,
`authenticated` nem consegue chamar `private.is_last_owner`
diretamente, por falta de USAGE em `private`; a lógica da guarda foi
testada como dono com `auth.uid()` simulado e pelas operações reais de
remoção. Se um dia USAGE/RPC for concedido, membros da campainha
poderão obter a resposta verdadeira sobre proprietários daquela
campainha, o que é compatível com membros verem a lista de membros.
Se a modelagem de membros mudar, a guarda deve ser revista.

### R8. Funções de trigger sem EXECUTE direto

As quatro funções de trigger continuam sem EXECUTE para os papéis da
API. Os testes provam que os triggers disparam. Se algum fluxo futuro
precisar chamar uma dessas funções diretamente (não via trigger), será
necessário conceder EXECUTE explicitamente ao papel correto e revisar
se ela deve sair de `private`.

---

## 2. Pendências fora do escopo

| ID | Pendência | Estado |
|---|---|---|
| A3 | Retenção LGPD de 90 dias (`pg_cron` comentado) | Não tratada; antes do beta |
| F1 | `INSERT ... RETURNING` tratado na aplicação M1 (Opção 2) | Decidido; revisão não altera F1 |
| M2 | Sem política de UPDATE em `doorbell_members` | Não tratada |
| M5/M6 | `get_public_doorbell` retorna `id`/`facade_photo_path` crus; URL assinada é da aplicação | Não tratada |
| M7 | Arquivos órfãos no Storage ao excluir campainha | Não tratada |
| B2–B10 | Achados baixos/dependências da auditoria | Não tratados, exceto quando cobertos pela 0002 |
| B11 | `gen_random_bytes` sem qualificar | Tratado (`extensions.gen_random_bytes`) |

---

## 3. Condições para futura aplicação

1. Autorização formal e específica do senhor Jun.
2. Confirmar que o banco está no estado pós-0001 e que a 0002 anterior
   não foi aplicada.
3. Confirmar que `private` não está entre os schemas expostos da
   Data API.
4. Conferir SHA-256 da 0001 e da 0002 revisada imediatamente antes.
5. Aplicar somente em `toq-by-oppa-dev`, se essa for a autorização.
6. Depois: Security Advisor, testes RPC, smoke test funcional e
   monitoramento de logs, conforme `SECURITY_ADVISOR.md`.
7. M1 continua bloqueada; nenhum deploy está autorizado por esta
   revisão.
