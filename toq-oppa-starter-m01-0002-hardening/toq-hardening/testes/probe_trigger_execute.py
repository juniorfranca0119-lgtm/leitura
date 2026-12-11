#!/usr/bin/env python3
"""Sonda mínima: funções de trigger disparam sem EXECUTE?
Roda DEPOIS da 0001 e ANTES da 0002. Revoga EXECUTE das 4 funções de
trigger (set_updated_at, handle_new_user, add_owner_as_member,
prevent_owner_id_change) de public/anon/authenticated/service_role,
testa os 4 triggers e RESTAURA o estado (GRANT TO PUBLIC), para que a
aplicação da 0002 parta do estado limpo da 0001.
Uso: PSQL_BIN=... PGSOCK=... PGPORT=... python3 probe_trigger_execute.py
"""
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
PSQL_BIN = os.environ.get("PSQL_BIN", "/usr/lib/postgresql/17/bin/psql")
SOCK = os.environ.get("PGSOCK", "/tmp/pgsock17")
PORT = os.environ.get("PGPORT", "54400")
PSQL = [PSQL_BIN, "-h", SOCK, "-p", PORT, "-U", "postgres",
        "-d", "toqtest", "-v", "ON_ERROR_STOP=1", "-t", "-A"]

TRIGGER_FNS = [
    "public.set_updated_at()",
    "public.handle_new_user()",
    "public.add_owner_as_member()",
    "public.prevent_owner_id_change()",
]

results = []


def run(sql, role=None, uid=None):
    args = list(PSQL)
    if role:
        args += ["-c", f"SET ROLE {role}"]
    if uid:
        args += ["-c", f"SET app.uid = '{uid}'"]
    args += ["-c", sql]
    p = subprocess.run(args, capture_output=True, text=True, timeout=60)
    out = "\n".join(
        ln for ln in p.stdout.splitlines() if ln.strip() not in ("SET", ""))
    return p.returncode, out.strip(), p.stderr.strip()


def check(tid, desc, ok, evidence):
    results.append((tid, desc, ok, evidence))
    print(f"[{'PASS' if ok else 'FAIL'}] {tid} {desc} :: {evidence}")


A = "11111111-1111-1111-1111-111111111111"

print("== REVOGA EXECUTE das funções de trigger (como a 0002 fará) ==")
for fn in TRIGGER_FNS:
    rc, out, err = run(
        f"REVOKE ALL ON FUNCTION {fn} FROM public, anon, authenticated, service_role;")
    print(f"revoke {fn}: rc={rc} {err[:80]}")

print("== TESTES (sem EXECUTE nas funções de trigger) ==")
# P1: handle_new_user — cadastro cria profile (insere também A e B,
# de que P2/P4 precisam; A/B precisam existir em auth.users por FK)
rc, out, err = run(
    "INSERT INTO auth.users (id, email, raw_user_meta_data) VALUES "
    "('88888888-8888-8888-8888-888888888888', 'probe@exemplo.com', '{\"name\": \"Probe\"}'),"
    f"('{A}', 'a@exemplo.com', '{{\"name\": \"Ana\"}}'),"
    "('22222222-2222-2222-2222-222222222222', 'b@exemplo.com', '{\"name\": \"Bruno\"}');",
    "service_role", None)
rc2, out2, err2 = run(
    "SELECT count(*) FROM public.profiles WHERE id='88888888-8888-8888-8888-888888888888';",
    None, None)
check("P1", "handle_new_user cria profile sem EXECUTE",
      rc == 0 and out2.strip() == "1", f"rc={rc} profiles={out2.strip()!r} err={err[:80]!r}")

# P2: add_owner_as_member — criar campainha cria membership
rc, out, err = run(
    "INSERT INTO public.doorbells (owner_id, title, address_line, lat, lng) "
    f"VALUES ('{A}', 'Casa Probe', 'Rua P, 1', -23.5, -46.6);",
    "authenticated", A)
rc2, out2, err2 = run(
    f"SELECT id FROM public.doorbells WHERE owner_id='{A}' AND title='Casa Probe';",
    "authenticated", A)
D = out2.strip()
rc3, out3, err3 = run(
    f"SELECT count(*) FROM public.doorbell_members WHERE doorbell_id='{D}' AND user_id='{A}' AND role='owner';",
    None, None)
check("P2", "add_owner_as_member cria membership sem EXECUTE",
      rc == 0 and bool(D) and out3.strip() == "1",
      f"rc={rc} id={D} members={out3.strip()!r} err={err[:80]!r}")

# P3: set_updated_at — UPDATE muda updated_at
run("SELECT pg_sleep(1);", None, None)
run(f"UPDATE public.doorbells SET title='Casa Probe 2' WHERE id='{D}';", "authenticated", A)
rc, out, err = run(
    f"SELECT updated_at > created_at FROM public.doorbells WHERE id='{D}';",
    "authenticated", A)
check("P3", "set_updated_at dispara sem EXECUTE (updated_at > created_at)",
      rc == 0 and out.strip().lower() == "t",
      f"valor={out.strip()!r} err={err[:80]!r}")

# P4: prevent_owner_id_change — trocar owner_id é negado
rc, out, err = run(
    f"UPDATE public.doorbells SET owner_id='22222222-2222-2222-2222-222222222222' WHERE id='{D}';",
    "authenticated", A)
check("P4", "prevent_owner_id_change nega troca de owner_id sem EXECUTE",
      rc != 0 and "owner_id não pode ser alterado" in err,
      f"rc={rc} err={err[:120]!r}")

# P5: service_role também dispara set_updated_at
run("SELECT pg_sleep(1);", None, None)
run(f"UPDATE public.doorbells SET title='Casa Probe 3' WHERE id='{D}';", "service_role", None)
rc, out, err = run(
    f"SELECT updated_at > created_at FROM public.doorbells WHERE id='{D}';",
    "authenticated", A)
check("P5", "set_updated_at dispara para service_role sem EXECUTE",
      rc == 0 and out.strip().lower() == "t",
      f"valor={out.strip()!r} err={err[:80]!r}")

print("== RESTAURA (GRANT EXECUTE TO PUBLIC — estado da 0001) ==")
for fn in TRIGGER_FNS:
    rc, out, err = run(f"GRANT EXECUTE ON FUNCTION {fn} TO PUBLIC;")
    print(f"grant {fn}: rc={rc} {err[:80]}")
# limpeza dos dados da sonda
run(f"DELETE FROM public.doorbells WHERE id='{D}';", "service_role", None)
run("DELETE FROM auth.users WHERE id='88888888-8888-8888-8888-888888888888';", None, None)
run("DELETE FROM auth.users WHERE id='11111111-1111-1111-1111-111111111111';", None, None)
run("DELETE FROM auth.users WHERE id='22222222-2222-2222-2222-222222222222';", None, None)

print()
n_pass = sum(1 for _, _, ok, _ in results if ok)
print(f"== SONDA: {n_pass}/{len(results)} PASSARAM ==")
with open(os.path.join(HERE, "probe_results.txt"), "w", encoding="utf-8") as f:
    for tid, desc, ok, ev in results:
        f.write(f"[{'PASS' if ok else 'FAIL'}] {tid} {desc} :: {ev}\n")
    f.write(f"\nTOTAL: {n_pass}/{len(results)}\n")
sys.exit(0 if n_pass == len(results) else 1)
