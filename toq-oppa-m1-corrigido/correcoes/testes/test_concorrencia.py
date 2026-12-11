#!/usr/bin/env python3
"""Teste concorrente do último proprietário — PostgreSQL ISOLADO.

Cluster local (socket Unix, sem TCP), stubs do Supabase reutilizados de
~/workspace/toq-auditoria-pos-0002/testes/setup_stubs.sql, migrations
congeladas 0001 (ef4a92f4...) e 0002 (1b7d66c0...) aplicadas sem
alteração. Nenhum acesso ao Supabase real.

Cenário crítico: 2 proprietários; duas transações concorrentes em
READ COMMITTED (isolamento padrão do PostgREST/Supabase), cada uma
removendo a própria membership, com barreira real entre o DELETE e o
COMMIT das duas. Se ambas excluírem 1 linha, o estado persistido fica
sem proprietário: a política members_delete_owner_or_self +
private.is_last_owner() não serializa as duas exclusões.
"""
import threading
import psycopg2

SOCK = "/tmp/toq-conc-sock"
PORT = 54411
A = "aaaaaaaa-0000-0000-0000-000000000001"
B = "bbbbbbbb-0000-0000-0000-000000000002"
C = "cccccccc-0000-0000-0000-000000000003"
D = "dddddddd-0000-0000-0000-000000000004"

results = []


def conn(db="toq_conc"):
    return psycopg2.connect(host=SOCK, port=PORT, user="postgres", dbname=db)


def setup_db():
    c = conn("postgres"); c.autocommit = True
    cur = c.cursor()
    cur.execute("DROP DATABASE IF EXISTS toq_conc WITH (FORCE)")
    cur.execute("CREATE DATABASE toq_conc")
    c.close()
    c = conn(); c.autocommit = True
    cur = c.cursor()
    for path in [
        "/home/hatch/workspace/toq-auditoria-pos-0002/testes/setup_stubs.sql",
        "/home/hatch/workspace/toq-m1/toq/supabase/migrations/0001_init.sql",
        "/home/hatch/workspace/toq-m1/toq/supabase/migrations/0002_security_hardening.sql",
    ]:
        cur.execute(open(path).read())
    cur.execute("SELECT version()")
    print("servidor:", cur.fetchone()[0])
    c.close()


def seed(owners=(A, B), members=(C,)):
    """Recria usuários/campainha como superusuário (setup, não é o teste)."""
    c = conn(); c.autocommit = True
    cur = c.cursor()
    cur.execute("DELETE FROM public.doorbells")
    cur.execute("DELETE FROM auth.users")
    for u in (A, B, C):
        cur.execute("INSERT INTO auth.users(id,email) VALUES (%s,%s)", (u, f"{u[:4]}@exemplo.invalid"))
    cur.execute(
        "INSERT INTO public.doorbells(id,owner_id,title,address_line,lat,lng) "
        "VALUES (%s,%s,'Casa','Rua Exemplo, 1',0,0)", (D, A))
    # trigger já criou A como owner; ajusta o conjunto exato
    cur.execute("DELETE FROM public.doorbell_members WHERE doorbell_id=%s", (D,))
    for u in owners:
        cur.execute("INSERT INTO public.doorbell_members VALUES (%s,%s,'owner')", (D, u))
    for u in members:
        cur.execute("INSERT INTO public.doorbell_members VALUES (%s,%s,'member')", (D, u))
    c.close()


def as_user(uid):
    c = conn()
    cur = c.cursor()
    cur.execute("SET ROLE authenticated")
    cur.execute("SELECT set_config('app.uid', %s, false)", (uid,))
    return c, cur


def owners_count():
    c = conn(); c.autocommit = True
    cur = c.cursor()
    cur.execute("SELECT count(*) FROM public.doorbell_members WHERE doorbell_id=%s AND role='owner'", (D,))
    n = cur.fetchone()[0]
    c.close()
    return n


def check(name, condition, detail):
    status = "PASS" if condition else "FAIL"
    results.append((name, status, detail))
    print(f"[{status}] {name} — {detail}")


def delete_own(uid):
    c, cur = as_user(uid)
    cur.execute("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s", (D, uid))
    n = cur.rowcount
    c.commit(); c.close()
    return n


def main():
    setup_db()

    seed(owners=(A,), members=(C,))
    n = delete_own(A)
    check("1 proprietário tentando sair", n == 0 and owners_count() == 1,
          f"linhas excluídas={n}, proprietários restantes={owners_count()}")

    seed(owners=(A, B), members=(C,))
    n = delete_own(A)
    check("2 proprietários, um sai", n == 1 and owners_count() == 1,
          f"linhas excluídas={n}, proprietários restantes={owners_count()}")

    seed(owners=(A, B), members=(C,))
    c, cur = as_user(A)
    cur.execute("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s", (D, C))
    n = cur.rowcount; c.commit(); c.close()
    check("proprietário remove membro comum", n == 1 and owners_count() == 2,
          f"linhas excluídas={n}, proprietários restantes={owners_count()}")

    # Concorrente: barreira entre DELETE e COMMIT nas duas transações.
    for attempt in range(1, 4):
        seed(owners=(A, B), members=(C,))
        barrier = threading.Barrier(2)
        deleted = {}

        def worker(uid, key):
            c, cur = as_user(uid)  # READ COMMITTED (padrão)
            cur.execute("BEGIN")
            cur.execute("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s", (D, uid))
            deleted[key] = cur.rowcount
            barrier.wait(timeout=30)  # ambas já executaram o DELETE, nenhuma commitou
            c.commit(); c.close()

        t1 = threading.Thread(target=worker, args=(A, "A"))
        t2 = threading.Thread(target=worker, args=(B, "B"))
        t1.start(); t2.start(); t1.join(); t2.join()
        remaining = owners_count()
        vulnerable = deleted == {"A": 1, "B": 1} and remaining == 0
        check(f"concorrente tentativa {attempt}: nunca sem proprietário",
              not vulnerable,
              f"excluídas A={deleted.get('A')} B={deleted.get('B')}, "
              f"proprietários restantes={remaining}"
              + ("  <-- VULNERÁVEL: estado persistido sem proprietário" if vulnerable else ""))

    print()
    fails = [r for r in results if r[1] == "FAIL"]
    print(f"total={len(results)} pass={len(results)-len(fails)} fail={len(fails)}")


if __name__ == "__main__":
    main()
