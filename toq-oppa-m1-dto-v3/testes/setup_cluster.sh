#!/usr/bin/env bash
# Cluster PostgreSQL isolado (socket Unix, sem TCP) para a rodada final
# da candidata 0003. Reproduzível a partir do pacote:
#   PG_BIN=/caminho/para/postgresql-17.12/bin bash testes/setup_cluster.sh
#   PGSOCK=/tmp/toq-0003-final-sock PGPORT=54433 python3 testes/run_tests.py
#   PGSOCK=/tmp/toq-0003-final-sock PGPORT=54433 python3 testes/run_final_tests.py
# Requer psycopg2 (ex.: python3 -m venv .venv && .venv/bin/pip install
# psycopg2-binary). Sem conexão com o Supabase real; dados fictícios.
# Para obter o binário 17.12 (linux-amd64) usado nesta rodada:
#   curl -L -o embedded.jar https://repo1.maven.org/maven2/io/zonky/test/postgres/embedded-postgres-binaries-linux-amd64/17.12.0/embedded-postgres-binaries-linux-amd64-17.12.0.jar
#   unzip embedded.jar && mkdir pgsql && tar -xJf postgres-linux-x86_64.txz -C pgsql
#   PG_BIN=$PWD/pgsql/bin bash testes/setup_cluster.sh
set -euo pipefail

if [ -z "${PG_BIN:-}" ]; then
  for d in /usr/lib/postgresql/17/bin /usr/lib/postgresql/16/bin; do
    if [ -x "$d/initdb" ]; then PG_BIN="$d"; break; fi
  done
fi
PGDATA_DIR="${PGDATA_DIR:-/tmp/pgdata-toq-0003-final}"
PGSOCK_DIR="${PGSOCK_DIR:-/tmp/toq-0003-final-sock}"
PGPORT="${PGPORT:-54433}"
PG_OS_USER="${PG_OS_USER:-postgres}"

for f in "$PG_BIN/initdb" "$PG_BIN/pg_ctl" "$PG_BIN/postgres"; do
  [ -x "$f" ] || { echo "ERRO: binário não encontrado: $f (defina PG_BIN)"; exit 1; }
done
"$PG_BIN/postgres" --version

mkdir -p "$PGSOCK_DIR"
chown "$PG_OS_USER" "$PGSOCK_DIR" 2>/dev/null || true
chmod 2777 "$PGSOCK_DIR" 2>/dev/null || true
if [ ! -d "$PGDATA_DIR/base" ]; then
  mkdir -p "$PGDATA_DIR"
  chown "$PG_OS_USER" "$PGDATA_DIR" 2>/dev/null || true
  chmod 700 "$PGDATA_DIR"
  su -s /bin/bash "$PG_OS_USER" -c \
    "'$PG_BIN/initdb' -D '$PGDATA_DIR' -U postgres --auth=trust -E UTF8" \
    >/tmp/toq-0003-final-initdb.log 2>&1
  echo "initdb ok"
fi
if ! su -s /bin/bash "$PG_OS_USER" -c \
     "'$PG_BIN/pg_ctl' -D '$PGDATA_DIR' status" >/dev/null 2>&1; then
  su -s /bin/bash "$PG_OS_USER" -c \
    "'$PG_BIN/pg_ctl' -D '$PGDATA_DIR' -o \"-k $PGSOCK_DIR -p $PGPORT -c listen_addresses=''\" -l /tmp/toq-0003-final-pg.log start"
fi
echo "cluster pronto: PGSOCK=$PGSOCK_DIR PGPORT=$PGPORT"
