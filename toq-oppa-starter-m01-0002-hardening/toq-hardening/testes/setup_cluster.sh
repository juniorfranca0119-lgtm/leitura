#!/usr/bin/env bash
# Setup do cluster PostgreSQL 17 isolado para os testes da migration 0002.
# Somente socket Unix local (/tmp/pgsock17, porta 54400), sem TCP,
# sem conexão com o Supabase real. Uso:
#   bash testes/setup_cluster.sh
# Variáveis: PG_BIN (padrão /usr/lib/postgresql/17/bin), PGDATA_DIR,
# PGSOCK_DIR, PGPORT, DB.
set -euo pipefail

PG_BIN="${PG_BIN:-/usr/lib/postgresql/17/bin}"
PGDATA_DIR="${PGDATA_DIR:-/tmp/pgdata17}"
PGSOCK_DIR="${PGSOCK_DIR:-/tmp/pgsock17}"
PGPORT="${PGPORT:-54400}"
DB="${DB:-toqtest}"
HERE="$(cd "$(dirname "$0")/.." && pwd)"
MIG0001="/home/hatch/workspace/toq-revisao-0001/toq/supabase/migrations/0001_init.sql"
MIG0002="$HERE/supabase/migrations/0002_security_hardening.sql"

PSQL="$PG_BIN/psql"
INITDB="$PG_BIN/initdb"
PGCTL="$PG_BIN/pg_ctl"

[ -x "$PSQL" ] || { echo "ERRO: psql não encontrado em $PG_BIN"; exit 1; }
[ -f "$MIG0001" ] || { echo "ERRO: 0001 não encontrada: $MIG0001"; exit 1; }
[ -f "$MIG0002" ] || { echo "ERRO: 0002 não encontrada: $MIG0002"; exit 1; }

echo "== hash da 0001 (deve ser ef4a92f4...) =="
sha256sum "$MIG0001"
echo "== hash da 0002 =="
sha256sum "$MIG0002"

mkdir -p "$PGSOCK_DIR"
# PostgreSQL não roda como root: initdb/pg_ctl devem rodar como o usuário
# `postgres` (criado pelo pacote apt). O diretório de dados e o socket
# pertencem a esse usuário; os comandos psql (cliente) rodam como root.
chown postgres:postgres "$PGSOCK_DIR" 2>/dev/null || true
chmod 2777 "$PGSOCK_DIR" 2>/dev/null || true
if [ ! -d "$PGDATA_DIR" ]; then
  echo "== initdb (como postgres) =="
  mkdir -p "$PGDATA_DIR"
  chown postgres:postgres "$PGDATA_DIR"
  chmod 700 "$PGDATA_DIR"
  su postgres -c "$INITDB -D '$PGDATA_DIR' -U postgres --auth=trust -E UTF8" >/tmp/pg17_initdb.log 2>&1
  echo "initdb ok"
fi

if ! su postgres -c "$PGCTL -D '$PGDATA_DIR' status" >/dev/null 2>&1; then
  echo "== start cluster (socket $PGSOCK_DIR, porta $PGPORT, sem TCP) =="
  su postgres -c "$PGCTL -D '$PGDATA_DIR' -o \"-k $PGSOCK_DIR -p $PGPORT -c listen_addresses=''\" -l /tmp/pg17.log start"
fi

echo "== versão do servidor =="
"$PSQL" -h "$PGSOCK_DIR" -p "$PGPORT" -U postgres -d postgres -t -A -c "SELECT version();"

echo "== (re)cria banco $DB (limpo, idempotente) =="
"$PSQL" -h "$PGSOCK_DIR" -p "$PGPORT" -U postgres -d postgres -c "DROP DATABASE IF EXISTS $DB;"
"$PSQL" -h "$PGSOCK_DIR" -p "$PGPORT" -U postgres -d postgres -c "CREATE DATABASE $DB;"

PSQLDB="$PSQL -h $PGSOCK_DIR -p $PGPORT -U postgres -d $DB -v ON_ERROR_STOP=1 -q"

echo "== stubs =="
$PSQLDB -f "$HERE/testes/setup_stubs.sql"

echo "== aplica 0001 (rev. 2) =="
$PSQLDB -f "$MIG0001"

echo "== captura privilégios ANTES da 0002 =="
$PSQLDB -f "$HERE/testes/capture_privileges.sql" > "$HERE/testes/privileges_before.txt"
echo "== captura políticas ANTES da 0002 =="
$PSQLDB -f "$HERE/testes/capture_policies.sql" > "$HERE/testes/policies_before.txt"

echo "== aplica 0002 (hardening) =="
$PSQLDB -f "$MIG0002"

echo "== captura privilégios DEPOIS da 0002 =="
$PSQLDB -f "$HERE/testes/capture_privileges.sql" > "$HERE/testes/privileges_after.txt"
echo "== captura políticas DEPOIS da 0002 =="
$PSQLDB -f "$HERE/testes/capture_policies.sql" > "$HERE/testes/policies_after.txt"

echo "== diff de políticas (antes x depois — deve ser vazio) =="
if diff "$HERE/testes/policies_before.txt" "$HERE/testes/policies_after.txt" > "$HERE/testes/policies_diff.txt"; then
  echo "políticas idênticas antes/depois da 0002"
else
  echo "ATENÇÃO: políticas mudaram — ver testes/policies_diff.txt"
fi

echo "== setup concluído. Para rodar os testes: =="
echo "   PSQL_BIN=$PSQL PGSOCK=$PGSOCK_DIR PGPORT=$PGPORT python3 $HERE/testes/run_tests.py"
