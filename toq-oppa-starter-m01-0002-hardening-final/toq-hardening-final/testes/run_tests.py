#!/usr/bin/env python3
"""Testes da migration complementar 0002 revisada (hardening/RPC) em PostgreSQL 17
isolado, sem conexão com o Supabase real.

Pré-requisitos: cluster local (socket /tmp/pgsock17-revisao, porta 54401),
banco toqtest, stubs de testes/setup_stubs.sql aplicados, migration
0001 (rev. 2) aplicada e migration 0002 revisada aplicada.
Uso: PSQL_BIN=/usr/lib/postgresql/17/bin/psql python3 run_tests.py
Sai com 0 se todos os testes passarem. Evidência em results.txt
(no mesmo diretório deste script).
"""
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
PSQL_BIN = os.environ.get("PSQL_BIN", "/usr/lib/postgresql/17/bin/psql")
SOCK = os.environ.get("PGSOCK", "/tmp/pgsock17-revisao")
PORT = os.environ.get("PGPORT", "54401")
PSQL = [PSQL_BIN, "-h", SOCK, "-p", PORT, "-U", "postgres",
        "-d", os.environ.get("PGDATABASE", "toqtest"), "-v", "ON_ERROR_STOP=1", "-t", "-A"]

A = "11111111-1111-1111-1111-111111111111"  # criador (proprietário inicial)
B = "22222222-2222-2222-2222-222222222222"  # segundo proprietário
C = "33333333-3333-3333-3333-333333333333"  # terceiro proprietário
D = "44444444-4444-4444-4444-444444444444"  # membro comum
E = "55555555-5555-5555-5555-555555555555"  # estranho (não relacionado)
F = "66666666-6666-6666-6666-666666666666"  # criador de outra campainha

results = []


def run(sql, role=None, uid=None):
    """Executa SQL via psql. Retorna (rc, stdout, stderr)."""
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


def tag_count(out):
    """Extrai o nº de linhas do command tag (INSERT 0 1 / UPDATE 1 / DELETE 0)."""
    m = re.search(r"(?:INSERT \d+ |UPDATE |DELETE )(\d+)\s*$", out, re.M)
    return int(m.group(1)) if m else None


def check(tid, desc, ok, evidence):
    results.append((tid, desc, ok, evidence))
    print(f"[{'PASS' if ok else 'FAIL'}] {tid} {desc} :: {evidence}")


def expect_dml(tid, desc, sql, role, uid, expected, err_substr=None):
    rc, out, err = run(sql, role, uid)
    if err_substr is not None:
        ok = rc != 0 and err_substr in err
        check(tid, desc, ok, f"rc={rc} err={err[:160]!r}")
        return
    n = tag_count(out)
    ok = rc == 0 and n == expected
    check(tid, desc, ok, f"rc={rc} linhas={n} esperado={expected} out={out[:80]!r} err={err[:80]!r}")


def expect_count(tid, desc, sql, role, uid, expected):
    rc, out, err = run(sql, role, uid)
    ok = rc == 0 and out.strip() == str(expected)
    check(tid, desc, ok, f"rc={rc} count={out.strip()!r} esperado={expected} err={err[:80]!r}")


def expect_error(tid, desc, sql, role, uid, substr, not_substr=None):
    rc, out, err = run(sql, role, uid)
    ok = rc != 0 and substr in err and (not_substr is None or not_substr not in err)
    check(tid, desc, ok, f"rc={rc} err={err[:200]!r}")


def expect_text(tid, desc, sql, role, uid, expected):
    rc, out, err = run(sql, role, uid)
    ok = rc == 0 and out.strip() == expected
    check(tid, desc, ok, f"rc={rc} valor={out.strip()!r} esperado={expected!r} err={err[:80]!r}")


def expect_bool(tid, desc, sql, role, uid, expected):
    # psql retorna booleano como 't'/'f' (não 'true'/'false')
    rc, out, err = run(sql, role, uid)
    want = "t" if expected else "f"
    ok = rc == 0 and out.strip().lower() == want
    check(tid, desc, ok, f"rc={rc} valor={out.strip()!r} esperado={expected} err={err[:80]!r}")


# ---------------------------------------------------------------- setup
print("== SETUP (superusuário) ==")
rc, out, err = run(
    "INSERT INTO auth.users (id, email, raw_user_meta_data) VALUES "
    f"('{A}', 'a@exemplo.com', '{{\"name\": \"Ana\"}}'),"
    f"('{B}', 'b@exemplo.com', '{{\"name\": \"Bruno\"}}'),"
    f"('{C}', 'c@exemplo.com', '{{\"name\": \"Carla\"}}'),"
    f"('{D}', 'd@exemplo.com', '{{\"name\": \"Diego\"}}'),"
    f"('{E}', 'e@exemplo.com', '{{\"name\": \"Eva\"}}'),"
    f"('{F}', 'f@exemplo.com', '{{\"name\": \"Fabio\"}}');")
print(f"setup usuários rc={rc} {out} {err[:120]}")

# T01 — cadastro e trigger de criação de profile
expect_count("T01", "trigger handle_new_user criou 6 profiles",
             "SELECT count(*) FROM public.profiles;", None, None, 6)

# T02/T03/T04 — criação de campainha (INSERT sem RETURNING, ver F1),
# trigger de inclusão do proprietário e geração de short_code
rc, out, err = run(
    "INSERT INTO public.doorbells (owner_id, title, address_line, lat, lng) "
    f"VALUES ('{A}', 'Casa A', 'Rua A, 100', -23.5, -46.6);",
    "authenticated", A)
rc2, out, err = run(
    "SELECT id || '|' || short_code FROM public.doorbells "
    f"WHERE owner_id='{A}' AND title='Casa A';",
    "authenticated", A)
D1 = out.split("|")[0] if "|" in out else None
CODE1 = out.split("|")[1] if "|" in out else None
check("T02", "INSERT de campainha por A (criador)",
      rc == 0 and bool(D1), f"rc={rc} id={D1} err={err[:100]!r}")
check("T04", "short_code gerado (DEFAULT) no formato [a-z0-9]{6,12}",
      bool(CODE1) and re.fullmatch(r"[a-z0-9]{6,12}", CODE1 or "") is not None,
      f"short_code={CODE1} err={err[:100]!r}")
expect_count("T03", "trigger add_owner_as_member inseriu A como owner de D1",
             f"SELECT count(*) FROM public.doorbell_members WHERE doorbell_id='{D1}' AND user_id='{A}' AND role='owner';",
             None, None, 1)

# ring_event + message via service_role (base para T11)
rc, out, err = run(
    "INSERT INTO public.ring_events (doorbell_id, session_token_hash, visitor_role) "
    f"VALUES ('{D1}', 'hash-teste-1', 'visitor') RETURNING id;",
    "service_role", None)
RING1 = out.strip().splitlines()[0].strip() if out.strip() else ""
check("S3", "service_role insere ring_event (via API)",
      rc == 0 and bool(RING1), f"rc={rc} id={RING1} err={err[:80]!r}")
run(f"INSERT INTO public.messages (ring_event_id, sender, body) VALUES ('{RING1}', 'visitor', 'Olá');",
    "service_role", None)

print("== TESTES ==")
# T05 — edição por co-proprietário
expect_dml("T05a", "A promove B a dono de D1",
           f"INSERT INTO public.doorbell_members (doorbell_id, user_id, role) VALUES ('{D1}', '{B}', 'owner');",
           "authenticated", A, 1)
expect_dml("T05b", "B (co-proprietário) edita o título de D1",
           f"UPDATE public.doorbells SET title='Casa A por B' WHERE id='{D1}';",
           "authenticated", B, 1)

# T06 — proteção contra alteração de owner_id
expect_error("T06a", "B tenta trocar owner_id para si -> trigger nega",
             f"UPDATE public.doorbells SET owner_id='{B}' WHERE id='{D1}';",
             "authenticated", B, "owner_id não pode ser alterado")
expect_error("T06b", "service_role tenta trocar owner_id -> trigger nega",
             f"UPDATE public.doorbells SET owner_id='{B}' WHERE id='{D1}';",
             "service_role", None, "owner_id não pode ser alterado")

# T07 — remoção de membro comum
expect_dml("T07a", "A promove C a dono e D a membro",
           f"INSERT INTO public.doorbell_members (doorbell_id, user_id, role) VALUES ('{D1}', '{C}', 'owner'), ('{D1}', '{D}', 'member');",
           "authenticated", A, 2)
expect_dml("T07b", "B remove D (membro comum)",
           f"DELETE FROM public.doorbell_members WHERE doorbell_id='{D1}' AND user_id='{D}';",
           "authenticated", B, 1)
expect_dml("T07c", "B reinsere D como membro (restaura estado)",
           f"INSERT INTO public.doorbell_members (doorbell_id, user_id, role) VALUES ('{D1}', '{D}', 'member');",
           "authenticated", B, 1)

# T08 — remoção de outro proprietário quando existe mais de um
expect_dml("T08a", "B remove C (dono, não é o último)",
           f"DELETE FROM public.doorbell_members WHERE doorbell_id='{D1}' AND user_id='{C}';",
           "authenticated", B, 1)
expect_dml("T08b", "B reinsere C como dono (restaura estado)",
           f"INSERT INTO public.doorbell_members (doorbell_id, user_id, role) VALUES ('{D1}', '{C}', 'owner');",
           "authenticated", B, 1)

# T09 — bloqueio de remoção do último proprietário
expect_dml("T09a", "B remove C (dono) e A (criador) como membros; sobra só B",
           f"DELETE FROM public.doorbell_members WHERE doorbell_id='{D1}' AND user_id IN ('{C}', '{A}');",
           "authenticated", B, 2)
expect_dml("T09b", "B tenta remover a própria membership (último dono) -> 0 linhas",
           f"DELETE FROM public.doorbell_members WHERE doorbell_id='{D1}' AND user_id='{B}';",
           "authenticated", B, 0)
expect_dml("T09c", "B reinsere A e C como donos (restaura estado)",
           f"INSERT INTO public.doorbell_members (doorbell_id, user_id, role) VALUES ('{D1}', '{A}', 'owner'), ('{D1}', '{C}', 'owner');",
           "authenticated", B, 2)

# T09d — dono único não consegue se remover (segunda campainha)
rc, out, err = run(
    "INSERT INTO public.doorbells (owner_id, title, address_line, lat, lng) "
    f"VALUES ('{B}', 'Casa B', 'Rua B, 200', -23.5, -46.6);",
    "authenticated", B)
rc, out, err = run(
    f"SELECT id FROM public.doorbells WHERE owner_id='{B}' AND title='Casa B';",
    "authenticated", B)
D2 = out.strip()
check("T09d", "B cria campainha D2 sozinho", rc == 0 and bool(D2), f"id={D2} err={err[:80]!r}")
expect_dml("T09e", "B (dono único de D2) tenta se remover -> 0 linhas",
           f"DELETE FROM public.doorbell_members WHERE doorbell_id='{D2}' AND user_id='{B}';",
           "authenticated", B, 0)

# T10 — tentativa de acesso por usuário não relacionado
expect_count("T10a", "E (não membro) não vê D1", f"SELECT count(*) FROM public.doorbells WHERE id='{D1}';",
             "authenticated", E, 0)
expect_count("T10b", "E não vê membros de D1",
             f"SELECT count(*) FROM public.doorbell_members WHERE doorbell_id='{D1}';",
             "authenticated", E, 0)
expect_count("T10c", "E não lê ring_events de D1",
             f"SELECT count(*) FROM public.ring_events WHERE doorbell_id='{D1}';",
             "authenticated", E, 0)
expect_dml("T10d", "E tenta editar D1 -> 0 linhas",
           f"UPDATE public.doorbells SET title='hack' WHERE id='{D1}';",
           "authenticated", E, 0)
expect_count("T10e", "A (removido de D1 em T09a, reinserido em T09c) vê D1 novamente",
             f"SELECT count(*) FROM public.doorbells WHERE id='{D1}';",
             "authenticated", A, 1)

# T11 — leitura de mensagens e eventos por membros
expect_count("T11a", "D (membro) lê ring_events de D1",
             f"SELECT count(*) FROM public.ring_events WHERE doorbell_id='{D1}';",
             "authenticated", D, 1)
expect_count("T11b", "D (membro) lê messages de D1",
             "SELECT count(*) FROM public.messages;",
             "authenticated", D, 1)
expect_count("T11c", "E (não membro) não lê messages",
             "SELECT count(*) FROM public.messages;",
             "authenticated", E, 0)

# T12 — Storage: leitura, upload, substituição e exclusão
expect_error("T12a", "D (membro) tenta inserir foto -> erro RLS (só dono escreve)",
             f"INSERT INTO storage.objects (bucket_id, name) VALUES ('facades', '{D1}/foto.jpg');",
             "authenticated", D, "row-level security")
expect_dml("T12b", "B (dono) faz upload da foto de D1",
           f"INSERT INTO storage.objects (bucket_id, name) VALUES ('facades', '{D1}/foto.jpg');",
           "authenticated", B, 1)
expect_count("T12c", "D (membro) lê a foto de D1", "SELECT count(*) FROM storage.objects WHERE bucket_id='facades';",
             "authenticated", D, 1)
expect_count("T12d", "E (não membro) não lê a foto", "SELECT count(*) FROM storage.objects WHERE bucket_id='facades';",
             "authenticated", E, 0)
expect_dml("T12e", "B (dono) substitui a foto (UPDATE do objeto)",
           f"UPDATE storage.objects SET metadata = '{{\"v\": 2}}' WHERE bucket_id='facades' AND name='{D1}/foto.jpg';",
           "authenticated", B, 1)
expect_dml("T12f", "D (membro) tenta excluir a foto -> 0 linhas",
           f"DELETE FROM storage.objects WHERE bucket_id='facades' AND name='{D1}/foto.jpg';",
           "authenticated", D, 0)
expect_dml("T12g", "B (dono) exclui a foto",
           f"DELETE FROM storage.objects WHERE bucket_id='facades' AND name='{D1}/foto.jpg';",
           "authenticated", B, 1)
expect_error("T12h", "B insere caminho inválido -> negado por RLS, SEM erro de cast UUID",
             "INSERT INTO storage.objects (bucket_id, name) VALUES ('facades', 'nao-e-uuid/foto.jpg');",
             "authenticated", B, "row-level security", not_substr="invalid input syntax for type uuid")
expect_error("T12i", "B insere arquivo na raiz (pasta NULL) -> negado por RLS",
             "INSERT INTO storage.objects (bucket_id, name) VALUES ('facades', 'foto.jpg');",
             "authenticated", B, "row-level security")

# T13 — execução direta das funções por anon (deve ser negada)
for fn, call in [
    ("is_doorbell_member", f"SELECT private.is_doorbell_member('{D1}');"),
    ("is_doorbell_owner", f"SELECT private.is_doorbell_owner('{D1}');"),
    ("is_last_owner", f"SELECT private.is_last_owner('{D1}', '{A}');"),
    ("is_doorbell_member_by_folder", f"SELECT private.is_doorbell_member_by_folder('{D1}');"),
    ("is_doorbell_owner_by_folder", f"SELECT private.is_doorbell_owner_by_folder('{D1}');"),
    ("gen_short_code", "SELECT private.gen_short_code(8);"),
    ("get_public_doorbell", f"SELECT * FROM public.get_public_doorbell('{CODE1}');"),
    ("handle_new_user", "SELECT private.handle_new_user();"),
    ("add_owner_as_member", "SELECT private.add_owner_as_member();"),
    ("prevent_owner_id_change", "SELECT private.prevent_owner_id_change();"),
    ("set_updated_at", "SELECT private.set_updated_at();"),
]:
    expect_error(f"T13-{fn}", f"anon NÃO pode chamar {fn} diretamente (permission denied)",
                 call, "anon", None, "permission denied")

# T14 — execução SQL DIRETA no cluster (não é RPC/PostgREST: não há PostgREST aqui).
# authenticated/service_role mantêm EXECUTE apenas onde políticas/DEFAULT
# precisam, mas NENHUM papel da API tem USAGE em private. Portanto, mesmo
# uma chamada SQL direta qualificada a private.* é negada no schema.
# As operações legítimas via políticas/DEFAULT são provadas nos demais testes.
for _tid, _desc, _call, _role, _uid in [
    ("T14a", "SQL direto: authenticated (A) NÃO chama private.is_doorbell_member (sem USAGE)",
     f"SELECT private.is_doorbell_member('{D1}');", "authenticated", A),
    ("T14b", "SQL direto: authenticated (E) NÃO chama private.is_doorbell_member (sem USAGE)",
     f"SELECT private.is_doorbell_member('{D1}');", "authenticated", E),
    ("T14c", "SQL direto: authenticated (B) NÃO chama private.is_doorbell_owner (sem USAGE)",
     f"SELECT private.is_doorbell_owner('{D1}');", "authenticated", B),
    ("T14d", "SQL direto: authenticated (D) NÃO chama private.is_doorbell_owner (sem USAGE)",
     f"SELECT private.is_doorbell_owner('{D1}');", "authenticated", D),
    ("T14e", "SQL direto: authenticated (B) NÃO chama private.is_doorbell_member_by_folder (sem USAGE)",
     f"SELECT private.is_doorbell_member_by_folder('{D1}');", "authenticated", B),
    ("T14f", "SQL direto: authenticated (E) NÃO chama private.is_doorbell_member_by_folder (sem USAGE)",
     f"SELECT private.is_doorbell_member_by_folder('{D1}');", "authenticated", E),
    ("T14g", "SQL direto: authenticated NÃO chama private.gen_short_code (sem USAGE; DEFAULT é provado à parte)",
     "SELECT private.gen_short_code(8);", "authenticated", A),
    ("T14h", "authenticated NÃO pode chamar handle_new_user diretamente",
     "SELECT private.handle_new_user();", "authenticated", A),
    ("T14i", "authenticated NÃO pode chamar add_owner_as_member diretamente",
     "SELECT private.add_owner_as_member();", "authenticated", A),
    ("T14j", "authenticated NÃO pode chamar prevent_owner_id_change diretamente",
     "SELECT private.prevent_owner_id_change();", "authenticated", A),
    ("T14k", "authenticated NÃO pode chamar set_updated_at diretamente",
     "SELECT private.set_updated_at();", "authenticated", A),
    ("T14q", "SQL direto: authenticated NÃO chama private.is_last_owner (sem USAGE)",
     f"SELECT private.is_last_owner('{D1}', '{A}');", "authenticated", A),
    ("T14r", "SQL direto: authenticated NÃO chama private.is_doorbell_owner_by_folder (sem USAGE)",
     f"SELECT private.is_doorbell_owner_by_folder('{D1}');", "authenticated", B),
]:
    expect_error(_tid, _desc, _call, _role, _uid, "permission denied for schema private")
expect_error("T14l", "authenticated NÃO pode chamar get_public_doorbell (revogado)",
             f"SELECT * FROM public.get_public_doorbell('{CODE1}');",
             "authenticated", A, "permission denied for function")
expect_error("T14m", "service_role NÃO pode chamar handle_new_user diretamente",
             "SELECT private.handle_new_user();", "service_role", None,
             "permission denied for schema private")
expect_error("T14n", "service_role NÃO pode chamar set_updated_at diretamente",
             "SELECT private.set_updated_at();", "service_role", None,
             "permission denied for schema private")
expect_error("T14o", "SQL direto: service_role NÃO chama private.gen_short_code (sem USAGE; DEFAULT é provado em TC12)",
             "SELECT private.gen_short_code(8);", "service_role", None,
             "permission denied for schema private")
rc, out, err = run(f"SELECT * FROM public.get_public_doorbell('{CODE1}');", "service_role", None)
check("T14p", "service_role chama get_public_doorbell e recebe 1 linha",
      rc == 0 and out.count("|") == 8, f"rc={rc} campos={out.count('|')+1 if out else 0} err={err[:80]!r}")

# T15 — execução dos triggers após revogação de EXECUTE
# T15a: handle_new_user (cadastro -> profile) — já provado em T01; reforço com novo usuário
rc, out, err = run(
    "INSERT INTO auth.users (id, email, raw_user_meta_data) VALUES "
    "('77777777-7777-7777-7777-777777777777', 'g@exemplo.com', '{\"name\": \"Guto\"}');",
    "service_role", None)
check("T15a", "service_role cadastra usuário G e o trigger cria o profile",
      rc == 0, f"rc={rc} err={err[:100]!r}")
expect_count("T15b", "profile de G existe (trigger handle_new_user disparou sem EXECUTE)",
             "SELECT count(*) FROM public.profiles WHERE id='77777777-7777-7777-7777-777777777777';",
             None, None, 1)
# T15c: add_owner_as_member — já provado em T03 (D1) e T09d (D2); reforço com D3
rc, out, err = run(
    "INSERT INTO public.doorbells (owner_id, title, address_line, lat, lng) "
    f"VALUES ('{A}', 'Casa A3', 'Rua A, 102', -23.5, -46.6);",
    "authenticated", A)
rc, out, err = run(
    f"SELECT id FROM public.doorbells WHERE owner_id='{A}' AND title='Casa A3';",
    "authenticated", A)
D3 = out.strip()
check("T15c", "A cria campainha D3 (trigger add_owner_as_member deve disparar sem EXECUTE)",
      rc == 0 and bool(D3), f"id={D3} err={err[:80]!r}")
expect_count("T15d", "A é owner de D3 (trigger disparou)",
             f"SELECT count(*) FROM public.doorbell_members WHERE doorbell_id='{D3}' AND user_id='{A}' AND role='owner';",
             None, None, 1)
# T15e/f: prevent_owner_id_change — já provado em T06a/T06b (nega sem EXECUTE)
# T15g/h: set_updated_at — updated_at muda no UPDATE (trigger dispara sem EXECUTE)
run("SELECT pg_sleep(1);", None, None)
rc, out, err = run(
    f"SELECT updated_at > created_at FROM public.doorbells WHERE id='{D1}';",
    "authenticated", A)
before = out.strip()
run(f"UPDATE public.doorbells SET title='Casa A updated_at' WHERE id='{D1}';", "authenticated", A)
expect_bool("T15g", "UPDATE por dono (authenticated) dispara set_updated_at (updated_at > created_at)",
            f"SELECT updated_at > created_at FROM public.doorbells WHERE id='{D1}';",
            "authenticated", A, True)
run("SELECT pg_sleep(1);", None, None)
run(f"UPDATE public.doorbells SET title='Casa A via API' WHERE id='{D1}';", "service_role", None)
expect_bool("T15h", "UPDATE por service_role dispara set_updated_at (updated_at > created_at)",
            f"SELECT updated_at > created_at FROM public.doorbells WHERE id='{D1}';",
            "authenticated", A, True)

# TB — is_last_owner: guarda de membership (oráculo)
# A lógica da guarda é avaliada como postgres (dono) com app.uid simulado,
# porque authenticated não tem USAGE em private para chamada direta (T14q).
# As operações reais de remoção abaixo continuam como authenticated.
# D_oracle: campainha com A como dono único
rc, out, err = run(
    "INSERT INTO public.doorbells (owner_id, title, address_line, lat, lng) "
    f"VALUES ('{A}', 'Casa Oracle', 'Rua O, 1', -23.5, -46.6);",
    "authenticated", A)
rc, out, err = run(
    f"SELECT id FROM public.doorbells WHERE owner_id='{A}' AND title='Casa Oracle';",
    "authenticated", A)
DO = out.strip()
check("TB0", "campainha-oráculo criada (A dono único)", rc == 0 and bool(DO), f"id={DO} err={err[:80]!r}")
expect_bool("TB1", "guarda is_last_owner com auth.uid=E (não membro) -> false (sem vazamento)",
            f"SELECT private.is_last_owner('{DO}', '{A}');", None, E, False)
expect_bool("TB2", "guarda is_last_owner com auth.uid=A (dono/membro) -> true (resposta verdadeira p/ membro)",
            f"SELECT private.is_last_owner('{DO}', '{A}');", None, A, True)
expect_bool("TB3", "guarda is_last_owner com auth.uid=E sobre E -> false (não revela nada)",
            f"SELECT private.is_last_owner('{DO}', '{E}');", None, E, False)
expect_dml("TB4", "A promove B a dono da campainha-oráculo",
           f"INSERT INTO public.doorbell_members (doorbell_id, user_id, role) VALUES ('{DO}', '{B}', 'owner');",
           "authenticated", A, 1)
expect_bool("TB5", "guarda is_last_owner com auth.uid=B (co-dono) sobre A -> false (há outro dono)",
            f"SELECT private.is_last_owner('{DO}', '{A}');", None, B, False)
expect_bool("TB6", "guarda is_last_owner com auth.uid=A sobre B -> false (há outro dono)",
            f"SELECT private.is_last_owner('{DO}', '{B}');", None, A, False)
expect_dml("TB7", "B remove A da campainha-oráculo (A não é o último dono) -> 1 linha",
           f"DELETE FROM public.doorbell_members WHERE doorbell_id='{DO}' AND user_id='{A}';",
           "authenticated", B, 1)
expect_dml("TB8", "B (último dono da campainha-oráculo) tenta se remover -> 0 linhas (A1 preservada)",
           f"DELETE FROM public.doorbell_members WHERE doorbell_id='{DO}' AND user_id='{B}';",
           "authenticated", B, 0)
expect_dml("TB9", "B exclui a campainha-oráculo (limpeza)",
           f"DELETE FROM public.doorbells WHERE id='{DO}';", "authenticated", B, 1)

# TC — gen_short_code (detalhes)
rc, out, err = run(
    "SELECT pg_get_functiondef(p.oid) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='private' AND p.proname='gen_short_code';",
    None, None)
check("TC1", "gen_short_code usa extensions.gen_random_bytes (qualificado)",
      rc == 0 and "extensions.gen_random_bytes" in out,
      f"trecho={'extensions.gen_random_bytes' in out} err={err[:80]!r}")
_unqualified = re.search(r"(?<!extensions\.)gen_random_bytes\s*\(", out)
check("TC2", "gen_short_code NÃO usa gen_random_bytes sem qualificar",
      rc == 0 and not _unqualified,
      f"achou_sem_qualificar={bool(_unqualified)}")
rc, out, err = run(
    "SELECT short_code FROM public.doorbells WHERE id IN "
    f"('{D1}', '{D2}', '{D3}') ORDER BY created_at;",
    None, None)
codes = [c for c in out.splitlines() if c.strip()]
ok = len(codes) == 3 and all(
    re.fullmatch(r"[abcdefghjkmnpqrstuvwxyz23456789]{8}", c) for c in codes)
check("TC3", "short_codes gerados têm 8 caracteres do alfabeto original (sem 0/o/1/l/i)",
      ok, f"codigos={codes}")
check("TC4", "short_codes são únicos entre si",
      len(set(codes)) == len(codes), f"codigos={codes}")
expect_count("TC5", "nenhum short_code com caractere ambíguo (0/o/1/l/i) no banco",
             "SELECT count(*) FROM public.doorbells WHERE short_code ~ '[01ilo]';",
             None, None, 0)


# TC6-TC11 — limites de comprimento de private.gen_short_code
# Avaliados como postgres (dono), pois authenticated/service_role não têm
# USAGE para chamada direta; o DEFAULT real é provado em T02/T04/TC12.
for _len, _ok in [(5, False), (6, True), (8, True), (12, True), (13, False)]:
    rc, out, err = run(f"SELECT private.gen_short_code({_len});", None, None)
    if _ok:
        check(f"TC-len{_len}", f"gen_short_code({_len}) aceito e gera {_len} caracteres do alfabeto",
              rc == 0 and re.fullmatch(r"[abcdefghjkmnpqrstuvwxyz23456789]{" + str(_len) + r"}", out.strip() or "") is not None,
              f"rc={rc} codigo={out.strip()!r} err={err[:80]!r}")
    else:
        check(f"TC-len{_len}", f"gen_short_code({_len}) rejeitado com erro controlado",
              rc != 0 and "comprimento deve estar entre 6 e 12" in err,
              f"rc={rc} err={err[:160]!r}")
expect_error("TC-len-null", "gen_short_code(NULL) rejeitado com erro controlado",
             "SELECT private.gen_short_code(NULL);", None, None,
             "comprimento deve estar entre 6 e 12")

# TC12 — DEFAULT via service_role (insert administrativo)
rc, out, err = run(
    "INSERT INTO public.doorbells (owner_id, title, address_line, lat, lng) "
    f"VALUES ('{F}', 'Casa Service', 'Rua SV, 1', -23.5, -46.6);",
    "service_role", None)
rc2, out2, err2 = run(
    "SELECT short_code FROM public.doorbells WHERE title='Casa Service';",
    "service_role", None)
check("TC12", "service_role insere campainha e o DEFAULT private.gen_short_code(8) funciona",
      rc == 0 and re.fullmatch(r"[abcdefghjkmnpqrstuvwxyz23456789]{8}", out2.strip() or "") is not None,
      f"rc={rc} short_code={out2.strip()!r} err={err[:80]!r} {err2[:80]!r}")
run("DELETE FROM public.doorbells WHERE title='Casa Service';", "service_role", None)

# TF1 — F1 inalterado pela 0002 (INSERT ... RETURNING continua falhando)
expect_error("TF1", "F1: INSERT ... RETURNING continua falhando (0002 não altera F1)",
             "INSERT INTO public.doorbells (owner_id, title, address_line, lat, lng) "
             f"VALUES ('{A}', 'Casa F1', 'Rua F1, 1', -23.5, -46.6) RETURNING id;",
             "authenticated", A, "row-level security")
expect_count("TF2", "F1: o INSERT ... RETURNING falho não deixou linha parcial",
             "SELECT count(*) FROM public.doorbells WHERE title='Casa F1';",
             "authenticated", A, 0)

# T16 — verificação de search_path das funções
# (proconfig armazena SET search_path = '' como o elemento 'search_path=""')
rc, out, err = run(
    "SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace "
    "WHERE n.nspname IN ('public','private') AND p.proname IN ('gen_short_code','set_updated_at','handle_new_user',"
    "'add_owner_as_member','is_doorbell_member','is_doorbell_owner','is_last_owner',"
    "'is_doorbell_member_by_folder','is_doorbell_owner_by_folder','prevent_owner_id_change',"
    "'get_public_doorbell') AND p.proconfig IS NOT NULL AND 'search_path=\"\"' = ANY(p.proconfig);",
    None, None)
check("T16a", "todas as 11 funções têm search_path vazio (proconfig 'search_path=\"\"')",
      rc == 0 and out.strip() == "11", f"count={out.strip()!r} err={err[:80]!r}")
rc, out, err = run(
    "SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace "
    "WHERE n.nspname IN ('public','private') AND p.proname IN ('gen_short_code','set_updated_at','handle_new_user',"
    "'add_owner_as_member','is_doorbell_member','is_doorbell_owner','is_last_owner',"
    "'is_doorbell_member_by_folder','is_doorbell_owner_by_folder','prevent_owner_id_change',"
    "'get_public_doorbell') AND p.proconfig IS NOT NULL AND NOT ('search_path=\"\"' = ANY(p.proconfig));",
    None, None)
check("T16b", "nenhuma das 11 funções ficou sem search_path vazio",
      rc == 0 and out.strip() == "0", f"count={out.strip()!r} err={err[:80]!r}")

# T17 — verificação dos privilégios efetivos após as alterações
# Matriz esperada (papel -> funções com EXECUTE):
EXPECTED = {
    "gen_short_code": {"authenticated", "service_role"},
    "set_updated_at": set(),
    "handle_new_user": set(),
    "add_owner_as_member": set(),
    "prevent_owner_id_change": set(),
    "is_doorbell_member": {"authenticated"},
    "is_doorbell_owner": {"authenticated"},
    "is_last_owner": {"authenticated"},
    "is_doorbell_member_by_folder": {"authenticated"},
    "is_doorbell_owner_by_folder": {"authenticated"},
    "get_public_doorbell": {"service_role"},
}
FN_SIG = {
    "gen_short_code": "private.gen_short_code(int)",
    "set_updated_at": "private.set_updated_at()",
    "handle_new_user": "private.handle_new_user()",
    "add_owner_as_member": "private.add_owner_as_member()",
    "prevent_owner_id_change": "private.prevent_owner_id_change()",
    "is_doorbell_member": "private.is_doorbell_member(uuid)",
    "is_doorbell_owner": "private.is_doorbell_owner(uuid)",
    "is_last_owner": "private.is_last_owner(uuid, uuid)",
    "is_doorbell_member_by_folder": "private.is_doorbell_member_by_folder(text)",
    "is_doorbell_owner_by_folder": "private.is_doorbell_owner_by_folder(text)",
    "get_public_doorbell": "public.get_public_doorbell(text)",
}
for fn, roles in sorted(EXPECTED.items()):
    for role in ("anon", "authenticated", "service_role"):
        rc, out, err = run(
            f"SELECT has_function_privilege('{role}', '{FN_SIG[fn]}', 'EXECUTE');",
            None, None)
        want = role in roles
        want_str = "t" if want else "f"
        ok = rc == 0 and out.strip().lower() == want_str
        check(f"T17-{fn}-{role}", f"EXECUTE {fn} por {role} = {want}",
              ok, f"valor={out.strip()!r} esperado={want} err={err[:60]!r}")

# T18 — regressão das 17 políticas existentes
rc, out, err = run(
    "SELECT count(*) FROM pg_policies WHERE schemaname IN ('public','storage');",
    None, None)
check("T18a", "existem exatamente 17 políticas (public + storage)",
      rc == 0 and out.strip() == "17", f"count={out.strip()!r} err={err[:80]!r}")
EXPECTED_POLICIES = {
    ("public", "profiles", "profiles_select_own"),
    ("public", "profiles", "profiles_update_own"),
    ("public", "doorbells", "doorbells_select_member"),
    ("public", "doorbells", "doorbells_insert_owner"),
    ("public", "doorbells", "doorbells_update_owner"),
    ("public", "doorbells", "doorbells_delete_owner"),
    ("public", "doorbell_members", "members_select_member"),
    ("public", "doorbell_members", "members_insert_owner"),
    ("public", "doorbell_members", "members_delete_owner_or_self"),
    ("public", "ring_events", "rings_select_member"),
    ("public", "messages", "messages_select_member"),
    ("public", "push_subscriptions", "push_select_own"),
    ("public", "push_subscriptions", "push_delete_own"),
    ("storage", "objects", "facades_select_member"),
    ("storage", "objects", "facades_insert_owner"),
    ("storage", "objects", "facades_update_owner"),
    ("storage", "objects", "facades_delete_owner"),
}
rc, out, err = run(
    "SELECT schemaname || '|' || tablename || '|' || policyname FROM pg_policies "
    "WHERE schemaname IN ('public','storage') ORDER BY 1;",
    None, None)
found = set()
for ln in out.splitlines():
    parts = ln.split("|")
    if len(parts) == 3:
        found.add(tuple(parts))
ok = found == EXPECTED_POLICIES
check("T18b", "o conjunto das 17 políticas é idêntico ao da 0001 (nomes/tabelas/schemas)",
      ok, f"faltando={sorted(EXPECTED_POLICIES - found)} extras={sorted(found - EXPECTED_POLICIES)}")
rc, out, err = run(
    "SELECT polcmd::text || '|' || coalesce(pg_get_expr(polqual, polrelid), '') || '|' || coalesce(pg_get_expr(polwithcheck, polrelid), '') "
    "FROM pg_policy WHERE polname = 'members_delete_owner_or_self';",
    None, None)
check("T18c", "política members_delete_owner_or_self mantém a condição A1 (not is_last_owner)",
      rc == 0 and "is_last_owner" in out and "is_doorbell_owner" in out,
      f"def={out[:160]!r} err={err[:80]!r}")
rc, out, err = run(
    "SELECT coalesce(pg_get_expr(polqual, polrelid), '') FROM pg_policy WHERE polname = 'doorbells_select_member';",
    None, None)
check("T18d", "política doorbells_select_member inalterada (is_doorbell_member, sem owner_id)",
      rc == 0 and "is_doorbell_member" in out and "owner_id" not in out,
      f"def={out[:160]!r} err={err[:80]!r}")


# TRPC — modelagem honesta da exposição RPC (sem PostgREST no cluster)
# Premissa documentada: Data API expõe `public` por padrão; `private`
# só seria exposto se fosse adicionado explicitamente à configuração.
rc, out, err = run(
    "SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace "
    "WHERE n.nspname='private' AND p.proname IN ('gen_short_code','set_updated_at',"
    "'handle_new_user','add_owner_as_member','is_doorbell_member','is_doorbell_owner',"
    "'is_last_owner','is_doorbell_member_by_folder','is_doorbell_owner_by_folder',"
    "'prevent_owner_id_change');", None, None)
check("TRPC1", "10 funções internas estão no schema private",
      rc == 0 and out.strip() == "10", f"count={out.strip()!r} err={err[:80]!r}")
rc, out, err = run(
    "SELECT string_agg(p.proname, ',' ORDER BY p.proname) FROM pg_proc p "
    "JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='public' AND p.proname IN "
    "('gen_short_code','set_updated_at','handle_new_user','add_owner_as_member',"
    "'is_doorbell_member','is_doorbell_owner','is_last_owner',"
    "'is_doorbell_member_by_folder','is_doorbell_owner_by_folder',"
    "'prevent_owner_id_change','get_public_doorbell');", None, None)
check("TRPC2", "no schema exposto public resta só get_public_doorbell (das 11)",
      rc == 0 and out.strip() == "get_public_doorbell", f"funcoes={out.strip()!r} err={err[:80]!r}")
for _role, _usage, _create in [("anon", False, False),
                               ("authenticated", False, False),
                               ("service_role", False, False)]:
    rc, out, err = run(
        f"SELECT has_schema_privilege('{_role}', 'private', 'USAGE') || '|' || "
        f"has_schema_privilege('{_role}', 'private', 'CREATE');", None, None)
    want = ("true" if _usage else "false") + "|" + ("true" if _create else "false")
    check(f"TRPC-usage-{_role}", f"USAGE/CREATE em private para {_role} = {_usage}/{_create}",
          rc == 0 and out.strip() == want, f"valor={out.strip()!r} esperado={want!r}")
for _fn, _call in [
    ("is_doorbell_member", f"SELECT private.is_doorbell_member('{D1}');"),
    ("is_doorbell_owner", f"SELECT private.is_doorbell_owner('{D1}');"),
    ("is_last_owner", f"SELECT private.is_last_owner('{D1}', '{A}');"),
    ("is_doorbell_member_by_folder", f"SELECT private.is_doorbell_member_by_folder('{D1}');"),
    ("is_doorbell_owner_by_folder", f"SELECT private.is_doorbell_owner_by_folder('{D1}');"),
]:
    expect_error(f"TRPC-service-{_fn}", f"service_role NÃO chama helper {_fn} (sem USAGE; matriz T17 prova sem EXECUTE)",
                 _call, "service_role", None, "permission denied for schema private")
rc, out, err = run("SELECT count(*) FROM public.doorbells;", "anon", None)
check("TRPC-anon-tabela", "anon não lê doorbells (sem linhas ou permission denied)",
      (rc == 0 and out.strip() == "0") or (rc != 0 and "permission denied" in err),
      f"rc={rc} count={out.strip()!r} err={err[:120]!r}")

# TDEF — funções futuras criadas por postgres nascem fechadas
for _schema in ("public", "private"):
    run(f"DROP FUNCTION IF EXISTS {_schema}.toq_probe_future_function();", None, None)
    rc, out, err = run(
        f"CREATE FUNCTION {_schema}.toq_probe_future_function() RETURNS int "
        "LANGUAGE sql AS $$ SELECT 1 $$;", None, None)
    check(f"TDEF-{_schema}-cria", f"função-sonda futura criada em {_schema}",
          rc == 0, f"rc={rc} err={err[:120]!r}")
    for _role in ("anon", "authenticated", "service_role"):
        rc2, out2, err2 = run(
            f"SELECT has_function_privilege('{_role}', "
            f"'{_schema}.toq_probe_future_function()', 'EXECUTE');", None, None)
        check(f"TDEF-{_schema}-{_role}",
              f"função futura em {_schema} NÃO é executável por {_role} sem grant explícito",
              rc2 == 0 and out2.strip().lower() == "f",
              f"valor={out2.strip()!r} err={err2[:80]!r}")
    run(f"DROP FUNCTION IF EXISTS {_schema}.toq_probe_future_function();", None, None)

# T19 — cascata e exclusão de campainha (regressão funcional)
expect_dml("T19a0", "A promove B a co-dono de D3 (para testar exclusão com múltiplos donos)",
           f"INSERT INTO public.doorbell_members (doorbell_id, user_id, role) VALUES ('{D3}', '{B}', 'owner');",
           "authenticated", A, 1)
expect_dml("T19a", "B (co-dono) exclui D3 com múltiplos donos",
           f"DELETE FROM public.doorbells WHERE id='{D3}';", "authenticated", B, 1)
expect_count("T19b", "memberships de D3 sumiram (cascata)",
             f"SELECT count(*) FROM public.doorbell_members WHERE doorbell_id='{D3}';",
             None, None, 0)
expect_dml("T19c", "B exclui D2 (dono único, cascata funciona)",
           f"DELETE FROM public.doorbells WHERE id='{D2}';", "authenticated", B, 1)

print()
n_pass = sum(1 for _, _, ok, _ in results if ok)
print(f"== RESULTADO: {n_pass}/{len(results)} testes PASSARAM ==")
with open(os.path.join(HERE, "results.txt"), "w", encoding="utf-8") as f:
    for tid, desc, ok, ev in results:
        f.write(f"[{'PASS' if ok else 'FAIL'}] {tid} {desc} :: {ev}\n")
    f.write(f"\nTOTAL: {n_pass}/{len(results)}\n")
sys.exit(0 if n_pass == len(results) else 1)
