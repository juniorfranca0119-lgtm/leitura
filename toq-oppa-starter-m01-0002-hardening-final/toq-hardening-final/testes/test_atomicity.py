#!/usr/bin/env python3
"""Testes de atomicidade da 0002 final (ponto 3 da revisão final).

Bancos descartáveis no cluster isolado, sempre a partir de
stubs + 0001 (estado pós-0001). Cenários:
  A0 inventário estático: nenhuma instrução fora de transação no arquivo
     e nenhum BEGIN/COMMIT no arquivo;
  A1 método CLI (transação única: BEGIN; arquivo; insert histórico;
     COMMIT;) com sucesso: migration e histórico presentes;
  A2 método CLI com falha no insert do histórico (PK duplicada):
     rollback integral — nem migration nem estado parcial;
  A3 falha injetada no meio do arquivo dentro de transação única
     (psql -1): rollback integral, estado = pós-0001;
  A4 mesma falha SEM transação (autocommit instrução a instrução):
     estado parcial persiste (demonstra o método errado);
  A5 COMMIT interno no arquivo quebraria a atomicidade com o
     histórico (modelo reduzido): mudanças persistem apesar de falha
     posterior no registro;
  A6 arquivo íntegro em transação única sem histórico (modelo SQL
     Editor com wrapper manual BEGIN/COMMIT numa execução): sucesso.

Uso: PGSOCK=... PGPORT=... python3 test_atomicity.py
Evidência em test_atomicity_results.txt (mesmo diretório).
"""
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
PSQL_BIN = os.environ.get("PSQL_BIN", "/usr/lib/postgresql/17/bin/psql")
SOCK = os.environ.get("PGSOCK", "/tmp/pgsock17-final")
PORT = os.environ.get("PGPORT", "54402")
MIG0001 = "/home/hatch/workspace/toq-revisao-0001/toq/supabase/migrations/0001_init.sql"
MIG0002 = os.path.join(ROOT, "supabase/migrations/0002_security_hardening.sql")
STUBS = os.path.join(HERE, "setup_stubs.sql")

results = []


def psql(db, sql=None, file=None, single_tx=False, on_error_stop=True):
    args = [PSQL_BIN, "-h", SOCK, "-p", PORT, "-U", "postgres", "-d", db,
            "-t", "-A"]
    if on_error_stop:
        args += ["-v", "ON_ERROR_STOP=1"]
    if single_tx:
        args += ["-1"]
    if file:
        args += ["-f", file]
    if sql:
        args += ["-c", sql]
    p = subprocess.run(args, capture_output=True, text=True, timeout=120)
    return p.returncode, p.stdout.strip(), p.stderr.strip()


def check(tid, desc, ok, evidence):
    results.append((tid, desc, ok, evidence))
    print(f"[{'PASS' if ok else 'FAIL'}] {tid} {desc} :: {evidence}")


def fresh_post0001(name):
    psql("postgres", sql=f"DROP DATABASE IF EXISTS {name} WITH (FORCE);")
    rc, _, err = psql("postgres", sql=f"CREATE DATABASE {name};")
    assert rc == 0, err
    for f in (STUBS, MIG0001):
        rc, _, err = psql(name, file=f)
        assert rc == 0, (f, err)
    psql(name, sql="""
      CREATE SCHEMA IF NOT EXISTS supabase_migrations;
      CREATE TABLE IF NOT EXISTS supabase_migrations.schema_migrations (
        version text PRIMARY KEY, statements text[], name text);
      INSERT INTO supabase_migrations.schema_migrations VALUES ('0001','{}','init');
    """)
    return name


def scalar(db, sql):
    rc, out, err = psql(db, sql=sql)
    return out if rc == 0 else f"ERR:{err[:80]}"


def state(db):
    """Fotografia mínima do estado de endurecimento."""
    return {
        "private_schema": scalar(db, "SELECT count(*) FROM pg_namespace WHERE nspname='private';"),
        "helper_public": scalar(db, "SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='public' AND p.proname='is_doorbell_member';"),
        "helper_private": scalar(db, "SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='private' AND p.proname='is_doorbell_member';"),
        "hist_0002": scalar(db, "SELECT count(*) FROM supabase_migrations.schema_migrations WHERE version='0002';"),
    }


final_sql = open(MIG0002, encoding="utf-8").read()

# --- A0: inventário estático ------------------------------------------------
body = re.sub(r"--[^\n]*", "", final_sql)  # remove comentários de linha
body = re.sub(r"\$\$.*?\$\$", "$$ $$", body, flags=re.DOTALL)  # corpos de função
forbidden = {
    "CREATE INDEX CONCURRENTLY": r"create\s+(unique\s+)?index\s+concurrently",
    "REINDEX CONCURRENTLY": r"reindex\s+concurrently",
    "ALTER TYPE ADD VALUE": r"alter\s+type\s+\S+\s+add\s+value",
    "VACUUM": r"\bvacuum\b",
    "CLUSTER": r"^\s*cluster\b",
    "DISCARD": r"\bdiscard\b",
    "BEGIN/COMMIT no arquivo": r"^\s*(begin|commit|rollback|end)\s*;",
}
found = [name for name, pat in forbidden.items()
         if re.search(pat, body, re.IGNORECASE | re.MULTILINE)]
check("A0", "nenhuma instrução fora de transação e nenhum BEGIN/COMMIT no arquivo",
      not found, f"encontradas={found}")

# --- A1: método CLI, sucesso -------------------------------------------------
db = fresh_post0001("toqtest_atomic_a1")
wrapped = os.path.join(HERE, "_atomic_a1.sql")
with open(wrapped, "w", encoding="utf-8") as f:
    f.write("BEGIN;\n" + final_sql +
            "\nINSERT INTO supabase_migrations.schema_migrations "
            "VALUES ('0002','{}','security_hardening');\nCOMMIT;\n")
rc, out, err = psql(db, file=wrapped)
st = state(db)
check("A1", "CLI (tx única arquivo+histórico): sucesso integral",
      rc == 0 and st == {"private_schema": "1", "helper_public": "0",
                         "helper_private": "1", "hist_0002": "1"},
      f"rc={rc} estado={st} err={err[:100]!r}")

# --- A2: método CLI, falha no histórico => rollback integral ----------------
db = fresh_post0001("toqtest_atomic_a2")
psql(db, sql="INSERT INTO supabase_migrations.schema_migrations "
             "VALUES ('0002','{}','security_hardening');")  # pré-existente: força PK duplicada
rc, out, err = psql(db, file=wrapped)
st = state(db)
check("A2", "CLI com falha no insert do histórico: rollback integral da migration",
      rc != 0 and st["private_schema"] == "0" and st["helper_public"] == "1"
      and st["helper_private"] == "0",
      f"rc={rc} estado={st} err={err[:100]!r}")

# --- A3: falha no meio do arquivo, transação única (psql -1) ----------------
sabotaged = final_sql.replace(
    "-- 5. Helpers de RLS em `private`",
    "SELECT 1/0; -- FALHA INJETADA (teste)\n-- 5. Helpers de RLS em `private`", 1)
assert "FALHA INJETADA" in sabotaged
sab_path = os.path.join(HERE, "_atomic_sabotaged.sql")
with open(sab_path, "w", encoding="utf-8") as f:
    f.write(sabotaged)

db = fresh_post0001("toqtest_atomic_a3")
rc, out, err = psql(db, file=sab_path, single_tx=True)
st = state(db)
check("A3", "falha no meio + transação única: nada aplicado (estado pós-0001)",
      rc != 0 and st == {"private_schema": "0", "helper_public": "1",
                         "helper_private": "0", "hist_0002": "0"},
      f"rc={rc} estado={st} err={err[:100]!r}")

# --- A4: mesma falha em autocommit => estado parcial -------------------------
db = fresh_post0001("toqtest_atomic_a4")
rc, out, err = psql(db, file=sab_path)  # sem -1: autocommit por instrução
st = state(db)
check("A4", "falha no meio SEM transação: estado parcial persiste (método errado)",
      rc != 0 and st["private_schema"] == "1",
      f"rc={rc} estado={st} err={err[:100]!r}")

# --- A5: COMMIT interno quebra atomicidade com o histórico (modelo) ----------
db = fresh_post0001("toqtest_atomic_a5")
psql(db, sql="INSERT INTO supabase_migrations.schema_migrations "
             "VALUES ('0002','{}','security_hardening');")
model = os.path.join(HERE, "_atomic_inner_commit.sql")
with open(model, "w", encoding="utf-8") as f:
    f.write("BEGIN;\n" + final_sql + "\nCOMMIT; -- COMMIT interno (hipotético)\n"
            "INSERT INTO supabase_migrations.schema_migrations "
            "VALUES ('0002','{}','security_hardening');\nCOMMIT;\n")
rc, out, err = psql(db, file=model)
st = state(db)
check("A5", "COMMIT interno: migration persiste apesar de falha posterior no histórico",
      rc != 0 and st["private_schema"] == "1" and st["helper_private"] == "1",
      f"rc={rc} estado={st} err={err[:100]!r}")

# --- A6: SQL Editor com wrapper manual numa única execução -------------------
db = fresh_post0001("toqtest_atomic_a6")
rc, out, err = psql(db, file=wrapped)  # mesmo wrapper de A1, sem CLI
st = state(db)
check("A6", "wrapper manual BEGIN/arquivo/histórico/COMMIT numa execução: sucesso integral",
      rc == 0 and st["private_schema"] == "1" and st["hist_0002"] == "1",
      f"rc={rc} estado={st} err={err[:100]!r}")

for tmp in (wrapped, sab_path, model):
    try:
        os.remove(tmp)
    except OSError:
        pass

print()
n_pass = sum(1 for _, _, ok, _ in results if ok)
print(f"== ATOMICIDADE: {n_pass}/{len(results)} PASSARAM ==")
with open(os.path.join(HERE, "test_atomicity_results.txt"), "w",
          encoding="utf-8") as f:
    for tid, desc, ok, ev in results:
        f.write(f"[{'PASS' if ok else 'FAIL'}] {tid} {desc} :: {ev}\n")
    f.write(f"\nTOTAL: {n_pass}/{len(results)}\n")
sys.exit(0 if n_pass == len(results) else 1)
