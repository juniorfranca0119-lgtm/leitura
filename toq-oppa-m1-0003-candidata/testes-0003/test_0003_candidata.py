#!/usr/bin/env python3
"""Testes da candidata 0003 — PostgreSQL ISOLADO (socket Unix, sem TCP).

Aplica stubs + 0001 congelada + 0002 congelada + candidata 0003 num
banco descartável. Nenhum acesso ao Supabase real, nenhum DDL real.
Usuários fictícios. Exit 0 somente se todos os checks passarem.
"""
import threading
import psycopg2

SOCK = "/tmp/toq-0003-sock"
PORT = 54413
A = "aaaaaaaa-0000-0000-0000-000000000001"  # criador
B = "bbbbbbbb-0000-0000-0000-000000000002"
C = "cccccccc-0000-0000-0000-000000000003"  # membro comum
E = "eeeeeeee-0000-0000-0000-000000000005"  # terceiro proprietário
F = "ffffffff-0000-0000-0000-000000000006"  # não-membro
D = "dddddddd-0000-0000-0000-000000000004"
D2 = "dddddddd-0000-0000-0000-000000000014"
ALL = (A, B, C, E, F)

results = []


def conn(db="toq_0003"):
    return psycopg2.connect(host=SOCK, port=PORT, user="postgres", dbname=db)


def check(name, condition, detail):
    status = "PASS" if condition else "FAIL"
    results.append((name, status))
    print(f"[{status}] {name} — {detail}")


def setup_db():
    c = conn("postgres"); c.autocommit = True
    cur = c.cursor()
    cur.execute("DROP DATABASE IF EXISTS toq_0003 WITH (FORCE)")
    cur.execute("CREATE DATABASE toq_0003")
    c.close()
    c = conn(); c.autocommit = True
    cur = c.cursor()
    for path in [
        "/home/hatch/workspace/toq-auditoria-pos-0002/testes/setup_stubs.sql",
        "/home/hatch/workspace/toq-m1/toq/supabase/migrations/0001_init.sql",
        "/home/hatch/workspace/toq-m1/toq/supabase/migrations/0002_security_hardening.sql",
        "/home/hatch/workspace/toq-0003-candidata/supabase/migrations/0003_security_last_owner.sql",
    ]:
        cur.execute(open(path).read())
    cur.execute("SELECT version()")
    print("servidor:", cur.fetchone()[0])
    c.close()


def seed(owners=(A, B), members=(C,), doorbell=D, creator=A, extra=None):
    """Setup como superusuário (trigger desabilitado só para montar cenário)."""
    c = conn(); c.autocommit = True
    cur = c.cursor()
    cur.execute("ALTER TABLE public.doorbell_members DISABLE TRIGGER doorbell_members_prevent_last_owner_removal")
    cur.execute("DELETE FROM public.doorbells")
    cur.execute("DELETE FROM auth.users")
    for u in ALL:
        cur.execute("INSERT INTO auth.users(id,email) VALUES (%s,%s)", (u, f"{u[:4]}@exemplo.invalid"))
    cur.execute(
        "INSERT INTO public.doorbells(id,owner_id,title,address_line,lat,lng) "
        "VALUES (%s,%s,'Casa','Rua Exemplo, 1',0,0)", (doorbell, creator))
    cur.execute("DELETE FROM public.doorbell_members WHERE doorbell_id=%s", (doorbell,))
    for u in owners:
        cur.execute("INSERT INTO public.doorbell_members VALUES (%s,%s,'owner')", (doorbell, u))
    for u in members:
        cur.execute("INSERT INTO public.doorbell_members VALUES (%s,%s,'member')", (doorbell, u))
    if extra:
        extra(cur)
    cur.execute("ALTER TABLE public.doorbell_members ENABLE TRIGGER doorbell_members_prevent_last_owner_removal")
    c.close()


def as_user(uid, role="authenticated"):
    c = conn()
    cur = c.cursor()
    cur.execute(f"SET ROLE {role}")
    cur.execute("SELECT set_config('app.uid', %s, false)", (uid,))
    return c, cur


def owners_count(doorbell=D):
    c = conn(); c.autocommit = True
    cur = c.cursor()
    cur.execute("SELECT count(*) FROM public.doorbell_members WHERE doorbell_id=%s AND role='owner'", (doorbell,))
    n = cur.fetchone()[0]
    c.close()
    return n


def doorbell_exists(doorbell=D):
    c = conn(); c.autocommit = True
    cur = c.cursor()
    cur.execute("SELECT count(*) FROM public.doorbells WHERE id=%s", (doorbell,))
    n = cur.fetchone()[0]
    c.close()
    return n == 1


def delete_member(uid, target, doorbell=D, role="authenticated"):
    """Retorna ('ok', linhas) ou ('erro', sqlstate, mensagem)."""
    c, cur = as_user(uid, role)
    try:
        cur.execute("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s",
                    (doorbell, target))
        n = cur.rowcount
        c.commit()
        return ("ok", n)
    except Exception as ex:
        c.rollback()
        return ("erro", ex.pgcode, str(ex).strip().splitlines()[0])
    finally:
        c.close()


def main():
    setup_db()

    # ---- Sequencial / RLS ----
    seed(owners=(A,), members=(C,))
    r = delete_member(A, A)
    check("sequencial: unico proprietario tenta sair (RLS)", r == ("ok", 0) and owners_count() == 1,
          f"resultado={r}, proprietarios={owners_count()}")

    seed(owners=(A,), members=(C,))
    c = conn(); c.autocommit = True
    try:
        c.cursor().execute("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s", (D, A))
        r = ("ok",)
    except Exception as ex:
        r = ("erro", ex.pgcode, str(ex).strip().splitlines()[0])
    c.close()
    check("sequencial: DELETE direto (postgres) do ultimo proprietario levanta 23514 sem dados pessoais",
          r[0] == "erro" and r[1] == "23514" and "@" not in r[2] and A not in r[2] and owners_count() == 1,
          f"resultado={r}, proprietarios={owners_count()}")

    seed(owners=(A,), members=(C,))
    r = delete_member(A, A, role="service_role")
    check("sequencial: service_role (bypassa RLS) tambem e bloqueado pelo trigger",
          r[0] == "erro" and r[1] == "23514" and owners_count() == 1,
          f"resultado={r}, proprietarios={owners_count()}")

    seed(owners=(A, B), members=(C,))
    r1 = delete_member(A, A)
    r2 = delete_member(B, B)
    check("sequencial: 2 proprietarios, um sai, o restante nao sai",
          r1 == ("ok", 1) and r2 == ("ok", 0) and owners_count() == 1,
          f"r1={r1} r2={r2}, proprietarios={owners_count()}")

    seed(owners=(A, B, E), members=(C,))
    r1 = delete_member(A, A); r2 = delete_member(B, B); r3 = delete_member(E, E)
    check("multiplos proprietarios (3): dois saem, o ultimo nao",
          r1 == ("ok", 1) and r2 == ("ok", 1) and r3 == ("ok", 0) and owners_count() == 1,
          f"r1={r1} r2={r2} r3={r3}, proprietarios={owners_count()}")

    seed(owners=(A, B), members=(C,))
    r = delete_member(A, C)
    check("membro comum removido por proprietario", r == ("ok", 1) and owners_count() == 2,
          f"resultado={r}, proprietarios={owners_count()}")

    seed(owners=(A,), members=(C,))
    r = delete_member(C, C)
    check("membro comum sai sozinho mesmo com 1 proprietario", r == ("ok", 1) and owners_count() == 1,
          f"resultado={r}, proprietarios={owners_count()}")

    seed(owners=(A, B), members=(C,))
    r1 = delete_member(C, A)   # membro comum tenta remover proprietario
    r2 = delete_member(F, A)   # nao-membro tenta remover proprietario
    r3 = delete_member(F, F)   # nao-membro tenta remover a si (inexistente)
    check("sem autorizacao: membro comum/nao-membro nao removem proprietario (RLS 0 linhas)",
          r1 == ("ok", 0) and r2 == ("ok", 0) and r3 == ("ok", 0) and owners_count() == 2,
          f"r1={r1} r2={r2} r3={r3}, proprietarios={owners_count()}")

    # ---- Concorrente: cada um remove a si (5 tentativas) ----
    for attempt in range(1, 6):
        seed(owners=(A, B), members=(C,))
        barrier = threading.Barrier(2)
        outcome = {}

        def worker(uid, key):
            barrier.wait(timeout=30)
            outcome[key] = delete_member(uid, uid)

        ts = [threading.Thread(target=worker, args=(u, k)) for u, k in ((A, "A"), (B, "B"))]
        [t.start() for t in ts]; [t.join() for t in ts]
        successes = sum(1 for v in outcome.values() if v == ("ok", 1))
        check(f"concorrente auto-remocao tentativa {attempt}: exatamente 1 sai, nunca 0 proprietarios",
              successes == 1 and owners_count() == 1,
              f"A={outcome.get('A')} B={outcome.get('B')}, proprietarios={owners_count()}")

    # ---- Concorrente cruzado: A remove B, B remove A (3 tentativas) ----
    for attempt in range(1, 4):
        seed(owners=(A, B), members=(C,))
        barrier = threading.Barrier(2)
        outcome = {}

        def worker2(uid, target, key):
            barrier.wait(timeout=30)
            outcome[key] = delete_member(uid, target)

        ts = [threading.Thread(target=worker2, args=(A, B, "A")),
              threading.Thread(target=worker2, args=(B, A, "B"))]
        [t.start() for t in ts]; [t.join() for t in ts]
        successes = sum(1 for v in outcome.values() if v == ("ok", 1))
        check(f"concorrente cruzado tentativa {attempt}: exatamente 1 remocao, 1 proprietario restante",
              successes == 1 and owners_count() == 1,
              f"AremoveB={outcome.get('A')} BremoveA={outcome.get('B')}, proprietarios={owners_count()}")

    # ---- Concorrente: proprietario sai + membro comum removido ----
    seed(owners=(A, B), members=(C,))
    barrier = threading.Barrier(2)
    outcome = {}

    def w_leave():
        barrier.wait(timeout=30); outcome["leave"] = delete_member(A, A)

    def w_member():
        barrier.wait(timeout=30); outcome["member"] = delete_member(B, C)

    ts = [threading.Thread(target=w_leave), threading.Thread(target=w_member)]
    [t.start() for t in ts]; [t.join() for t in ts]
    check("concorrente: saida de proprietario nao bloqueia remocao de membro comum",
          outcome.get("leave") == ("ok", 1) and outcome.get("member") == ("ok", 1) and owners_count() == 1,
          f"outcome={outcome}, proprietarios={owners_count()}")

    # ---- Cascata: excluir campainha ----
    seed(owners=(A,), members=(C,))
    c, cur = as_user(A)
    cur.execute("DELETE FROM public.doorbells WHERE id=%s", (D,))
    n = cur.rowcount; c.commit(); c.close()
    check("cascata: unico proprietario exclui a campainha (com membros)",
          n == 1 and not doorbell_exists(), f"linhas={n}, campainha existe={doorbell_exists()}")

    seed(owners=(A, B), members=(C,))
    c, cur = as_user(B)  # co-proprietario nao-criador
    cur.execute("DELETE FROM public.doorbells WHERE id=%s", (D,))
    n = cur.rowcount; c.commit(); c.close()
    check("cascata: co-proprietario exclui a campainha",
          n == 1 and not doorbell_exists(), f"linhas={n}, campainha existe={doorbell_exists()}")

    for attempt in range(1, 4):
        seed(owners=(A, B), members=(C,))
        barrier = threading.Barrier(2)
        outcome = {}

        def w_del_doorbell():
            barrier.wait(timeout=30)
            cc, cur2 = as_user(A)
            try:
                cur2.execute("DELETE FROM public.doorbells WHERE id=%s", (D,))
                outcome["doorbell"] = ("ok", cur2.rowcount); cc.commit()
            except Exception as ex:
                outcome["doorbell"] = ("erro", ex.pgcode); cc.rollback()
            finally:
                cc.close()

        def w_leave2():
            barrier.wait(timeout=30); outcome["leave"] = delete_member(B, B)

        ts = [threading.Thread(target=w_del_doorbell), threading.Thread(target=w_leave2)]
        [t.start() for t in ts]; [t.join() for t in ts]
        invariant = (not doorbell_exists()) or owners_count() >= 1
        check(f"concorrente excluir campainha x sair tentativa {attempt}: nunca campainha existente sem proprietario",
              invariant, f"outcome={outcome}, existe={doorbell_exists()}, proprietarios={owners_count()}")

    # ---- Exclusao de conta (cascata auth.users) ----
    seed(owners=(A, B), members=(C,), creator=A)
    c = conn(); c.autocommit = True
    c.cursor().execute("DELETE FROM auth.users WHERE id=%s", (A,))
    c.close()
    check("conta do criador excluida: campainha apagada em cascata mesmo com co-proprietario (pre-existente)",
          not doorbell_exists(), f"campainha existe={doorbell_exists()}")

    seed(owners=(B,), members=(C,), creator=A)
    c = conn(); c.autocommit = True
    try:
        c.cursor().execute("DELETE FROM auth.users WHERE id=%s", (B,))
        r = "ok"
    except Exception as ex:
        r = f"erro {ex.pgcode}"
    c.close()
    check("conta do unico proprietario nao-criador: exclusao NAO bloqueada (escolha documentada), campainha fica sem proprietario",
          r == "ok" and doorbell_exists() and owners_count() == 0,
          f"resultado={r}, existe={doorbell_exists()}, proprietarios={owners_count()}")

    seed(owners=(A, B), members=(C,), creator=A)
    c = conn(); c.autocommit = True
    c.cursor().execute("DELETE FROM auth.users WHERE id=%s", (B,))
    c.close()
    check("conta de co-proprietario excluida: resta 1 proprietario",
          doorbell_exists() and owners_count() == 1,
          f"existe={doorbell_exists()}, proprietarios={owners_count()}")

    # ---- Lote (bulk) na mesma transacao/comando ----
    seed(owners=(A, B), members=(C,))
    c = conn(); c.autocommit = True
    try:
        c.cursor().execute(
            "DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND role='owner'", (D,))
        r = ("ok",)
    except Exception as ex:
        r = ("erro", ex.pgcode)
    c.close()
    check("lote: DELETE dos 2 proprietarios num comando aborta e nao persiste nenhum",
          r == ("erro", "23514") and owners_count() == 2,
          f"resultado={r}, proprietarios={owners_count()}")

    seed(owners=(A, B), members=(C,))
    c = conn(); c.autocommit = True
    cur = c.cursor()
    cur.execute("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id IN (%s,%s)", (D, A, C))
    n = cur.rowcount; c.close()
    check("lote: proprietario + membro comum com outro proprietario restante funciona",
          n == 2 and owners_count() == 1, f"linhas={n}, proprietarios={owners_count()}")

    # ---- Deadlock multi-campainha: invariante preservada, um aborta ----
    def extra_d2(cur):
        cur.execute("INSERT INTO public.doorbells(id,owner_id,title,address_line,lat,lng) "
                    "VALUES (%s,%s,'Casa 2','Rua Exemplo, 2',0,0)", (D2, A))
        cur.execute("DELETE FROM public.doorbell_members WHERE doorbell_id=%s", (D2,))
        for u in (A, B):
            cur.execute("INSERT INTO public.doorbell_members VALUES (%s,%s,'owner')", (D2, u))

    seed(owners=(A, B), members=(), extra=extra_d2)
    barrier = threading.Barrier(2)
    outcome = {}

    def w_multi(uid, first, second, key):
        cc, cur2 = as_user(uid)
        try:
            cur2.execute("BEGIN")
            cur2.execute("SET LOCAL lock_timeout = '10s'")
            cur2.execute("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s", (first, uid))
            barrier.wait(timeout=30)
            cur2.execute("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s", (second, uid))
            cc.commit(); outcome[key] = "commit"
        except Exception as ex:
            cc.rollback(); outcome[key] = f"abort {ex.pgcode}"
        finally:
            cc.close()

    ts = [threading.Thread(target=w_multi, args=(A, D, D2, "T1")),
          threading.Thread(target=w_multi, args=(B, D2, D, "T2"))]
    [t.start() for t in ts]; [t.join() for t in ts]
    check("deadlock multi-campainha: no maximo um commit e nenhuma campainha sem proprietario",
          owners_count(D) >= 1 and owners_count(D2) >= 1,
          f"outcome={outcome}, proprietarios D={owners_count(D)} D2={owners_count(D2)}")

    # ---- Permissoes / desenho da funcao ----
    c = conn(); c.autocommit = True
    cur = c.cursor()
    cur.execute("""
      SELECT p.pronamespace::regnamespace::text, p.prosecdef,
             coalesce(array_to_string(p.proconfig, ','), ''),
             has_function_privilege('anon', p.oid, 'EXECUTE'),
             has_function_privilege('authenticated', p.oid, 'EXECUTE'),
             has_function_privilege('service_role', p.oid, 'EXECUTE'),
             has_function_privilege('public', p.oid, 'EXECUTE')
        FROM pg_proc p
       WHERE p.proname = 'prevent_last_owner_removal'""")
    row = cur.fetchone()
    check("funcao em private, SECURITY DEFINER, search_path vazio, EXECUTE negado a API/PUBLIC",
          row == ("private", True, 'search_path=""', False, False, False, False), f"row={row}")

    cur.execute("SELECT count(*) FROM pg_trigger WHERE tgname='doorbell_members_prevent_last_owner_removal' AND NOT tgisinternal")
    check("trigger existe e nao e interno", cur.fetchone()[0] == 1, "count=1")

    # Default privileges pos-0002: funcao nova de postgres nasce sem EXECUTE p/ API
    cur.execute("CREATE FUNCTION private.__probe_0003() RETURNS int LANGUAGE sql AS 'SELECT 1'")
    cur.execute("""SELECT has_function_privilege('anon','private.__probe_0003()','EXECUTE'),
                          has_function_privilege('authenticated','private.__probe_0003()','EXECUTE'),
                          has_function_privilege('service_role','private.__probe_0003()','EXECUTE')""")
    probe = cur.fetchone()
    cur.execute("DROP FUNCTION private.__probe_0003()")
    check("default privileges pos-0002: funcao nova em private nasce sem EXECUTE para API",
          probe == (False, False, False), f"probe={probe}")
    c.close()

    # Chamada direta como authenticated deve falhar
    c, cur = as_user(A)
    try:
        cur.execute("SELECT private.prevent_last_owner_removal()")
        r = "ok"
    except Exception as ex:
        r = f"erro {ex.pgcode}"
    c.rollback(); c.close()
    check("chamada direta/RPC da funcao de trigger negada a authenticated",
          r.startswith("erro"), f"resultado={r}")

    # ---- Regressao subconjunto RLS/F1 ----
    seed(owners=(A, B), members=(C,))
    new_id = "99999999-0000-0000-0000-000000000009"
    c, cur = as_user(B)
    cur.execute("INSERT INTO public.doorbells(id,owner_id,title,address_line,lat,lng) "
                "VALUES (%s,%s,'Nova','Rua Nova, 9',0,0)", (new_id, B))  # sem RETURNING (F1)
    cur.execute("SELECT count(*) FROM public.doorbells WHERE id=%s", (new_id,))
    seen = cur.fetchone()[0]
    c.commit(); c.close()
    check("regressao F1: INSERT sem RETURNING + SELECT separado pelo UUID",
          seen == 1, f"linhas visiveis={seen}")

    seed(owners=(A, B), members=(C,))
    delete_member(A, B)
    c, cur = as_user(B)
    cur.execute("SELECT count(*) FROM public.doorbells WHERE id=%s", (D,))
    seen = cur.fetchone()[0]
    c.rollback(); c.close()
    check("regressao: proprietario removido nao le mais a campainha",
          seen == 0 and owners_count() == 1, f"linhas visiveis={seen}, proprietarios={owners_count()}")

    # ---- Reaplicacao da candidata (idempotencia de formato) ----
    c = conn(); c.autocommit = True
    try:
        c.cursor().execute(open(
            "/home/hatch/workspace/toq-0003-candidata/supabase/migrations/0003_security_last_owner.sql").read())
        r = "ok"
    except Exception as ex:
        r = f"erro {ex.pgcode}: {ex}"
    c.close()
    seed(owners=(A,), members=())
    r2 = delete_member(A, A)
    check("reaplicar a candidata nao quebra e protecao continua ativa",
          r == "ok" and r2 == ("ok", 0) and owners_count() == 1,
          f"reaplicacao={r}, remocao={r2}, proprietarios={owners_count()}")

    print()
    fails = [r for r in results if r[1] == "FAIL"]
    print(f"total={len(results)} pass={len(results)-len(fails)} fail={len(fails)}")
    raise SystemExit(1 if fails else 0)


if __name__ == "__main__":
    main()
