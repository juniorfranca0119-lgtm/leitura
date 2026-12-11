# Evidências de testes — candidata 0003 revisada

## Ambiente

- PostgreSQL **16.16** (Ubuntu 16.16-0ubuntu0.24.04.1) isolado, socket Unix `/tmp/toq-0003-revisao-sock`, porta 54423, `listen_addresses=''` (sem TCP), stubs de `auth`/`storage`/`supabase_realtime`, usuários fictícios.
- O projeto real usa PostgreSQL **17.12**; o binário 17 não está disponível neste ambiente nesta rodada. O SQL usa apenas recursos estáveis 16→17. Revalidar em 17.12 isolado antes de qualquer aplicação (ressalva).
- Supabase real: **nenhum acesso, nenhum teste**.

## Reprodução a partir do pacote (sem caminhos do workspace)

```bash
bash testes/setup_cluster.sh
# requer psycopg2 no python3 usado
PGSOCK=/tmp/toq-0003-revisao-sock PGPORT=54423 python3 testes/run_tests.py
```

O script aplica `testes/fixtures/setup_stubs.sql` + `0001_init.sql` + `0002_security_hardening.sql` (cópias congeladas, hashes abaixo) + `../supabase/migrations/0003_security_last_owner.sql` num banco descartável e sai com código 0 somente se tudo passar.

## Resultado

**53/53 PASS, exit 0** — saída completa em `testes/resultados.txt`.

Cobertura: preview determinístico (created_at/desempate, inelegível sem profile, criador com/sem co-proprietário, somente leitura); transferência e exclusão de conta (criador único, criador com co-proprietário, único não-criador, membro comum, criador sem membership, duas campainhas, idempotência); bloqueio sem elegível (preview, prepare com DETAIL, exclusão direta com rollback, sem parcial entre campainhas); última linha de defesa sem prepare (três cascatas bloqueadas); remoção/rebaixamento sequencial (RLS, direto, UPDATE, exclusão explícita permitida); `owner_id` imutável (authenticated, service_role e authenticated com GUC); autorização das funções (`42501` para anon/authenticated, conta sem campainhas, conta inexistente `P0002`); preparação pendente/cancelamento; rollback; concorrência (dois proprietários saindo 3×, dois prepares simultâneos, transferência × remoção do elegível 3×, transferência × exclusão da campainha 3×, exclusão da campainha × saída 3×); regressão RLS/F1 (não-membro, membro, INSERT sem `.select()` + SELECT separado, criador removido não lê por `owner_id`); reaplicação da candidata; integridade final; permissões das funções de trigger.

Achados durante o desenvolvimento, corrigidos e retestados: (1) GUC + `current_user` não distingue chamador dentro de `SECURITY DEFINER` — substituído por autorização de uso único em tabela `private` vinculada ao txid; (2) dois prepares concorrentes faziam ping-pong de `owner_id` — corrigido com registro de preparação pendente excluindo sucessores.

## App (mocks/build)

`npm ci`/lint/typecheck/build exit 0; `npm test` **74/74** (67 + 7 novos). Detalhes em `RELATORIO_REGRESSAO_M1.md`.

## Hashes conferidos (início e fim)

- `0001_init.sql`: `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`
- `0002_security_hardening.sql`: `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a`
- `0003_security_last_owner.sql` revisada: `867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6`
- Candidata anterior substituída: `a0e48a876ad1bab3b21e069028f728e3b8565e38c0504437d742fbd96bc3b9ef`
