# Evidências de testes — candidata 0003

Data: 2026-12-11. Ambiente: PostgreSQL **16.16 isolado** (socket Unix local
`/tmp/toq-0003-sock`, porta 54413, `listen_addresses=''` sem TCP), stubs de
`~/workspace/toq-auditoria-pos-0002/testes/setup_stubs.sql`, usuários fictícios.
Banco descartável `toq_0003` recriado pelo script: stubs + 0001 congelada +
0002 congelada + candidata 0003. **Supabase real: nenhum teste, nenhum DDL.**
Projeto real é PostgreSQL 17.12; diferença registrada como ressalva.

Script: `testes/test_0003_candidata.py` · Saída completa:
`testes/resultados_0003.txt` · Hashes: `testes/hashes.txt`

## Resultado: 35/35 PASS, exit 0

| Grupo | Cenários | Resultado |
|---|---|---|
| Sequencial/RLS | único proprietário sai (0 linhas); DELETE direto postgres do último → `23514` sem dados pessoais; `service_role` bloqueado pelo trigger; 2 proprietários um sai e o restante não; 3 proprietários dois saem e o último não | 5/5 PASS |
| Membros comuns | removido por proprietário; sai sozinho com 1 proprietário; membro comum/não-membro não removem proprietário (RLS 0 linhas) | 3/3 PASS |
| Concorrente auto-remoção | 2 proprietários, barreira de largada simultânea, 5 tentativas: exatamente 1 sai (outro `23514` ou 0 linhas), sempre 1 proprietário restante | 5/5 PASS |
| Concorrente cruzado | A remove B × B remove A, 3 tentativas: exatamente 1 remoção, 1 proprietário | 3/3 PASS |
| Concorrente membro | saída de proprietário × remoção de membro comum: ambas concluem | 1/1 PASS |
| Cascata campainha | único proprietário exclui; co-proprietário exclui; excluir × sair concorrente 3 tentativas: invariante sempre (deadlock `40P01` abortou a exclusão da campainha em 3/3, retry conclui) | 5/5 PASS |
| Cascata conta | criador: campainha apagada mesmo com co-proprietário; único não-criador: conta excluída, campainha sem proprietário (escolha documentada); co-proprietário: resta 1 | 3/3 PASS |
| Lote | DELETE dos 2 proprietários num comando aborta (`23514`, nada persiste); proprietário+membro com outro proprietário restante funciona | 2/2 PASS |
| Deadlock multi-campainha | ordens opostas em 2 campainhas: um aborta `40P01`, nenhuma sem proprietário | 1/1 PASS |
| Permissões/desenho | função em `private`, SECURITY DEFINER, `search_path=""`, EXECUTE negado a anon/authenticated/service_role/PUBLIC; trigger não-interno; default privileges pós-0002 sem EXECUTE para API; chamada direta `authenticated` → `42501` | 4/4 PASS |
| Regressão subconjunto | F1 INSERT sem RETURNING + SELECT por UUID; proprietário removido não lê a campainha | 2/2 PASS |
| Formato | reaplicar a candidata sem erro e proteção continua ativa; sem `BEGIN`/`COMMIT` no arquivo (só bloco PL/pgSQL) | 1/1 PASS |

Comparação com a reprodução anterior (sem a candidata): concorrente deixava
0 proprietários em 3/3; com a candidata, 5/5 auto-remoção e 3/3 cruzada com
exatamente 1 proprietário restante.

## Regressão do app M1 corrigido (sem alterar `src/`)

Em `~/workspace/toq-m1/toq` (commit `aad4090`, árvore limpa antes e depois):

| Comando | Exit | Contagem |
|---|---:|---|
| `npm ci` | 0 | 412 pacotes |
| `npm run lint` | 0 | — |
| `npm run typecheck` | 0 | — |
| `npm test` | 0 | 67/67 |
| `npm run build` | 0 | rotas geradas |

## Hashes (início e fim, inalterados)

- 0001: `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`
- 0002: `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a`
- 0003 candidata: `a0e48a876ad1bab3b21e069028f728e3b8565e38c0504437d742fbd96bc3b9ef`

## Não executado

- Supabase real: nada (sem DDL, sem leitura nova, sem smoke).
- RPC HTTP via PostgREST como anon/authenticated/service_role.
- Security Advisor real pós-0003 (só expectativa documentada).
- Suíte isolada completa das rodadas anteriores (215 testes); aqui foi o
  subconjunto RLS/F1/membros aplicável + os 35 cenários da candidata.
