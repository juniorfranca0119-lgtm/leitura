# TOQ by OPPA — Testes finais da migration 0002 (revisão final)

## Identificação

- Migration testada: `supabase/migrations/0002_security_hardening.sql`
  neste pacote, 461 linhas — SHA-256
  `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a`.
- Base: `0001_init.sql` Revisão 2 — SHA-256
  `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`
  (conferido no início e no fim; inalterada).
- Ambiente: PostgreSQL **17.12** isolado
  (`PostgreSQL 17.12 (Ubuntu 17.12-1.pgdg24.04+1)`,
  `testes/postgres_version.txt`), somente socket Unix local
  (`/tmp/pgsock17-final`, porta 54402), sem TCP, sem conexão com o
  Supabase real. Stubs de `auth`/`storage`/`supabase_realtime`
  (`testes/setup_stubs.sql`), dados fictícios. Cluster parado ao
  final do trabalho.
- Como houve alteração de SQL nesta revisão (seção 8, ver
  `RELATORIO_DEFAULT_PRIVILEGES.md`), **toda** a suíte foi repetida
  contra o arquivo final entregue, cujo hash é o acima.

## Totais

| Conjunto | Resultado | Evidência |
|---|---:|---|
| Sonda RPC/USAGE (mecanismos) | **13/13 PASS** | `testes/probe_rpc_results.txt` |
| Runner principal (RLS, Storage, triggers, privilégios, short_code, regressão) | **157/157 PASS** | `testes/results.txt` |
| Sonda de default privileges (mecânica D1–D7) | **15/15 PASS** | `testes/probe_default_privileges_results.txt` |
| Atomicidade (A0–A6) | **7/7 PASS** | `testes/test_atomicity_results.txt` |
| Defaults no estado final + defesa em profundidade (FDEF) | **23/23 PASS** | `testes/test_defaults_final_results.txt` |
| Validação estática do arquivo | **50 verificações, 0 falhas** | `testes/validacao_estatica.txt` |
| Diff normalizado das 17 políticas (antes/depois) | **0 bytes** | `testes/policies_normalized_diff.txt` |
| Diff normalizado de referências (políticas/triggers/DEFAULT) | **0 bytes** | `testes/references_normalized_diff.txt` |
| **FAIL** | **0** | — |
| **Testes obrigatórios pendentes no ambiente isolado** | **0** | — |

Total de testes executados: **215** (13 + 157 + 15 + 7 + 23), além
das 50 verificações estáticas. Nenhum teste obrigatório ficou
pendente no ambiente isolado; os itens não executados são os que
dependem do Supabase real/painel (seção "Não executados").

## Cobertura (resumo por área)

- **RLS e membros:** leitura por membros, não-membro sem acesso,
  co-proprietários editando, remoção de membro comum, remoção de
  outro proprietário havendo outro, bloqueio da remoção do último
  proprietário (A1), usuário removido sem leitura, eventos e
  mensagens legíveis por membros.
- **Triggers (4):** cadastro cria profile, INSERT de campainha cria
  membership de owner, `owner_id` imutável (inclusive
  `service_role`), `updated_at` atualizado — todos sem EXECUTE
  direto para papéis da API.
- **DEFAULT e short_code:** `private.gen_short_code(8)` funciona no
  INSERT de `authenticated` e de `service_role`; comprimentos
  5/6/8/12/13/NULL testados (6–12 aceitos, demais com erro
  controlado); alfabeto e unicidade preservados.
- **Storage:** leitura por membros; upload/substituição/exclusão só
  por proprietários; pasta inválida negada sem erro de cast.
- **Privilégios:** matriz completa de EXECUTE por função e papel
  (`has_function_privilege`); `anon` não executa nenhuma função
  interna; helpers só `authenticated`; `get_public_doorbell` só
  `service_role`; nenhum papel da API com USAGE/CREATE em `private`;
  chamada SQL direta qualificada a `private.*` negada sem USAGE.
- **Políticas:** as 17 políticas existem e são semanticamente
  idênticas às da 0001 (diff normalizado de 0 bytes; só mudou a
  qualificação `private.*` nas referências).
- **F1 preservado:** `INSERT ... RETURNING` continua falhando como
  na 0001, para tratamento na aplicação M1 (Opção 2);
  `doorbells_select_member` intacta.
- **Default privileges (novo):** mecânica D1–D7 (revoke por schema
  não remove default global; revoke global fecha todos os schemas;
  restore por schema só em `extensions`; outro papel criador não
  coberto; extensão real `pg_trgm` quebraria sem restore e funciona
  com restore) e estado final FDEF (funções futuras de `postgres`
  fechadas em `public`/`private`/`auth`/`storage`, abertas só em
  `extensions`).
- **Atomicidade (novo):** A0–A6 — inventário transacional, sucesso
  integral com histórico, rollback integral em falha no meio e em
  falha no histórico, estado parcial apenas no método errado
  (autocommit) e quebra de atomicidade com COMMIT interno.
- **Defesa em profundidade (novo):** sem USAGE, chamada direta
  negada; com USAGE hipotético, helper seria chamável (registrado
  como hipótese a nunca conceder); estado final restaurado e
  conferido após o teste.

## Não executados (limite da tarefa)

- RPC HTTP real via PostgREST do projeto.
- Confirmação da lista de schemas expostos no painel do
  `toq-by-oppa-dev` (instruções em `RELATORIO_DATA_API_PRIVATE.md`).
- Security Advisor no painel.
- Smoke test no Supabase real.
- Aplicação da migration (expressamente não autorizada).

Estes itens não são testes pendentes do ambiente isolado; são
verificações futuras, dependentes de autorização formal e acesso ao
projeto real. Por isso o parecer é APTO COM RESSALVAS, e não APTO,
apesar de 215/215 testes isolados aprovados.

## Reprodução

```bash
bash testes/setup_cluster.sh
PGSOCK=/tmp/pgsock17-final PGPORT=54402 PGDATABASE=toqtest_final \
  python3 testes/run_tests.py
PGSOCK=/tmp/pgsock17-final PGPORT=54402 \
  python3 testes/probe_default_privileges.py
PGSOCK=/tmp/pgsock17-final PGPORT=54402 PGDATABASE=toqtest_final \
  python3 testes/test_atomicity.py
PGSOCK=/tmp/pgsock17-final PGPORT=54402 PGDATABASE=toqtest_final \
  python3 testes/test_defaults_final.py
python3 testes/validate_0002.py   # requer sqlparse
```
