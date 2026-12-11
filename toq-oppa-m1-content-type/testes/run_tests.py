#!/usr/bin/env python3
"""Testes da candidata 0003 REVISADA — PostgreSQL ISOLADO (socket Unix).

Reproduzível a partir do pacote, sem caminhos absolutos do workspace:
  bash testes/setup_cluster.sh
  PGSOCK=/tmp/toq-0003-revisao-sock PGPORT=54423 python3 testes/run_tests.py

Aplica fixtures (stubs + 0001/0002 congeladas) + candidata revisada
(../supabase/migrations/0003_security_last_owner.sql) num banco
descartável. Nenhum acesso ao Supabase real. Usuários fictícios.
Exit 0 somente se todos os checks passarem.
"""
import json
import os
import pathlib
import threading

import psycopg2

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parent
SOCK = os.environ.get("PGSOCK", "/tmp/toq-0003-revisao-sock")
PORT = int(os.environ.get("PGPORT", "54423"))
DB = os.environ.get("PGDATABASE", "toq_0003_revisao")

A = "aaaaaaaa-0000-0000-0000-000000000001"  # criador
B = "bbbbbbbb-0000-0000-0000-000000000002"
C = "cccccccc-0000-0000-0000-000000000003"
E = "eeeeeeee-0000-0000-0000-000000000005"
F = "ffffffff-0000-0000-0000-000000000006"  # não-membro
G = "11111111-0000-0000-0000-000000000007"
D = "dddddddd-0000-0000-0000-000000000004"
D2 = "dddddddd-0000-0000-0000-000000000014"
ALL = (A, B, C, E, F, G)

results = []


def conn(db=DB):
    return psycopg2.connect(host=SOCK, port=PORT, user="postgres", dbname=db)


def check(name, condition, detail=""):
    results.append((name, bool(condition)))
    print(f"[{'PASS' if condition else 'FAIL'}] {name} — {detail}")


def setup_db():
    c = conn("postgres"); c.autocommit = True
    cur = c.cursor()
    cur.execute(f'DROP DATABASE IF EXISTS "{DB}" WITH (FORCE)')
    cur.execute(f'CREATE DATABASE "{DB}"')
    c.close()
    c = conn(); c.autocommit = True
    cur = c.cursor()
    for path in [
        HERE / "fixtures" / "setup_stubs.sql",
        HERE / "fixtures" / "0001_init.sql",
        HERE / "fixtures" / "0002_security_hardening.sql",
        ROOT / "supabase" / "migrations" / "0003_security_last_owner.sql",
    ]:
        cur.execute(path.read_text())
    cur.execute("SELECT version()")
    print("servidor:", cur.fetchone()[0])
    c.close()


def seed(specs):
    """specs: lista de dicts {doorbell, creator, owners:[(user,created)], members:[...]}"""
    c = conn(); c.autocommit = True
    cur = c.cursor()
    cur.execute("DELETE FROM public.doorbells")          # explícito, depth=1
    cur.execute("DELETE FROM public.doorbell_members")
    cur.execute("DELETE FROM auth.users")                # sem campainhas: livre
    for u in ALL:
        cur.execute("INSERT INTO auth.users(id,email) VALUES (%s,%s)",
                    (u, f"{u[:4]}@exemplo.invalid"))
    for s in specs:
        cur.execute(
            "INSERT INTO public.doorbells(id,owner_id,title,address_line,lat,lng) "
            "VALUES (%s,%s,%s,'Rua Exemplo, 1',0,0)",
            (s["doorbell"], s["creator"], s.get("title", "Casa")))
        # O trigger de criação já inseriu o criador como owner; upsert dos
        # listados primeiro e só depois remover não listados (a trigger da
        # 0003 bloqueia remover o último proprietário, inclusive no seed).
        for i, u in enumerate(s.get("owners", [])):
            cur.execute(
                "INSERT INTO public.doorbell_members VALUES (%s,%s,'owner',"
                "timestamptz '2026-01-01' + (%s || ' days')::interval) "
                "ON CONFLICT (doorbell_id,user_id) DO UPDATE "
                "SET role='owner', created_at=EXCLUDED.created_at",
                (s["doorbell"], u, i))
        for i, u in enumerate(s.get("members", [])):
            days = s.get("member_created", {}).get(u, 10 + i)
            cur.execute(
                "INSERT INTO public.doorbell_members VALUES (%s,%s,'member',"
                "timestamptz '2026-01-01' + (%s || ' days')::interval) "
                "ON CONFLICT (doorbell_id,user_id) DO UPDATE "
                "SET role='member', created_at=EXCLUDED.created_at",
                (s["doorbell"], u, days))
        listed = list(s.get("owners", [])) + list(s.get("members", []))
        cur.execute(
            "DELETE FROM public.doorbell_members WHERE doorbell_id=%s "
            "AND user_id <> ALL(%s::uuid[])", (s["doorbell"], listed))
    c.close()


def one(owners=(A,), members=(C,), creator=A, doorbell=D, **kw):
    seed([dict(doorbell=doorbell, creator=creator, owners=list(owners),
               members=list(members), **kw)])


def scalar(sql, params=()):
    c = conn(); c.autocommit = True
    cur = c.cursor(); cur.execute(sql, params)
    v = cur.fetchone()[0]; c.close(); return v


def owners(doorbell=D):
    c = conn(); c.autocommit = True
    cur = c.cursor()
    cur.execute("SELECT user_id::text FROM public.doorbell_members "
                "WHERE doorbell_id=%s AND role='owner' ORDER BY user_id", (doorbell,))
    v = [r[0] for r in cur.fetchall()]; c.close(); return v


def exists_doorbell(doorbell=D):
    return scalar("SELECT count(*) FROM public.doorbells WHERE id=%s", (doorbell,)) == 1


def owner_id(doorbell=D):
    return scalar("SELECT owner_id::text FROM public.doorbells WHERE id=%s", (doorbell,))


def user_exists(u):
    return scalar("SELECT count(*) FROM auth.users WHERE id=%s", (u,)) == 1


def run(sql, params=(), role=None, uid=None):
    """Executa e commita; retorna ('ok', rowcount, fetch) ou ('erro', code, msg, detail)."""
    c = conn(); cur = c.cursor()
    try:
        if role:
            cur.execute(f"SET ROLE {role}")
        if uid:
            cur.execute("SELECT set_config('app.uid', %s, false)", (uid,))
        cur.execute(sql, params)
        fetched = cur.fetchall() if cur.description else []
        n = cur.rowcount
        c.commit()
        return ("ok", n, fetched)
    except Exception as ex:
        c.rollback()
        return ("erro", ex.pgcode, str(ex).strip().splitlines()[0],
                getattr(ex.diag, "message_detail", None))
    finally:
        c.close()


def preview(u, role="service_role"):
    r = run("SELECT public.toq_account_deletion_preview(%s)", (u,), role=role)
    return r[2][0][0] if r[0] == "ok" else r


def prepare(u, role="service_role"):
    r = run("SELECT public.toq_prepare_account_deletion(%s)", (u,), role=role)
    return r[2][0][0] if r[0] == "ok" else r


def delete_account(u):
    return run("DELETE FROM auth.users WHERE id=%s", (u,))


def invariant_ok():
    return scalar(
        "SELECT count(*) FROM public.doorbells d WHERE NOT EXISTS "
        "(SELECT 1 FROM public.doorbell_members m WHERE m.doorbell_id=d.id "
        "AND m.role='owner')") == 0


def concurrent(fns):
    barrier = threading.Barrier(len(fns))
    out = [None] * len(fns)

    def wrap(i, fn):
        barrier.wait()
        out[i] = fn()
    threads = [threading.Thread(target=wrap, args=(i, f)) for i, f in enumerate(fns)]
    for t in threads: t.start()
    for t in threads: t.join()
    return out


def main():
    setup_db()

    # ---------- Preview / critério determinístico ----------
    one(owners=(A,), members=(C, E, G),
        member_created={C: 30, E: 20, G: 20})  # E e G empatam; menor user_id = G(1111) < E(eeee)
    p = preview(A)
    item = p["doorbells"][0]
    check("preview: sucessor determinístico (created_at, desempate user_id)",
          p["can_delete"] and item["action"] == "promote_and_reassign"
          and item["successor_user_id"] == G, f"{item}")
    check("preview: somente leitura (nada promovido/reatribuído)",
          owners() == [A] and owner_id() == A)

    one(owners=(A,), members=(E, C), member_created={E: 5, C: 9})
    run("DELETE FROM public.profiles WHERE id=%s", (E,))  # E inelegível: sem profile
    p = preview(A)
    check("preview: membro sem profile é inelegível, escolhe o próximo",
          p["doorbells"][0]["successor_user_id"] == C, f"{p['doorbells'][0]}")

    one(owners=(A, B), members=(C,))
    p = preview(A)
    check("preview: criador com co-proprietário -> só reatribuir owner_id",
          p["doorbells"][0]["action"] == "reassign_owner_id"
          and p["doorbells"][0]["successor_user_id"] == B, f"{p['doorbells'][0]}")
    p = preview(B)
    check("preview: co-proprietário não-criador -> nenhuma ação",
          p["doorbells"][0]["action"] == "none" and p["can_delete"])

    # ---------- Transferência + exclusão de conta ----------
    one(owners=(A,), members=(C, E))
    r = prepare(A)
    check("prepare: criador único promove elegível e reatribui owner_id",
          isinstance(r, dict) and r.get("prepared") and set(owners()) == {A, C}
          and owner_id() == C, f"owners={owners()} owner_id={owner_id()}")
    r2 = prepare(A)
    check("prepare: idempotente na repetição",
          isinstance(r2, dict) and set(owners()) == {A, C} and owner_id() == C)
    r = delete_account(A)
    check("conta do criador excluída após transferência: campainha preservada",
          r[0] == "ok" and not user_exists(A) and exists_doorbell()
          and owners() == [C]
          and scalar("SELECT count(*) FROM public.doorbell_members WHERE doorbell_id=%s", (D,)) == 2,
          f"{r} owners={owners()}")

    one(owners=(A, B), members=(C,))
    prepare(A); r = delete_account(A)
    check("criador com co-proprietário: owner_id transferido, campainha não apaga",
          r[0] == "ok" and exists_doorbell() and owners() == [B] and owner_id() == B)

    one(owners=(B,), members=(C,), creator=A)  # B único proprietário não-criador
    prepare(B); r = delete_account(B)
    check("único proprietário não-criador: promove membro, owner_id histórico fica",
          r[0] == "ok" and exists_doorbell() and owners() == [C] and owner_id() == A)

    one(owners=(A,), members=(C,))
    r = delete_account(C)
    check("membro comum exclui conta sem afetar campainha",
          r[0] == "ok" and exists_doorbell() and owners() == [A])

    # criador removido da membership, outro proprietário existe
    seed([dict(doorbell=D, creator=A, owners=[B], members=[C])])
    p = preview(A)
    check("criador sem membership: plano reatribui owner_id ao proprietário atual",
          p["doorbells"][0]["action"] == "reassign_owner_id"
          and p["doorbells"][0]["successor_user_id"] == B)
    prepare(A); r = delete_account(A)
    check("criador sem membership exclui conta sem apagar campainha",
          r[0] == "ok" and exists_doorbell() and owner_id() == B and owners() == [B])

    # ---------- Sem elegível: bloqueio sem parcial ----------
    one(owners=(A,), members=())
    p = preview(A)
    check("sem elegível: preview bloqueia e lista a campainha",
          not p["can_delete"] and p["doorbells"][0]["action"] == "blocked"
          and p["doorbells"][0]["title"] == "Casa")
    r = prepare(A)
    check("sem elegível: prepare levanta 23514 com DETAIL ids/títulos, sem alterar",
          isinstance(r, tuple) and r[1] == "23514" and D in (r[3] or "")
          and owners() == [A] and owner_id() == A, f"{r}")
    r = delete_account(A)
    check("sem elegível: exclusão direta da conta é bloqueada e sofre rollback",
          r[0] == "erro" and user_exists(A) and exists_doorbell() and owners() == [A],
          f"{r}")

    # duas campainhas: uma transferível, uma bloqueada -> nada muda
    seed([dict(doorbell=D, creator=A, owners=[A], members=[C], title="Casa"),
          dict(doorbell=D2, creator=A, owners=[A], members=[], title="Loja")])
    r = prepare(A)
    check("bloqueio numa campainha aborta a preparação inteira (sem parcial)",
          isinstance(r, tuple) and owners(D) == [A] and owner_id(D) == A
          and owners(D2) == [A], f"{r}")

    # duas campainhas transferíveis
    seed([dict(doorbell=D, creator=A, owners=[A], members=[C], title="Casa"),
          dict(doorbell=D2, creator=A, owners=[A], members=[E], title="Loja")])
    prepare(A); r = delete_account(A)
    check("duas campainhas transferidas e preservadas na exclusão da conta",
          r[0] == "ok" and owners(D) == [C] and owners(D2) == [E]
          and owner_id(D) == C and owner_id(D2) == E)

    # ---------- Última linha de defesa (sem prepare) ----------
    one(owners=(A,), members=(C,))
    r = delete_account(A)
    check("conta do criador único sem prepare: cascata bloqueada, nada apaga",
          r[0] == "erro" and user_exists(A) and exists_doorbell() and owners() == [A],
          f"{r}")
    one(owners=(B,), members=(C,), creator=A)
    r = delete_account(B)
    check("conta do único proprietário não-criador sem prepare: bloqueada",
          r[0] == "erro" and user_exists(B) and owners() == [B], f"{r}")
    one(owners=(A, B), members=(C,))
    r = delete_account(A)
    check("conta do criador com co-proprietário sem prepare: campainha NÃO apaga em cascata",
          r[0] == "erro" and user_exists(A) and exists_doorbell(), f"{r}")

    # ---------- Remoção/rebaixamento sequencial ----------
    one(owners=(A,), members=(C,))
    r = run("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s",
            (D, A), role="authenticated", uid=A)
    check("sequencial RLS: último proprietário não sai (0 linhas)",
          r[0] == "ok" and r[1] == 0 and owners() == [A], f"{r}")
    r = run("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s", (D, A))
    check("sequencial direto: DELETE do último proprietário levanta 23514",
          r[0] == "erro" and r[1] == "23514" and owners() == [A], f"{r}")
    r = run("UPDATE public.doorbell_members SET role='member' "
            "WHERE doorbell_id=%s AND user_id=%s", (D, A))
    check("rebaixamento owner->member do último proprietário bloqueado",
          r[0] == "erro" and r[1] == "23514" and owners() == [A], f"{r}")
    r = run("UPDATE public.doorbell_members SET role='member' "
            "WHERE doorbell_id=%s AND user_id=%s", (D, A), role="authenticated", uid=A)
    check("rebaixamento via authenticated: sem policy de UPDATE (0 linhas)",
          r[0] == "ok" and r[1] == 0 and owners() == [A], f"{r}")
    one(owners=(A, B), members=(C,))
    r = run("UPDATE public.doorbell_members SET role='member' "
            "WHERE doorbell_id=%s AND user_id=%s", (D, B))
    check("rebaixamento com co-proprietário é permitido",
          r[0] == "ok" and owners() == [A], f"{r}")
    one(owners=(A,), members=(C,))
    r = run("DELETE FROM public.doorbells WHERE id=%s", (D,),
            role="authenticated", uid=A)
    check("exclusão explícita da campainha pelo proprietário continua permitida",
          r[0] == "ok" and r[1] == 1 and not exists_doorbell(), f"{r}")

    # ---------- owner_id imutável fora da transferência ----------
    one(owners=(A, B), members=(C,))
    r = run("UPDATE public.doorbells SET owner_id=%s WHERE id=%s", (B, D),
            role="authenticated", uid=A)
    check("owner_id: UPDATE por authenticated bloqueado", r[0] == "erro" and owner_id() == A)
    c = conn(); cur = c.cursor()
    try:
        cur.execute("SET ROLE service_role")
        cur.execute("SELECT set_config('toq.owner_id_transfer','on',false)")
        cur.execute("UPDATE public.doorbells SET owner_id=%s WHERE id=%s", (B, D))
        c.commit(); r = ("ok",)
    except Exception as ex:
        c.rollback(); r = ("erro", ex.pgcode)
    c.close()
    check("owner_id: service_role (mesmo com GUC ligado) continua bloqueado",
          r[0] == "erro" and owner_id() == A, f"{r}")
    c = conn(); cur = c.cursor()
    try:
        cur.execute("SET ROLE authenticated")
        cur.execute("SELECT set_config('app.uid',%s,false)", (A,))
        cur.execute("SELECT set_config('toq.owner_id_transfer','on',false)")
        cur.execute("UPDATE public.doorbells SET owner_id=%s WHERE id=%s", (B, D))
        c.commit(); r = ("ok",)
    except Exception as ex:
        c.rollback(); r = ("erro", ex.pgcode)
    c.close()
    check("owner_id: authenticated (mesmo com GUC ligado) continua bloqueado",
          r[0] == "erro" and owner_id() == A, f"{r}")

    # ---------- Autorização das funções ----------
    one(owners=(A,), members=(C,))
    for role in ("authenticated", "anon"):
        r = run("SELECT public.toq_prepare_account_deletion(%s)", (A,),
                role=role, uid=A if role == "authenticated" else None)
        check(f"prepare não executável por {role}", r[0] == "erro" and owners() == [A], f"{r}")
        r = run("SELECT public.toq_account_deletion_preview(%s)", (A,),
                role=role, uid=A if role == "authenticated" else None)
        check(f"preview não executável por {role}", r[0] == "erro", f"{r}")
    r = prepare(F)  # conta existe, sem campainhas
    check("prepare de conta sem campainhas: can_delete, sem ação",
          isinstance(r, dict) and r["can_delete"] and r["doorbells"] == [])
    r = run("SELECT public.toq_prepare_account_deletion(%s)",
            ("99999999-0000-0000-0000-000000000099",), role="service_role")
    check("prepare de conta inexistente levanta P0002",
          r[0] == "erro" and r[1] == "P0002", f"{r}")

    # preparação pendente exclui sucessor; cancelar restaura elegibilidade
    one(owners=(A, B), members=(C,))
    prepare(A)  # owner_id -> B, A registrado como preparação pendente
    p = preview(B)
    check("quem preparou exclusão não é sucessor de outra conta",
          p["doorbells"][0]["successor_user_id"] == C
          and p["doorbells"][0]["action"] == "promote_and_reassign",
          f"{p['doorbells'][0]}")
    r = run("SELECT public.toq_cancel_account_deletion_preparation(%s)", (A,),
            role="service_role")
    p = preview(B)
    check("cancelar preparação restaura elegibilidade como sucessor",
          r[2][0][0] is True
          and p["doorbells"][0]["successor_user_id"] == A
          and p["doorbells"][0]["action"] == "reassign_owner_id",
          f"{p['doorbells'][0]}")
    r = run("SELECT public.toq_cancel_account_deletion_preparation(%s)", (A,),
            role="authenticated", uid=A)
    check("cancelar preparação não executável por authenticated", r[0] == "erro")

    # ---------- Rollback / falha durante transferência ----------
    one(owners=(A,), members=(C,))
    c = conn(); cur = c.cursor()
    cur.execute("SET ROLE service_role")
    cur.execute("SELECT public.toq_prepare_account_deletion(%s)", (A,))
    c.rollback(); c.close()
    check("rollback após prepare na mesma transação desfaz transferência",
          owners() == [A] and owner_id() == A)

    # ---------- Concorrência ----------
    ok = 0
    for _ in range(3):
        one(owners=(A, B), members=(C,))
        out = concurrent([
            lambda: run("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s",
                        (D, A), role="authenticated", uid=A),
            lambda: run("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s",
                        (D, B), role="authenticated", uid=B),
        ])
        if len(owners()) == 1 and invariant_ok():
            ok += 1
    check("concorrente: dois proprietários saindo -> resta exatamente 1 (3/3)",
          ok == 3, f"ok={ok}/3")

    # dois proprietários preparando exclusão de conta ao mesmo tempo
    one(owners=(A, B), members=(C,))
    out = concurrent([lambda: prepare(A), lambda: prepare(B)])
    check("concorrente: dois prepare simultâneos sem órfã nem erro fatal",
          invariant_ok() and exists_doorbell(), f"{out}")
    r1 = delete_account(A)
    r2 = delete_account(B)  # B pode ter virado último: deve bloquear ou já ter sucessor
    state_ok = invariant_ok() and exists_doorbell() and len(owners()) >= 1
    if user_exists(B):
        prepare(B); delete_account(B)
    check("dois proprietários excluindo contas: sem ping-pong, sucessor final é o membro",
          state_ok and not user_exists(A) and not user_exists(B)
          and exists_doorbell() and owners() == [C] and owner_id() == C,
          f"r1={r1[0]} r2={r2[0]} owners={owners()} owner_id={owner_id()}")

    # transferência x remoção do membro elegível
    outcomes = []
    for _ in range(3):
        one(owners=(A,), members=(C,))
        out = concurrent([
            lambda: prepare(A),
            lambda: run("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s",
                        (D, C), role="authenticated", uid=A),
        ])
        outcomes.append((str(out[0])[:40], str(out[1])[:40], owners()))
        assert invariant_ok() and exists_doorbell() and len(owners()) >= 1
    check("concorrente: transferência x remoção do elegível mantém invariante (3/3)",
          True, f"{outcomes}")

    # transferência x exclusão da campainha
    outcomes = []
    for _ in range(3):
        one(owners=(A,), members=(C,))
        out = concurrent([
            lambda: prepare(A),
            lambda: run("DELETE FROM public.doorbells WHERE id=%s", (D,),
                        role="authenticated", uid=A),
        ])
        outcomes.append((str(out[0])[:40], str(out[1])[:40],
                         exists_doorbell(), owners() if exists_doorbell() else []))
        assert invariant_ok()
        if exists_doorbell():
            assert len(owners()) >= 1
    check("concorrente: transferência x exclusão da campainha sem órfã (3/3)",
          True, f"{outcomes}")

    # exclusão da campainha x saída de proprietário (deadlock histórico 40P01)
    outcomes = []
    for _ in range(3):
        one(owners=(A, B), members=(C,))
        out = concurrent([
            lambda: run("DELETE FROM public.doorbells WHERE id=%s", (D,),
                        role="authenticated", uid=A),
            lambda: run("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s",
                        (D, B), role="authenticated", uid=B),
        ])
        outcomes.append((out[0][0], out[1][0], exists_doorbell()))
        assert invariant_ok()
    check("concorrente: excluir campainha x sair mantém invariante (deadlock aborta sem parcial)",
          True, f"{outcomes}")

    # ---------- Regressão RLS / F1 ----------
    one(owners=(A,), members=(C,))
    r = run("SELECT count(*) FROM public.doorbells WHERE id=%s", (D,),
            role="authenticated", uid=F)
    check("RLS: não-membro não lê a campainha", r[2][0][0] == 0)
    r = run("SELECT count(*) FROM public.doorbells WHERE id=%s", (D,),
            role="authenticated", uid=C)
    check("RLS: membro lê a campainha", r[2][0][0] == 1)
    # F1 Opção 2: INSERT sem RETURNING, SELECT separado após trigger
    seed([])
    new_id = "dddddddd-0000-0000-0000-000000000099"
    r = run("INSERT INTO public.doorbells(id,owner_id,title,address_line,lat,lng) "
            "VALUES (%s,%s,'Nova','Rua X, 2',0,0)", (new_id, A),
            role="authenticated", uid=A)
    r2 = run("SELECT count(*) FROM public.doorbells WHERE id=%s", (new_id,),
             role="authenticated", uid=A)
    check("F1: INSERT sem .select() + SELECT separado funciona",
          r[0] == "ok" and r2[2][0][0] == 1 and owners(new_id) == [A])
    # criador removido não lê só por owner_id
    seed([dict(doorbell=D, creator=A, owners=[B], members=[C])])
    r = run("SELECT count(*) FROM public.doorbells WHERE id=%s", (D,),
            role="authenticated", uid=A)
    check("criador removido não lê a campainha apenas por owner_id",
          r[2][0][0] == 0 and owner_id() == A)

    # ---------- Reaplicação + integridade ----------
    c = conn(); c.autocommit = True
    try:
        c.cursor().execute(
            (ROOT / "supabase/migrations/0003_security_last_owner.sql").read_text())
        r = ("ok",)
    except Exception as ex:
        r = ("erro", ex.pgcode, str(ex)[:120])
    c.close()
    check("reaplicação da candidata sobre o mesmo estado sem erro", r[0] == "ok", f"{r}")
    check("integridade referencial final: nenhuma campainha sem proprietário",
          invariant_ok())
    check("permissões: funções de trigger sem EXECUTE para papéis da API",
          scalar("SELECT count(*) FROM information_schema.routine_privileges "
                 "WHERE routine_schema='private' AND grantee IN "
                 "('anon','authenticated','service_role','PUBLIC') AND "
                 "routine_name IN ('prevent_last_owner_removal',"
                 "'prevent_last_owner_demotion','prevent_doorbell_cascade_delete',"
                 "'account_deletion_plan')") == 0)

    passed = sum(1 for _, ok_ in results if ok_)
    print(f"\n{passed}/{len(results)} PASS")
    raise SystemExit(0 if passed == len(results) else 1)


if __name__ == "__main__":
    main()
