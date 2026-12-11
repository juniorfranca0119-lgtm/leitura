#!/usr/bin/env bash
# Setup do cluster PostgreSQL 17 isolado para a revisão FINAL da 0002.
# Somente socket Unix local, sem TCP e sem conexão com o Supabase real.
#
# Banco principal:
#   toqtest_final = stubs + 0001 -> sondas -> 0002 final (testes)
# Os testes novos (default privileges e atomicidade) criam seus próprios
# bancos descartáveis neste mesmo cluster.
#
# Uso: bash testes/setup_cluster.sh
set -euo pipefail

PG_BIN="${PG_BIN:-/usr/lib/postgresql/17/bin}"
PGDATA_DIR="${PGDATA_DIR:-/tmp/pgdata17-final}"
PGSOCK_DIR="${PGSOCK_DIR:-/tmp/pgsock17-final}"
PGPORT="${PGPORT:-54402}"
DB="${DB:-toqtest_final}"
PG_OS_USER="${PG_OS_USER:-postgres}"
HERE="$(cd "$(dirname "$0")/.." && pwd)"
MIG0001="/home/hatch/workspace/toq-revisao-0001/toq/supabase/migrations/0001_init.sql"
MIG0002_OLD="/home/hatch/workspace/toq-hardening/supabase/migrations/0002_security_hardening.sql"
MIG0002_REV="/home/hatch/workspace/toq-hardening-revisao/supabase/migrations/0002_security_hardening.sql"
MIG0002="$HERE/supabase/migrations/0002_security_hardening.sql"

PSQL="$PG_BIN/psql"
INITDB="$PG_BIN/initdb"
PGCTL="$PG_BIN/pg_ctl"

for f in "$PSQL" "$INITDB" "$PGCTL"; do
  [ -x "$f" ] || { echo "ERRO: binário não encontrado: $f"; exit 1; }
done
for f in "$MIG0001" "$MIG0002_OLD" "$MIG0002_REV" "$MIG0002"; do
  [ -f "$f" ] || { echo "ERRO: migration não encontrada: $f"; exit 1; }
done

echo "== hashes =="
sha256sum "$MIG0001" "$MIG0002_OLD" "$MIG0002_REV" "$MIG0002" | tee "$HERE/testes/hashes_sql.txt"

mkdir -p "$PGSOCK_DIR"
chown "$PG_OS_USER" "$PGSOCK_DIR" 2>/dev/null || true
chmod 2777 "$PGSOCK_DIR" 2>/dev/null || true
if [ ! -d "$PGDATA_DIR" ]; then
  echo "== initdb (como $PG_OS_USER) =="
  mkdir -p "$PGDATA_DIR"
  chown "$PG_OS_USER" "$PGDATA_DIR"
  chmod 700 "$PGDATA_DIR"
  su -s /bin/bash "$PG_OS_USER" -c "LD_LIBRARY_PATH=${LD_LIBRARY_PATH:-} $INITDB -D '$PGDATA_DIR' -U postgres --auth=trust -E UTF8" \
    >/tmp/pg17_final_initdb.log 2>&1
  echo "initdb ok"
fi

if ! su -s /bin/bash "$PG_OS_USER" -c "LD_LIBRARY_PATH=${LD_LIBRARY_PATH:-} $PGCTL -D '$PGDATA_DIR' status" >/dev/null 2>&1; then
  echo "== start cluster (socket $PGSOCK_DIR, porta $PGPORT, sem TCP) =="
  su -s /bin/bash "$PG_OS_USER" -c "LD_LIBRARY_PATH=${LD_LIBRARY_PATH:-} $PGCTL -D '$PGDATA_DIR' -o \"-k $PGSOCK_DIR -p $PGPORT -c listen_addresses=''\" -l /tmp/pg17_final.log start"
fi

echo "== versão do servidor =="
"$PSQL" -h "$PGSOCK_DIR" -p "$PGPORT" -U postgres -d postgres -t -A \
  -c "SELECT version();" | tee "$HERE/testes/postgres_version.txt"

psql_db() {
  local db="$1"; shift
  "$PSQL" -h "$PGSOCK_DIR" -p "$PGPORT" -U postgres -d "$db" \
    -v ON_ERROR_STOP=1 -q "$@"
}

recreate_db() {
  local db="$1"
  "$PSQL" -h "$PGSOCK_DIR" -p "$PGPORT" -U postgres -d postgres -q \
    -c "DROP DATABASE IF EXISTS $db WITH (FORCE);"
  "$PSQL" -h "$PGSOCK_DIR" -p "$PGPORT" -U postgres -d postgres -q \
    -c "CREATE DATABASE $db;"
}

echo "== banco principal: stubs + 0001 =="
recreate_db "$DB"
psql_db "$DB" -f "$HERE/testes/setup_stubs.sql"
psql_db "$DB" -f "$MIG0001"
psql_db "$DB" -f "$HERE/testes/capture_privileges.sql" \
  > "$HERE/testes/privileges_before.txt"
psql_db "$DB" -f "$HERE/testes/capture_policies.sql" \
  > "$HERE/testes/policies_before.txt"
psql_db "$DB" -f "$HERE/testes/capture_references.sql" \
  > "$HERE/testes/references_before.txt"

echo "== sondas pré-0002 final (USAGE/chamadas diretas) =="
PSQL_BIN="$PSQL" PGSOCK="$PGSOCK_DIR" PGPORT="$PGPORT" PGDATABASE="$DB" \
  python3 "$HERE/testes/probe_rpc_mechanisms.py" \
  | tee "$HERE/testes/probe_rpc_stdout.txt"

echo "== aplica 0002 final (arquivo entregue, sem wrapper) =="
psql_db "$DB" -f "$MIG0002"
psql_db "$DB" -f "$HERE/testes/capture_privileges.sql" \
  > "$HERE/testes/privileges_after.txt"
psql_db "$DB" -f "$HERE/testes/capture_policies.sql" \
  > "$HERE/testes/policies_after.txt"
psql_db "$DB" -f "$HERE/testes/capture_references.sql" \
  > "$HERE/testes/references_after.txt"

echo "== diffs normalizados (remove qualificação private.*) =="
sed 's/private\.//g' "$HERE/testes/policies_after.txt" \
  > "$HERE/testes/policies_after_normalized.txt"
if diff "$HERE/testes/policies_before.txt" \
        "$HERE/testes/policies_after_normalized.txt" \
        > "$HERE/testes/policies_normalized_diff.txt"; then
  echo "políticas semanticamente idênticas (só mudou a qualificação)"
else
  echo "ATENÇÃO: políticas diferem além da qualificação — ver diff"
fi

sed 's/private\.//g' "$HERE/testes/references_after.txt" \
  > "$HERE/testes/references_after_normalized.txt"
if diff "$HERE/testes/references_before.txt" \
        "$HERE/testes/references_after_normalized.txt" \
        > "$HERE/testes/references_normalized_diff.txt"; then
  echo "referências (políticas/triggers/DEFAULT) idênticas após normalizar"
else
  echo "ATENÇÃO: referências diferem além da qualificação — ver diff"
fi

echo "== diff 0002 revisada -> 0002 final =="
diff -u "$MIG0002_REV" "$MIG0002" > "$HERE/testes/diff_0002_revisada_final.txt" || true
wc -l "$HERE/testes/diff_0002_revisada_final.txt"

echo "== setup concluído =="
echo "PSQL_BIN=$PSQL PGSOCK=$PGSOCK_DIR PGPORT=$PGPORT PGDATABASE=$DB python3 $HERE/testes/run_tests.py"
