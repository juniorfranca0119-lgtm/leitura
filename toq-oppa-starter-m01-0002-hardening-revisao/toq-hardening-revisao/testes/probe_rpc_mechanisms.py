#!/usr/bin/env python3
"""Sondas dos mecanismos usados pela 0002 revisada.

Roda DEPOIS da 0001 e ANTES da 0002 revisada, no cluster isolado:
1. demonstra que revogar EXECUTE de authenticated num helper de RLS
   quebra uma consulta legítima (logo, a solução não é só revogar);
2. demonstra, numa transação com ROLLBACK, que ALTER FUNCTION ...
   SET SCHEMA preserva as referências de política, trigger e DEFAULT
   (mesmo OID) e que USAGE+EXECUTE permitem a operação legítima.

Não usa PostgREST: chamadas SQL diretas aqui não são chamadas RPC.
"""
import os
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
PSQL_BIN = os.environ.get("PSQL_BIN", "/usr/lib/postgresql/17/bin/psql")
SOCK = os.environ.get("PGSOCK", "/tmp/pgsock17-revisao")
PORT = os.environ.get("PGPORT", "54401")
DB = os.environ.get("PGDATABASE", "toqtest")
PSQL = [PSQL_BIN, "-h", SOCK, "-p", PORT, "-U", "postgres",
        "-d", DB, "-v", "ON_ERROR_STOP=1", "-t", "-A"]

A = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
B = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"
E = "eeeeeeee-eeee-eeee-eeee-eeeeeeeeeeee"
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


def run_script(script):
    p = subprocess.run(PSQL, input=script, capture_output=True,
                       text=True, timeout=60)
    return p.returncode, p.stdout.strip(), p.stderr.strip()


def check(tid, desc, ok, evidence):
    results.append((tid, desc, ok, evidence))
    print(f"[{'PASS' if ok else 'FAIL'}] {tid} {desc} :: {evidence}")


print("== SETUP DA SONDA ==")
rc, out, err = run(
    "INSERT INTO auth.users (id, email, raw_user_meta_data) VALUES "
    f"('{A}', 'probe-a@exemplo.com', '{{\"name\": \"Probe A\"}}'),"
    f"('{B}', 'probe-b@exemplo.com', '{{\"name\": \"Probe B\"}}'),"
    f"('{E}', 'probe-e@exemplo.com', '{{\"name\": \"Probe E\"}}');")
print(f"usuários rc={rc} {err[:120]}")
rc, out, err = run(
    "INSERT INTO public.doorbells (owner_id, title, address_line, lat, lng) "
    f"VALUES ('{A}', 'Casa Sonda RPC', 'Rua S, 1', -23.5, -46.6);",
    "authenticated", A)
rc2, out, err2 = run(
    "SELECT id FROM public.doorbells WHERE title='Casa Sonda RPC';",
    "authenticated", A)
D = out.strip()
check("P0", "setup: A cria campainha da sonda", rc == 0 and bool(D),
      f"id={D} err={err[:80]!r} {err2[:80]!r}")

print("== 1. Revogar EXECUTE do helper quebra a política? ==")
rc, out, err = run(
    f"SELECT count(*) FROM public.doorbells WHERE id='{D}';",
    "authenticated", A)
check("P1", "antes da revogação, A lê a própria campainha (RLS ok)",
      rc == 0 and out.strip() == "1", f"rc={rc} count={out.strip()!r}")

rc, out, err = run(
    "REVOKE ALL ON FUNCTION public.is_doorbell_member(uuid) "
    "FROM public, anon, authenticated, service_role;")
print(f"revoke helper rc={rc} {err[:120]}")
rc, out, err = run(
    f"SELECT count(*) FROM public.doorbells WHERE id='{D}';",
    "authenticated", A)
check("P2", "sem EXECUTE no helper, SELECT legítimo FALHA (permission denied)",
      rc != 0 and "permission denied for function is_doorbell_member" in err,
      f"rc={rc} err={err[:180]!r}")

rc, out, err = run(
    "GRANT EXECUTE ON FUNCTION public.is_doorbell_member(uuid) "
    "TO public, anon, authenticated, service_role;")
print(f"restore helper rc={rc} {err[:120]}")
rc, out, err = run(
    f"SELECT count(*) FROM public.doorbells WHERE id='{D}';",
    "authenticated", A)
check("P3", "restaurado o EXECUTE, A volta a ler a campainha",
      rc == 0 and out.strip() == "1", f"rc={rc} count={out.strip()!r}")

print("== 2. ALTER FUNCTION ... SET SCHEMA preserva dependências? ==")
script = f"""
BEGIN;
CREATE SCHEMA private_probe;
ALTER FUNCTION public.is_doorbell_member(uuid) SET SCHEMA private_probe;
ALTER FUNCTION public.gen_short_code(int) SET SCHEMA private_probe;
ALTER FUNCTION public.set_updated_at() SET SCHEMA private_probe;
SELECT 'POLICY|' || qual FROM pg_policies
 WHERE policyname = 'doorbells_select_member';
SELECT 'TRIGGER|' || pg_get_triggerdef(oid) FROM pg_trigger
 WHERE tgname = 'doorbells_updated_at';
SELECT 'DEFAULT|' || pg_get_expr(d.adbin, d.adrelid)
  FROM pg_attrdef d
  JOIN pg_class c ON c.oid = d.adrelid
  JOIN pg_attribute a ON a.attrelid = c.oid AND a.attnum = d.adnum
 WHERE c.relname = 'doorbells' AND a.attname = 'short_code';
GRANT USAGE ON SCHEMA private_probe TO authenticated;
GRANT EXECUTE ON FUNCTION private_probe.is_doorbell_member(uuid),
  private_probe.gen_short_code(int) TO authenticated;
SET ROLE authenticated;
SELECT set_config('app.uid', '{A}', true);
SELECT 'SELECT_COUNT|' || count(*) FROM public.doorbells WHERE id = '{D}';
INSERT INTO public.doorbells (owner_id, title, address_line, lat, lng)
VALUES ('{A}', 'Casa Sonda Move', 'Rua S, 2', -23.5, -46.6);
RESET ROLE;
SELECT 'MOVE_INSERT|' || count(*) FROM public.doorbells
 WHERE title = 'Casa Sonda Move' AND short_code ~ '^[a-z0-9]{{8}}$';
ROLLBACK;
"""
rc, out, err = run_script(script)
check("P4", "transação de movimentação executa sem erro",
      rc == 0, f"rc={rc} err={err[:180]!r}")
check("P5", "política passa a referenciar private_probe.is_doorbell_member (mesmo OID)",
      "POLICY|private_probe.is_doorbell_member(id)" in out,
      f"saida={[ln for ln in out.splitlines() if ln.startswith('POLICY|')]!r}")
check("P6", "trigger passa a referenciar private_probe.set_updated_at (mesmo OID)",
      any(ln.startswith("TRIGGER|") and "private_probe.set_updated_at()" in ln
          for ln in out.splitlines()),
      f"saida={[ln for ln in out.splitlines() if ln.startswith('TRIGGER|')]!r}")
check("P7", "DEFAULT passa a referenciar private_probe.gen_short_code(8) (mesmo OID)",
      "DEFAULT|private_probe.gen_short_code(8)" in out,
      f"saida={[ln for ln in out.splitlines() if ln.startswith('DEFAULT|')]!r}")
check("P8", "com USAGE+EXECUTE no schema interno, SELECT legítimo funciona",
      "SELECT_COUNT|1" in out,
      f"saida={[ln for ln in out.splitlines() if ln.startswith('SELECT_COUNT|')]!r}")
check("P9", "INSERT com DEFAULT movido gera short_code de 8 caracteres",
      "MOVE_INSERT|1" in out,
      f"saida={[ln for ln in out.splitlines() if ln.startswith('MOVE_INSERT|')]!r}")

rc, out, err = run(
    "SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace "
    "WHERE n.nspname='public' AND p.proname IN "
    "('is_doorbell_member','gen_short_code','set_updated_at');")
check("P10", "ROLLBACK restaura as funções em public (sonda não altera o estado)",
      rc == 0 and out.strip() == "3", f"count={out.strip()!r} err={err[:80]!r}")


print("== 3. USAGE no schema é necessário para policy/DEFAULT já resolvidos? ==")
script = f"""
BEGIN;
CREATE SCHEMA private_probe2;
REVOKE ALL ON SCHEMA private_probe2 FROM public, anon, authenticated, service_role;
ALTER FUNCTION public.is_doorbell_member(uuid) SET SCHEMA private_probe2;
ALTER FUNCTION public.gen_short_code(int) SET SCHEMA private_probe2;
REVOKE ALL ON FUNCTION private_probe2.is_doorbell_member(uuid),
  private_probe2.gen_short_code(int)
  FROM public, anon, authenticated, service_role;
GRANT EXECUTE ON FUNCTION private_probe2.is_doorbell_member(uuid),
  private_probe2.gen_short_code(int) TO authenticated;
SET ROLE authenticated;
SELECT set_config('app.uid', '{A}', true);
SELECT 'NO_USAGE_SELECT|' || count(*) FROM public.doorbells WHERE id = '{D}';
INSERT INTO public.doorbells (owner_id, title, address_line, lat, lng)
VALUES ('{A}', 'Casa Sonda Sem Usage', 'Rua S, 3', -23.5, -46.6);
RESET ROLE;
SELECT 'NO_USAGE_INSERT|' || count(*) FROM public.doorbells
 WHERE title = 'Casa Sonda Sem Usage' AND short_code ~ '^[a-z0-9]{{8}}$';
ROLLBACK;
"""
rc, out, err = run_script(script)
check("P11", "sem USAGE em private_probe2, policy e DEFAULT funcionam só com EXECUTE",
      rc == 0 and "NO_USAGE_SELECT|1" in out and "NO_USAGE_INSERT|1" in out,
      f"rc={rc} saida={[ln for ln in out.splitlines() if ln.startswith('NO_USAGE')]!r} err={err[:160]!r}")

script = f"""
BEGIN;
CREATE SCHEMA private_probe2;
REVOKE ALL ON SCHEMA private_probe2 FROM public, anon, authenticated, service_role;
ALTER FUNCTION public.is_doorbell_member(uuid) SET SCHEMA private_probe2;
REVOKE ALL ON FUNCTION private_probe2.is_doorbell_member(uuid)
  FROM public, anon, authenticated, service_role;
GRANT EXECUTE ON FUNCTION private_probe2.is_doorbell_member(uuid) TO authenticated;
SET ROLE authenticated;
SELECT set_config('app.uid', '{A}', true);
SELECT private_probe2.is_doorbell_member('{D}');
ROLLBACK;
"""
rc, out, err = run_script(script)
check("P12", "sem USAGE, chamada SQL direta qualificada é negada (permission denied for schema)",
      rc != 0 and "permission denied for schema private_probe2" in err,
      f"rc={rc} err={err[:180]!r}")

print("== LIMPEZA ==")
run(f"DELETE FROM public.doorbells WHERE id='{D}';", "service_role", None)
run(f"DELETE FROM auth.users WHERE id IN ('{A}','{B}','{E}');", None, None)

print()
n_pass = sum(1 for _, _, ok, _ in results if ok)
print(f"== SONDA RPC: {n_pass}/{len(results)} PASSARAM ==")
with open(os.path.join(HERE, "probe_rpc_results.txt"), "w", encoding="utf-8") as f:
    for tid, desc, ok, ev in results:
        f.write(f"[{'PASS' if ok else 'FAIL'}] {tid} {desc} :: {ev}\n")
    f.write(f"\nTOTAL: {n_pass}/{len(results)}\n")
sys.exit(0 if n_pass == len(results) else 1)
