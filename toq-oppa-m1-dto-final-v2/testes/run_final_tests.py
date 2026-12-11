#!/usr/bin/env python3
"""Rodada FINAL da candidata 0003 — PostgreSQL ISOLADO (socket Unix).

Complementa run_tests.py (suíte existente) com:
  * concorrência repetida (N>=10 nos cenários críticos) e contagem de
    40P01/40001, rollback e invariante >=1 proprietário;
  * ciclo de preparação abandonada/cancelamento (Admin API simulada
    por mock local — NÃO é Supabase real);
  * auditoria de segurança das 8 funções (catálogo + tentativas reais
    como anon/authenticated/service_role no cluster isolado).

Reproduzível do pacote:
  PG_BIN=/caminho/postgresql-17.12/bin bash testes/setup_cluster.sh
  PGSOCK=/tmp/toq-0003-final-sock PGPORT=54433 python3 testes/run_final_tests.py
Exit 0 somente se todos os checks passarem. Dados fictícios.
"""
import collections
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import run_tests as t  # noqa: E402

A, B, C, E, F, G, D, D2 = t.A, t.B, t.C, t.E, t.F, t.G, t.D, t.D2
check, one, seed, run, scalar = t.check, t.one, t.seed, t.run, t.scalar
owners, owner_id, exists_doorbell = t.owners, t.owner_id, t.exists_doorbell
preview, prepare, delete_account = t.preview, t.prepare, t.delete_account
concurrent, invariant_ok, user_exists = t.concurrent, t.invariant_ok, t.user_exists

N = int(os.environ.get("REPETICOES", "12"))
codes = collections.Counter()


def note(out):
    for r in out:
        if isinstance(r, tuple) and r and r[0] == "erro":
            codes[r[1]] += 1
    return out


def repeat(name, setup, fns, verify):
    ok = 0
    details = []
    for _ in range(N):
        setup()
        out = note(concurrent(fns()))
        good, detail = verify(out)
        ok += bool(good)
        details.append(detail)
    check(f"{name} ({ok}/{N})", ok == N,
          f"exemplo={details[0]} codigos_erro_acumulados={dict(codes)}")


def main():
    t.setup_db()
    print(f"repetições por cenário crítico: N={N}")

    # ============ CONCORRÊNCIA REPETIDA ============
    # 1. Dois proprietários saindo ao mesmo tempo (clássico)
    repeat("conc: dois proprietários saindo -> resta exatamente 1",
           lambda: one(owners=(A, B), members=(C,)),
           lambda: [lambda: run("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s", (D, A)),
                    lambda: run("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s", (D, B))],
           lambda out: (len(owners()) == 1 and invariant_ok(), owners()))

    # 2. Exclusão de proprietário x preparação de exclusão de conta
    repeat("conc: remover co-proprietário x prepare do criador",
           lambda: one(owners=(A, B), members=(C,)),
           lambda: [lambda: prepare(A),
                    lambda: run("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s", (D, B))],
           lambda out: (exists_doorbell() and len(owners()) >= 1 and invariant_ok(),
                        (out, owners(), owner_id())))

    # 3. Dois proprietários preparando exclusão de conta
    repeat("conc: dois prepare simultâneos sem órfã",
           lambda: one(owners=(A, B), members=(C,)),
           lambda: [lambda: prepare(A), lambda: prepare(B)],
           lambda out: (exists_doorbell() and len(owners()) >= 1 and invariant_ok()
                        and C in owners(), (owners(), owner_id())))

    # 4. Transferência x remoção do membro elegível (único)
    def verify4(out):
        # Se o elegível foi removido após a promoção, excluir a conta
        # do solicitante TEM de bloquear (nunca órfã).
        r = delete_account(A)
        return (invariant_ok() and (not exists_doorbell() or len(owners()) >= 1)
                and (r[0] == "erro" or (exists_doorbell() and len(owners()) >= 1)),
                (out, r, owners()))
    repeat("conc: prepare x remoção do elegível; conta só exclui sem órfã",
           lambda: one(owners=(A,), members=(C,)),
           lambda: [lambda: prepare(A),
                    lambda: run("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s", (D, C))],
           verify4)

    # 5. Transferência x exclusão explícita da campainha
    repeat("conc: prepare x exclusão explícita da campainha",
           lambda: one(owners=(A,), members=(C,)),
           lambda: [lambda: prepare(A),
                    lambda: run("DELETE FROM public.doorbells WHERE id=%s", (D,))],
           lambda out: (invariant_ok(), (out, exists_doorbell(), owners() if exists_doorbell() else [])))

    # 6. Rebaixamento de proprietário x preparação
    repeat("conc: rebaixar co-proprietário x prepare do criador",
           lambda: one(owners=(A, B), members=(C,)),
           lambda: [lambda: prepare(A),
                    lambda: run("UPDATE public.doorbell_members SET role='member' WHERE doorbell_id=%s AND user_id=%s", (D, B))],
           lambda out: (exists_doorbell() and len(owners()) >= 1 and invariant_ok(),
                        (out, owners())))

    # 7. Exclusão da conta do criador (fora do fluxo) x saída de outro proprietário
    repeat("conc: conta do criador sem prepare x saída do co-proprietário",
           lambda: one(owners=(A, B), members=(C,)),
           lambda: [lambda: delete_account(A),
                    lambda: run("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s", (D, B))],
           lambda out: (exists_doorbell() and user_exists(A) and len(owners()) >= 1
                        and invariant_ok(), (out, owners())))

    # 8. Múltiplas campainhas: A e B proprietários de D e D2, prepares cruzados
    def setup8():
        seed([dict(doorbell=D, creator=A, owners=[A, B], members=[C], title="Casa"),
              dict(doorbell=D2, creator=B, owners=[B, A], members=[E], title="Loja")])
    repeat("conc: múltiplas campainhas, prepare A x prepare B",
           setup8,
           lambda: [lambda: prepare(A), lambda: prepare(B)],
           lambda out: (invariant_ok() and len(owners(D)) >= 1 and len(owners(D2)) >= 1,
                        (owners(D), owners(D2), owner_id(D), owner_id(D2))))

    # 9. Exclusão explícita da campainha x saída do proprietário (deadlock residual)
    repeat("conc: excluir campainha x sair do proprietário (invariante)",
           lambda: one(owners=(A, B), members=(C,)),
           lambda: [lambda: run("DELETE FROM public.doorbells WHERE id=%s", (D,)),
                    lambda: run("DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s", (D, B))],
           lambda out: (invariant_ok(), out))

    print(f"códigos de erro observados na concorrência: {dict(codes)}")

    # ============ PREPARAÇÃO ABANDONADA / CANCELAMENTO ============
    # Admin API simulada por mock local (não é Supabase real).
    def admin_delete(u, succeed=True):
        return delete_account(u) if succeed else ("erro", "mock_admin_api", "falha simulada", None)

    one(owners=(A,), members=(C, E))
    prepare(A)
    r = admin_delete(A, succeed=True)
    check("ciclo: prepare + Admin API (mock) ok -> conta some, campainha fica com sucessor",
          r[0] == "ok" and not user_exists(A) and owners() == [C] and invariant_ok())

    one(owners=(A,), members=(C, E))
    prepare(A)
    r = admin_delete(A, succeed=False)
    check("ciclo: prepare + falha Admin API (mock) -> co-propriedade, sem perda de acesso",
          r[0] == "erro" and user_exists(A) and set(owners()) == {A, C}
          and owner_id() == C and invariant_ok())
    r = prepare(A)  # repetição após falha
    r2 = admin_delete(A, succeed=True)
    check("ciclo: repetição após falha conclui sem órfã",
          isinstance(r, dict) and r2[0] == "ok" and owners() == [C])

    one(owners=(A,), members=(C,))
    prepare(A)
    r1 = run("SELECT public.toq_cancel_account_deletion_preparation(%s)", (A,), role="service_role")
    r2 = run("SELECT public.toq_cancel_account_deletion_preparation(%s)", (A,), role="service_role")
    check("ciclo: cancelar retorna true; repetir cancelar retorna false (idempotente)",
          r1[2][0][0] is True and r2[2][0][0] is False, f"{r1} {r2}")
    check("ciclo: cancelamento NÃO desfaz transferência já confirmada",
          set(owners()) == {A, C} and owner_id() == C and invariant_ok())

    # Duas preparações concorrentes do mesmo usuário
    repeat("conc: duas preparações do mesmo usuário (idempotente)",
           lambda: one(owners=(A,), members=(C,)),
           lambda: [lambda: prepare(A), lambda: prepare(A)],
           lambda out: (set(owners()) == {A, C} and owner_id() == C and invariant_ok(), out))

    # Usuário com preparação pendente não é sucessor; após cancelar, volta a ser
    seed([dict(doorbell=D, creator=A, owners=[A], members=[C, E], title="Casa"),
          dict(doorbell=D2, creator=C, owners=[C], members=[G], title="Loja")])
    prepare(C)  # C com preparação pendente
    p = preview(A)
    succ = [i for i in p["doorbells"] if i["doorbell_id"] == D][0]["successor_user_id"]
    check("ciclo: usuário com preparação pendente não é escolhido sucessor",
          succ == E, f"sucessor={succ}")
    run("SELECT public.toq_cancel_account_deletion_preparation(%s)", (C,), role="service_role")
    p = preview(A)
    succ = [i for i in p["doorbells"] if i["doorbell_id"] == D][0]["successor_user_id"]
    check("ciclo: após cancelar, volta a ser elegível a sucessor", succ == C, f"sucessor={succ}")

    # Interrupção antes do commit da preparação (rollback) e recuperação
    one(owners=(A,), members=(C,))
    c = t.conn(); cur = c.cursor()
    cur.execute("SET ROLE service_role")
    cur.execute("SELECT public.toq_prepare_account_deletion(%s)", (A,))
    c.rollback(); c.close()  # processo "morre" antes do commit
    check("ciclo: interrupção pré-commit desfaz tudo (sem parcial)",
          owners() == [A] and owner_id() == A and invariant_ok())
    prepare(A); r = admin_delete(A, succeed=True)
    check("ciclo: recuperação após interrupção conclui o fluxo",
          r[0] == "ok" and owners() == [C])

    # Interrupção após commit da preparação, antes da Admin API
    one(owners=(A,), members=(C,))
    prepare(A)  # commit; processo "morre" aqui
    check("ciclo: interrupção pós-prepare mantém acesso e invariante",
          user_exists(A) and set(owners()) == {A, C} and invariant_ok())
    r = admin_delete(A, succeed=True)
    check("ciclo: retomada pós-interrupção exclui conta sem órfã",
          r[0] == "ok" and owners() == [C])

    # ============ AUDITORIA DE SEGURANÇA ============
    fns = ["prevent_last_owner_removal", "prevent_last_owner_demotion",
           "prevent_doorbell_cascade_delete", "prevent_owner_id_change",
           "account_deletion_plan"]
    rows = scalar(
        "SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace "
        "WHERE n.nspname='private' AND p.proname = ANY(%s) AND p.prosecdef "
        "AND position('search_path=' in coalesce(p.proconfig::text,'')) > 0", (fns,))
    check("auditoria: 5 funções private SECURITY DEFINER com search_path vazio",
          rows == 5, f"count={rows}")
    rows = scalar(
        "SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace "
        "WHERE n.nspname='public' AND p.proname IN "
        "('toq_account_deletion_preview','toq_prepare_account_deletion',"
        "'toq_cancel_account_deletion_preparation') AND p.prosecdef "
        "AND position('search_path=' in coalesce(p.proconfig::text,'')) > 0")
    check("auditoria: 3 RPCs public SECURITY DEFINER com search_path vazio",
          rows == 3, f"count={rows}")

    one(owners=(A,), members=(C,))
    for role in ("anon", "authenticated"):
        for fn, arg in [("toq_account_deletion_preview", A),
                        ("toq_prepare_account_deletion", A),
                        ("toq_cancel_account_deletion_preparation", A)]:
            r = run(f"SELECT public.{fn}(%s)", (arg,), role=role, uid=A if role == "authenticated" else None)
            check(f"auditoria: {role} negado em {fn} (42501)",
                  r[0] == "erro" and r[1] == "42501", f"{r}")
    check("auditoria: tentativas negadas não alteraram nada",
          owners() == [A] and owner_id() == A)

    for role in ("anon", "authenticated", "service_role"):
        r = run("SELECT count(*) FROM private.account_deletion_preparations", role=role)
        check(f"auditoria: tabela private inacessível para {role}",
              r[0] == "erro" and r[1] == "42501", f"{r}")
        r = run("SELECT private.account_deletion_plan(%s)", (A,), role=role)
        check(f"auditoria: função private inacessível para {role}",
              r[0] == "erro" and r[1] == "42501", f"{r}")

    # owner_id fora da transferência autorizada
    r = run("UPDATE public.doorbells SET owner_id=%s WHERE id=%s", (C, D))
    check("auditoria: UPDATE direto de owner_id bloqueado", r[0] == "erro" and owner_id() == A, f"{r}")
    r = run("SELECT set_config('app.transfer','1',false)")
    c = t.conn(); cur = c.cursor()
    try:
        cur.execute("SELECT set_config('toq.transfer_authorized','true',false)")
        cur.execute("UPDATE public.doorbells SET owner_id=%s WHERE id=%s", (C, D))
        c.commit(); r = ("ok",)
    except Exception as ex:
        c.rollback(); r = ("erro", ex.pgcode)
    c.close()
    check("auditoria: GUC não autoriza troca de owner_id", r[0] == "erro" and owner_id() == A, f"{r}")

    # Autorização de uso único: txid errado não consome nem autoriza
    run("INSERT INTO private.owner_id_transfer_authorizations VALUES (%s,%s,%s,999999999)",
        (D, A, C))
    r = run("UPDATE public.doorbells SET owner_id=%s WHERE id=%s", (C, D))
    check("auditoria: autorização com txid errado não autoriza owner_id",
          r[0] == "erro" and owner_id() == A, f"{r}")
    run("DELETE FROM private.owner_id_transfer_authorizations")
    # Autorização correta mas novo owner_id não é proprietário
    c = t.conn(); cur = c.cursor()
    try:
        cur.execute("INSERT INTO private.owner_id_transfer_authorizations "
                    "VALUES (%s,%s,%s,txid_current())", (D, A, C))
        cur.execute("UPDATE public.doorbells SET owner_id=%s WHERE id=%s", (C, D))
        c.commit(); r = ("ok",)
    except Exception as ex:
        c.rollback(); r = ("erro", ex.pgcode, str(ex).strip().splitlines()[0])
    c.close()
    check("auditoria: autorização válida mas sucessor não-proprietário é bloqueada",
          r[0] == "erro" and owner_id() == A, f"{r}")

    # Exclusão explícita: proprietário pode, membro comum não (RLS)
    one(owners=(A,), members=(C,))
    r = run("DELETE FROM public.doorbells WHERE id=%s", (D,), role="authenticated", uid=C)
    check("auditoria: membro comum não exclui campainha (RLS, 0 linhas)",
          r[0] == "ok" and r[1] == 0 and exists_doorbell(), f"{r}")
    r = run("DELETE FROM public.doorbells WHERE id=%s", (D,), role="authenticated", uid=A)
    check("auditoria: proprietário exclui campainha explicitamente (RLS)",
          r[0] == "ok" and r[1] == 1 and not exists_doorbell(), f"{r}")

    check("integridade final: nenhuma campainha sem proprietário", invariant_ok())
    passed = sum(1 for _, ok_ in t.results if ok_)
    print(f"\n{passed}/{len(t.results)} PASS")
    raise SystemExit(0 if passed == len(t.results) else 1)


if __name__ == "__main__":
    main()
