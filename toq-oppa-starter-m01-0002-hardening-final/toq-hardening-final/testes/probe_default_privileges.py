#!/usr/bin/env python3
"""Sonda de mecânica de default privileges (ponto 2 da revisão final).

Bancos descartáveis no cluster isolado. Verifica empiricamente:
  D1 baseline: função nova de `postgres` nasce com EXECUTE p/ PUBLIC;
  D2 revoke apenas por schema (IN SCHEMA) NÃO remove o default global
     de PUBLIC (defaults por schema só adicionam);
  D3 revoke global remove PUBLIC em todos os schemas;
  D4 revoke global + grant por schema em `extensions` restaura PUBLIC
     só em `extensions` (public continua fechado);
  D5 defaults de `postgres` não afetam funções criadas por outro papel;
  D6 instalar extensão real (pg_trgm) como `postgres` após o revoke
     global: funções da extensão nascem sem EXECUTE p/ PUBLIC;
  D7 com o restore por schema em `extensions`, a mesma instalação
     nasce com EXECUTE p/ PUBLIC (uso normal da extensão preservado).

Uso: PSQL_BIN=... PGSOCK=... PGPORT=... python3 probe_default_privileges.py
Evidência em probe_default_privileges_results.txt (mesmo diretório).
"""
import os
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
PSQL_BIN = os.environ.get("PSQL_BIN", "/usr/lib/postgresql/17/bin/psql")
SOCK = os.environ.get("PGSOCK", "/tmp/pgsock17-final")
PORT = os.environ.get("PGPORT", "54402")

results = []


def psql(db, sql, role=None):
    args = [PSQL_BIN, "-h", SOCK, "-p", PORT, "-U", "postgres",
            "-d", db, "-v", "ON_ERROR_STOP=1", "-t", "-A"]
    if role:
        args += ["-c", f"SET ROLE {role}"]
    args += ["-c", sql]
    p = subprocess.run(args, capture_output=True, text=True, timeout=60)
    out = "\n".join(ln for ln in p.stdout.splitlines()
                    if ln.strip() not in ("SET", ""))
    return p.returncode, out.strip(), p.stderr.strip()


def check(tid, desc, ok, evidence):
    results.append((tid, desc, ok, evidence))
    print(f"[{'PASS' if ok else 'FAIL'}] {tid} {desc} :: {evidence}")


def fresh_db(name):
    psql("postgres", f"DROP DATABASE IF EXISTS {name} WITH (FORCE);")
    rc, out, err = psql("postgres", f"CREATE DATABASE {name};")
    assert rc == 0, err
    # papéis da API (globais ao cluster; criar se faltarem)
    psql(name, """
      DO $$ BEGIN
        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='anon') THEN
          CREATE ROLE anon NOLOGIN; END IF;
        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='authenticated') THEN
          CREATE ROLE authenticated NOLOGIN; END IF;
        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='service_role') THEN
          CREATE ROLE service_role NOLOGIN BYPASSRLS; END IF;
        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='outro_admin') THEN
          CREATE ROLE outro_admin NOLOGIN; END IF;
      END $$;
    """)
    return name


def public_execute(db, fn):
    rc, out, err = psql(db, f"SELECT has_function_privilege('public', '{fn}', 'EXECUTE');")
    return rc == 0 and out.lower() == "t", f"valor={out!r} err={err[:100]!r}"


def role_execute(db, role, fn):
    rc, out, err = psql(db, f"SELECT has_function_privilege('{role}', '{fn}', 'EXECUTE');")
    return rc == 0 and out.lower() == "t", f"valor={out!r} err={err[:100]!r}"


# --- D1/D2: baseline e revoke só por schema -------------------------------
db = fresh_db("toqtest_defpriv_a")
psql(db, "CREATE SCHEMA s1; CREATE SCHEMA extensions;")
psql(db, "CREATE FUNCTION public.f_base() RETURNS int LANGUAGE sql AS $$ SELECT 1 $$;")
ok, ev = public_execute(db, "public.f_base()")
check("D1", "baseline: função nova de postgres nasce com EXECUTE p/ PUBLIC", ok, ev)

psql(db, "ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA s1 "
         "REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;")
psql(db, "CREATE FUNCTION s1.f_perschema() RETURNS int LANGUAGE sql AS $$ SELECT 1 $$;")
ok, ev = public_execute(db, "s1.f_perschema()")
check("D2", "revoke só IN SCHEMA não remove o default global de PUBLIC "
            "(função continua executável por PUBLIC)", ok, ev)

# --- D3/D4: revoke global e restore por schema em extensions --------------
db = fresh_db("toqtest_defpriv_b")
psql(db, "CREATE SCHEMA extensions; CREATE SCHEMA private; CREATE SCHEMA auth;")
psql(db, "ALTER DEFAULT PRIVILEGES FOR ROLE postgres "
         "REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;")
for schema in ("public", "private", "auth", "extensions"):
    psql(db, f"CREATE FUNCTION {schema}.f_global() RETURNS int "
             "LANGUAGE sql AS $$ SELECT 1 $$;")
    ok, ev = public_execute(db, f"{schema}.f_global()")
    check(f"D3-{schema}", f"revoke global: função nova em {schema} sem EXECUTE p/ PUBLIC",
          not ok, ev)

psql(db, "ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA extensions "
         "GRANT EXECUTE ON FUNCTIONS TO PUBLIC;")
psql(db, "CREATE FUNCTION extensions.f_restored() RETURNS int "
         "LANGUAGE sql AS $$ SELECT 1 $$;")
psql(db, "CREATE FUNCTION public.f_still_closed() RETURNS int "
         "LANGUAGE sql AS $$ SELECT 1 $$;")
ok, ev = public_execute(db, "extensions.f_restored()")
check("D4-extensions", "grant por schema restaura PUBLIC só em extensions", ok, ev)
ok, ev = public_execute(db, "public.f_still_closed()")
check("D4-public", "public continua fechado após restore em extensions", not ok, ev)

# --- D5: outro papel criador não é coberto --------------------------------
psql(db, "GRANT CREATE ON SCHEMA public TO outro_admin;")
rc, out, err = psql(db, "CREATE FUNCTION public.f_outro() RETURNS int "
                        "LANGUAGE sql AS $$ SELECT 1 $$;", role="outro_admin")
ok, ev = public_execute(db, "public.f_outro()")
check("D5", "função criada por outro papel mantém EXECUTE p/ PUBLIC "
            "(defaults de postgres não cobrem)", rc == 0 and ok,
      f"cria rc={rc} {ev}")

# --- D6: extensão real após revoke global (sem restore) --------------------
db = fresh_db("toqtest_defpriv_c")
psql(db, "CREATE SCHEMA extensions;")
psql(db, "ALTER DEFAULT PRIVILEGES FOR ROLE postgres "
         "REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;")
rc, out, err = psql(db, "CREATE EXTENSION pg_trgm WITH SCHEMA extensions;")
check("D6-instala", "pg_trgm instala como postgres após revoke global",
      rc == 0, f"rc={rc} err={err[:120]!r}")
ok, ev = public_execute(db, "extensions.similarity(text,text)")
check("D6-public", "similarity() da extensão nasce SEM EXECUTE p/ PUBLIC",
      not ok, ev)
ok, ev = role_execute(db, "authenticated", "extensions.similarity(text,text)")
check("D6-authenticated", "authenticated NÃO executa similarity() sem grant explícito",
      not ok, ev)

# --- D7: extensão real com restore por schema em extensions ----------------
db = fresh_db("toqtest_defpriv_d")
psql(db, "CREATE SCHEMA extensions;")
psql(db, "ALTER DEFAULT PRIVILEGES FOR ROLE postgres "
         "REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;")
psql(db, "ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA extensions "
         "GRANT EXECUTE ON FUNCTIONS TO PUBLIC;")
rc, out, err = psql(db, "CREATE EXTENSION pg_trgm WITH SCHEMA extensions;")
check("D7-instala", "pg_trgm instala como postgres com restore em extensions",
      rc == 0, f"rc={rc} err={err[:120]!r}")
ok, ev = public_execute(db, "extensions.similarity(text,text)")
check("D7-public", "similarity() nasce COM EXECUTE p/ PUBLIC (uso normal preservado)",
      ok, ev)
psql(db, "CREATE FUNCTION public.f_pos_ext() RETURNS int LANGUAGE sql AS $$ SELECT 1 $$;")
ok, ev = public_execute(db, "public.f_pos_ext()")
check("D7-public-fechado", "função nova em public continua sem EXECUTE p/ PUBLIC",
      not ok, ev)

print()
n_pass = sum(1 for _, _, ok, _ in results if ok)
print(f"== SONDA DEFAULT PRIVILEGES: {n_pass}/{len(results)} PASSARAM ==")
with open(os.path.join(HERE, "probe_default_privileges_results.txt"), "w",
          encoding="utf-8") as f:
    for tid, desc, ok, ev in results:
        f.write(f"[{'PASS' if ok else 'FAIL'}] {tid} {desc} :: {ev}\n")
    f.write(f"\nTOTAL: {n_pass}/{len(results)}\n")
sys.exit(0 if n_pass == len(results) else 1)
