#!/usr/bin/env python3
"""Defaults de funções futuras no estado final (pós-0002 final).

Roda no banco principal toqtest_final já com a 0002 final aplicada.
Cria funções-sonda futuras como `postgres` em public/private/auth/
storage/extensions e verifica EXECUTE efetivo; remove as sondas ao fim.
Também verifica a defesa em profundidade do ponto 1 no nível SQL:
mesmo simulando USAGE concedido a authenticated em `private`
(hipótese de exposição futura), registra o que passaria a ser
chamável — e revoga em seguida, restaurando o estado final.

Uso: PGSOCK=... PGPORT=... PGDATABASE=toqtest_final python3 test_defaults_final.py
Evidência em test_defaults_final_results.txt (mesmo diretório).
"""
import os
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
PSQL_BIN = os.environ.get("PSQL_BIN", "/usr/lib/postgresql/17/bin/psql")
SOCK = os.environ.get("PGSOCK", "/tmp/pgsock17-final")
PORT = os.environ.get("PGPORT", "54402")
DB = os.environ.get("PGDATABASE", "toqtest_final")

results = []


def psql(sql, role=None):
    args = [PSQL_BIN, "-h", SOCK, "-p", PORT, "-U", "postgres", "-d", DB,
            "-v", "ON_ERROR_STOP=1", "-t", "-A"]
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


def execute_of(role, fn):
    rc, out, err = psql(
        f"SELECT has_function_privilege('{role}', '{fn}', 'EXECUTE');")
    return rc == 0 and out.lower() == "t", f"valor={out!r} err={err[:80]!r}"


# schemas auth/storage existem via stubs; extensions/private via migration
expect = {
    # schema: EXECUTE p/ PUBLIC esperado em função futura de postgres
    "public": False,     # exposto: fechado
    "private": False,    # interno: fechado
    "auth": False,       # plataforma: fechado (fail-closed)
    "storage": False,    # plataforma: fechado (fail-closed)
    "extensions": True,  # restore restrito (biblioteca de extensões)
}
for schema, want_public in expect.items():
    fn = f"{schema}.toq_probe_future_final()"
    psql(f"DROP FUNCTION IF EXISTS {fn};")
    rc, out, err = psql(
        f"CREATE FUNCTION {fn} RETURNS int LANGUAGE sql AS $$ SELECT 1 $$;")
    ok, ev = execute_of("public", fn)
    check(f"FDEF-{schema}",
          f"função futura de postgres em {schema}: EXECUTE p/ PUBLIC = {want_public}",
          rc == 0 and ok == want_public, f"cria rc={rc} {ev}")
    for role in ("anon", "authenticated", "service_role"):
        ok_r, ev_r = execute_of(role, fn)
        # em extensions, PUBLIC implica executável por todos; nos demais, nenhum
        want = want_public
        check(f"FDEF-{schema}-{role}",
              f"função futura em {schema}: EXECUTE p/ {role} = {want}",
              ok_r == want, ev_r)
    psql(f"DROP FUNCTION IF EXISTS {fn};")

# Defesa em profundidade (ponto 1): sem USAGE, chamada direta negada;
# com USAGE hipotético, helper passaria a ser chamável (por isso a
# exposição de `private` + USAGE nunca deve ser concedida).
rc, out, err = psql("SELECT private.is_doorbell_member("
                    "'11111111-1111-1111-1111-111111111111'::uuid);",
                    role="authenticated")
check("FDEF-usage-sem", "sem USAGE em private: chamada direta de authenticated negada",
      rc != 0 and "permission denied for schema private" in err,
      f"rc={rc} err={err[:120]!r}")

psql("GRANT USAGE ON SCHEMA private TO authenticated;")
rc, out, err = psql("SELECT private.is_doorbell_member("
                    "'11111111-1111-1111-1111-111111111111'::uuid);",
                    role="authenticated")
check("FDEF-usage-com", "HIPÓTESE: com USAGE concedido, helper seria chamável "
                        "(EXECUTE de authenticated existe p/ RLS) — nunca conceder",
      rc == 0, f"rc={rc} out={out!r} err={err[:80]!r}")
psql("REVOKE USAGE ON SCHEMA private FROM authenticated;")
rc, out, err = psql("SELECT has_schema_privilege('authenticated','private','USAGE');")
check("FDEF-usage-restaurado", "USAGE revogado de volta: estado final restaurado",
      rc == 0 and out.lower() == "f", f"valor={out!r}")

print()
n_pass = sum(1 for _, _, ok, _ in results if ok)
print(f"== DEFAULTS FINAIS: {n_pass}/{len(results)} PASSARAM ==")
with open(os.path.join(HERE, "test_defaults_final_results.txt"), "w",
          encoding="utf-8") as f:
    for tid, desc, ok, ev in results:
        f.write(f"[{'PASS' if ok else 'FAIL'}] {tid} {desc} :: {ev}\n")
    f.write(f"\nTOTAL: {n_pass}/{len(results)}\n")
sys.exit(0 if n_pass == len(results) else 1)
