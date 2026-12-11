# TOQ by OPPA — Ressalvas (migration 0002)

## Identificação

- **Migration base (congelada):** `0001_init.sql` Revisão 2 — SHA-256
  `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`.
- **Migration complementar:** `0002_security_hardening.sql` — SHA-256
  `7d593239628a15adb1de367442dd2eb1c5612f310b505a06cce0add73d91c70d`.
- **Parecer:** **APTO COM RESSALVAS** para futura aplicação (que
  depende de aprovação formal).

---

## 1. Ressalvas da validação desta migration

### R1. O Security Advisor NÃO foi executado
O Security Advisor é um recurso do painel do Supabase e não pode ser
executado num cluster PostgreSQL isolado. O documento
`SECURITY_ADVISOR.md` mapeia cada achado à regra correspondente e
indica se a 0002 o resolve **em tese**. A confirmação de que o aviso
`Function Search Path Mutable` desaparece só poderá ser feita no
dashboard do Supabase **após uma futura aplicação** da 0002.
**Ação:** após aplicar (com aprovação), conferir o Advisor no
dashboard e registrar o resultado.

### R2. Testes em cluster isolado, não no Supabase real
Todos os testes rodaram em PostgreSQL 17.12 isolado, com stubs de
`auth`/`storage`/`supabase_realtime`. Os desvios em relação ao
Supabase real estão documentados em `testes/setup_stubs.sql` e em
`RELATORIO_TESTES.md` §5 (ex.: `auth.uid()` lê a variável de sessão
`app.uid`, não um JWT; `storage.foldername()` é reimplementação;
`pg_cron` ausente; `storage.objects` com só as colunas usadas pelas
políticas). O comportamento com JWT real, Storage real e Realtime
real só poderá ser confirmado no projeto `toq-by-oppa-dev` após
aplicação (com aprovação).
**Ação:** após aplicar (com aprovação), repetir um smoke test no
projeto real (criar campainha, promover co-proprietário, remover
membro, ler foto) e conferir o Advisor.

### R3. Versão do PostgreSQL de teste = versão do projeto real
O cluster isolado usa PostgreSQL **17.12**, a mesma versão informada
para o projeto real (`toq-by-oppa-dev`, 17.12). Não há diferença de
versão a registrar. (A rota alternativa `pgserver` 16.2 foi preparada
como fallback, mas não foi necessária.)

### R4. A proposta não tinha arquivo-fonte
Nenhum arquivo de proposta SQL foi localizado no workspace. A 0002
foi redigida a partir da especificação do usuário, revisada
criticamente e corrigida conforme os testes. Se existir um
arquivo-fonte de proposta em outro lugar (fora do workspace
pesquisado), ele deve ser comparado com esta 0002 antes de qualquer
aplicação, para garantir que não haja divergência de intenção.
**Ação:** confirmar com o senhor Jun se existe um arquivo-fonte de
proposta a confrontar.

### R5. Revogação de EXECUTE das funções de trigger é estrita
A 0002 revoga EXECUTE das 4 funções de trigger até de `service_role`.
Os testes provam que os triggers disparam sem EXECUTE em PostgreSQL
17.12 (sonda 5/5, T15). Se, no Supabase real, algum fluxo interno
precisar **chamar diretamente** uma dessas funções (não via trigger),
a chamada falhará com `permission denied for function` e será preciso
conceder EXECUTE explicitamente ao papel que precisar. Isso não foi
observado nos testes, mas é um comportamento a monitorar após a
aplicação.
**Ação:** após aplicar, observar os logs por `permission denied for
function` nas primeiras operações.

### R6. `is_last_owner` com guarda de membership — semântica preservada, mas a guarda depende de `is_doorbell_member`
A guarda chama `public.is_doorbell_member(p_doorbell)`, que por sua
vez consulta `doorbell_members`. Se, no futuro, a definição de
"membro" mudar (ex.: novo papel ou nova tabela), a guarda deve ser
revisada junto. Hoje, a guarda está correta e testada (TB1–TB9, T09).
**Ação:** nenhuma agora; revisar se a modelagem de membros mudar.

---

## 2. Pendências conhecidas que a 0002 NÃO resolve (fora do escopo)

Estas pendências vêm da auditoria final da 0001 e permanecem abertas.
A 0002 não as altera nem as resolve; estão listadas aqui para não
serem esquecidas.

| ID | Pendência | Status | Prazo |
|---|---|---|---|
| A3 | Retenção LGPD de 90 dias (`pg_cron` comentado) | Não tratada | Antes do beta |
| F1 | `INSERT ... RETURNING` falha (resolvido na aplicação M1, Opção 2) | Decidido (Opção 2); a 0002 não altera F1 | M1 |
| M2 | Sem política de UPDATE em `doorbell_members` (troca de papel exige delete+insert) | Não tratada | M1/beta |
| M5/M6 | `get_public_doorbell` retorna `id` e `facade_photo_path` crus; URL assinada é responsabilidade da aplicação | Não tratada (aplicação) | M2 |
| M7 | Arquivos órfãos no Storage ao excluir campainha (limpeza é da aplicação) | Não tratada (aplicação) | M1 |
| B2–B9 | Achados baixos da auditoria (status, `distance_m`, corpo de mensagem vazio, índice em `expires_at`, máquina de estados de ring, formato de telefone, `search_path` de funções, viés de `short_code`, `display_name` nulo) | Não tratados | Conforme priorização |
| B10 | Migration não executa `ALTER TABLE storage.objects ENABLE ROW LEVEL SECURITY` (assume o padrão do Supabase) | Não tratada; depende do padrão do Supabase | Antes de aplicar em outro projeto |
| B11 | `gen_short_code` usava `gen_random_bytes` sem qualificar | **Tratada pela 0002** (`extensions.gen_random_bytes`) | — |

---

## 3. Outras pendências do projeto (fora desta migration)

- Configuração segura de `SUPABASE_SERVICE_ROLE_KEY` no `.env.local`
  (por rota que não exponha o valor).
- Provisionamento de LiveKit e Upstash; integração do Turnstile na
  interface; URLs assinadas para fotos; validação do caminho de
  upload no Storage (aplicação).
- Recebimento/revisão de `AGENT_SETUP_M0.md`.
- M1 continua bloqueada até aprovação formal expressa.

---

## 4. Condições para a futura aplicação da 0002

1. Aprovação formal do senhor Jun (a preparação não autoriza a
   aplicação).
2. Confrontar com eventual arquivo-fonte de proposta (R4).
3. Aplicar somente no projeto `toq-by-oppa-dev` (não em outro projeto).
4. Após aplicar, conferir no dashboard: Advisor sem o aviso de
   `search_path` mutável (R1) e smoke test funcional (R2, R5).
5. Registrar o resultado da aplicação (data, responsável, Advisor,
   smoke test) junto a este pacote.

---

## 5. Integridade

- Hash da 0001 (antes e depois de todo o trabalho):
  `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`
  — **inalterada**.
- Hash da 0002:
  `7d593239628a15adb1de367442dd2eb1c5612f310b505a06cce0add73d91c70d`
  (377 linhas).
- Nada foi executado no Supabase real. Nenhuma credencial ou
  `.env.local` foi usada, copiada ou incluída. M1 não foi iniciada.
  Nenhum deploy foi feito.
