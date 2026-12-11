# Correção B — Concorrência do último proprietário

Projeto: TOQ by OPPA — M1 (NÃO aprovada; aprovação exclusiva do Senhor Jun)
Data: 2026-12-11
Base conferida: código local em ~/workspace/toq-m1/toq, commit 6e2cc9246bb5bbfa6810a0d77efe30e61f8eacb6,
idêntico (diff -rq, exit 0, excluídos node_modules/.next/.git/.env.local) à fonte do push
~/workspace/toq-m1-push/toq-oppa-m1/toq, publicado em juniorfranca0119-lgtm/leitura main
c876dc5432b8a32f11a3fd2a6a1da78a7e983eaf sob toq-oppa-m1/.
Migrations inalteradas no início e no fim: 0001 ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e;
0002 1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a.
Sem push ao GitHub, sem acesso/escrita no Supabase real, sem DDL real, sem migrations novas/alteradas,
sem deploy, sem convites, sem Google OAuth, sem M2.

## Classificação: BLOQUEADO POR NECESSIDADE DE AUTORIZAÇÃO
(vulnerabilidade reproduzida; correção exige migration, apenas proposta abaixo)

## Análise transacional
A política `members_delete_owner_or_self` usa `private.is_last_owner()` (EXISTS /
NOT EXISTS, STABLE, SECURITY DEFINER) sem nenhum lock. Em READ COMMITTED
(padrão do PostgREST/Supabase), cada DELETE enxerga apenas dados commitados no
início do comando e trava apenas a própria linha. Com 2 proprietários, duas
transações que removem cada uma a si veem "existe outro proprietário", passam na
política, excluem linhas diferentes sem conflito de lock e commitam: estado
persistido com ZERO proprietários. A validação no frontend não resolve (duas
sessões/dispositivos) e não foi usada como substituta.

## Reprodução (PostgreSQL isolado, sem Supabase real)
Cluster local socket Unix sem TCP, PostgreSQL 16.16, stubs reutilizados de
~/workspace/toq-auditoria-pos-0002/testes/setup_stubs.sql, migrations congeladas
aplicadas sem alteração. Script: testes/test_concorrencia.py; saída:
testes/concorrencia_resultados.txt.
- 1 proprietário tentando sair: 0 linhas, restou 1 — PASS
- 2 proprietários, um sai: 1 linha, restou 1 — PASS
- Proprietário remove membro comum: 1 linha, restaram 2 — PASS
- Concorrente (barreira real entre DELETE e COMMIT das duas transações),
  3/3 tentativas: A excluiu 1, B excluiu 1, proprietários restantes = 0 — FAIL
  (vulnerável, determinístico neste interleaving)

## Proposta separada (NÃO implementada; aguarda autorização do Senhor Jun)
Migration futura 0003 com trigger BEFORE DELETE em doorbell_members que, para
role='owner', trava a linha da campainha (SELECT ... FOR UPDATE em doorbells),
reconta proprietários já serializado e levanta exceção se for o último; se a
campainha não existir mais (cascata), permite. Validada SOMENTE no banco isolado
descartável (testes/test_proposta_trigger.py, testes/proposta_resultados.txt):
3/3 tentativas concorrentes com exatamente 1 exclusão, 1 bloqueio e 1
proprietário restante; exclusão da campainha em cascata continuou funcionando.
Ressalvas da proposta: a segunda remoção passa a retornar ERRO (exceção) em vez
de 0 linhas — a aplicação já mapeia erro para mensagem genérica em removeMember,
mas convém mensagem específica; exclusão de conta do criador (cascata via
owner_id) e do único proprietário não-criador continuam decisões separadas já
registradas; deadlock teórico se duas campainhas forem travadas em ordens
opostas numa mesma transação multi-campainha (fluxo atual é de uma campainha).
Nenhum DDL foi executado no Supabase real e nenhuma migration foi criada/alterada.
