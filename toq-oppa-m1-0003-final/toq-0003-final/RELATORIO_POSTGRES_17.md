# PostgreSQL 17.12 isolado — rodada final da candidata 0003

Projeto: TOQ by OPPA — M1 (NÃO aprovada) · Candidata 0003 (NÃO aprovada, NÃO aplicada)
Commit-base obrigatório: `70902828f4b170969e949eea631413ab6566f39f` (leitura, `toq-oppa-m1-0003-revisada/`)
Código local conferido idêntico à base (src/ e migrations, diff vazio); commit local do app `47dd7e79`, sem alterações nesta rodada, sem push.
Hashes: 0001 `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e` · 0002 `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a` · 0003 candidata `867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6` (inalterada nesta rodada).
Supabase real: nenhum acesso, nenhum DDL, nenhuma operação real.

## Resultado: VALIDADO
A suíte completa rodou em **PostgreSQL 17.12 real, isolado e descartável** — não foi simulação nem a versão 16.16 das rodadas anteriores.

- Binário: `postgres (PostgreSQL) 17.12`, obtido do artefato público zonky `embedded-postgres-binaries-linux-amd64:17.12.0` (Maven Central), extraído localmente. O ambiente não tinha pacote `postgresql-17` do Ubuntu (só 16.16) e o `pgserver` traz 16.2; por isso a fonte foi o binário embutido 17.12.0.
- Servidor reportado nos testes: `PostgreSQL 17.12 on x86_64-pc-linux-gnu, compiled by gcc (Ubuntu 7.5.0-3ubuntu1~18.04) 7.5.0, 64-bit`.
- Cluster: socket Unix local, `listen_addresses=''` (sem TCP), dados fictícios, stubs de auth/storage/realtime (`testes/fixtures/setup_stubs.sql`, desvios documentados no arquivo).
- Instalação reproduzida: stubs → 0001 congelada → 0002 congelada → candidata 0003, hashes conferidos antes e depois (acima).
- Comandos (reproduzíveis do pacote):
  ```
  PG_BIN=/caminho/postgresql-17.12/bin bash testes/setup_cluster.sh
  PGSOCK=/tmp/toq-0003-final-sock PGPORT=54433 python3 testes/run_tests.py        # exit 0
  PGSOCK=/tmp/toq-0003-final-sock PGPORT=54433 python3 testes/run_final_tests.py  # exit 0
  ```
  Requer `psycopg2` (venv: `pip install psycopg2-binary`).
- Resultados em 17.12: suíte existente **53/53 PASS** (`testes/resultados_pg17.txt`), suíte final **43/43 PASS** (`testes/resultados_final_pg17.txt`), ambos exit 0. Triggers, SECURITY DEFINER, permissões, RLS, RPCs e transações exercitados nas duas suítes.
- Ressalva: binário embutido zonky não é a build do Supabase (extensões/papéis reais diferem; stubs modelam o necessário). Compatibilidade de versão do servidor está validada; validação no Supabase real continua **BLOQUEADO POR AUTORIZAÇÃO**.
