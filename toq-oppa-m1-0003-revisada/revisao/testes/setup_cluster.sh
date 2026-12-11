#!/usr/bin/env bash
# Cluster PostgreSQL isolado (socket Unix, sem TCP) para os testes da
# candidata 0003 revisada. Reproduzível a partir do pacote:
#   bash testes/setup_cluster.sh
#   PGSOCK=/tmp/toq-0003-revisao-sock PGPORT=54423 python3 testes/run_tests.py
# Variáveis: PG_BIN (diretório bin do PostgreSQL), PGDATA_DIR, PGSOCK_DIR,
# PGPORT, PG_OS_USER. Sem conexão com o Supabase real.
set -euo pipefail

if [ -z "${PG_BIN:-}" ]; then
  for d in /usr/lib/postgresql/17/bin /usr/lib/postgresql/16/bin \
           /tmp/pg16deb/usr/lib/postgresql/16/bin; do
    if [ -x "$d/initdb" ]; then PG_BIN="$d"; break; fi
  done
fi
PGDATA_DIR="${PGDATA_DIR:-/tmp/pgdata-toq-0003-revisao}"
PGSOCK_DIR="${PGSOCK_DIR:-/tmp/toq-0003-revisao-sock}"
PGPORT="${PGPORT:-54423}"
PG_OS_USER="${PG_OS_USER:-postgres}"
export LD_LIBRARY_PATH="${LD_LIBRARY_PATH:-}"

for f in "$PG_BIN/psql" "$PG_BIN/initdb" "$PG_BIN/pg_ctl" "$PG_BIN/postgres"; do
  [ -x "$f" ] || { echo "ERRO: binário não encontrado: $f (defina PG_BIN)"; exit 1; }
done
"$PG_BIN/postgres" --version

mkdir -p "$PGSOCK_DIR"
chown "$PG_OS_USER" "$PGSOCK_DIR" 2>/dev/null || true
chmod 2777 "$PGSOCK_DIR" 2>/dev/null || true
if [ ! -d "$PGDATA_DIR" ]; then
  mkdir -p "$PGDATA_DIR"
  chown "$PG_OS_USER" "$PGDATA_DIR" 2>/dev/null || true
  chmod 700 "$PGDATA_DIR"
  su -s /bin/bash "$PG_OS_USER" -c \
    "LD_LIBRARY_PATH='$LD_LIBRARY_PATH' '$PG_BIN/initdb' -D '$PGDATA_DIR' -U postgres --auth=trust -E UTF8" \
    >/tmp/toq-0003-revisao-initdb.log 2>&1
  echo "initdb ok"
fi
if ! su -s /bin/bash "$PG_OS_USER" -c \
     "LD_LIBRARY_PATH='$LD_LIBRARY_PATH' '$PG_BIN/pg_ctl' -D '$PGDATA_DIR' status" >/dev/null 2>&1; then
  su -s /bin/bash "$PG_OS_USER" -c \
    "LD_LIBRARY_PATH='$LD_LIBRARY_PATH' '$PG_BIN/pg_ctl' -D '$PGDATA_DIR' -o \"-k $PGSOCK_DIR -p $PGPORT -c listen_addresses=''\" -l /tmp/toq-0003-revisao-pg.log start"
fi
"$PG_BIN/psql" -h "$PGSOCK_DIR" -p "$PGPORT" -U postgres -d postgres -t -A \
  -c "SELECT version();"
echo "cluster pronto: PGSOCK=$PGSOCK_DIR PGPORT=$PGPORT"
