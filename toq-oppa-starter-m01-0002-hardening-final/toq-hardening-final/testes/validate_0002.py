#!/usr/bin/env python3
"""Validação estática da migration 0002 final (hardening/RPC + revisão final) — sem executar SQL.
Checa: delimitadores $$ e parênteses balanceados, nº de statements,
inventário de funções, search_path, referências qualificadas,
ausência de alteração de schema/políticas, e presença da guarda
de membership em is_last_owner."""
import re
import sys

import sqlparse

PATH = "/home/hatch/workspace/toq-hardening-final/supabase/migrations/0002_security_hardening.sql"
MIG0001 = "/home/hatch/workspace/toq-revisao-0001/toq/supabase/migrations/0001_init.sql"

fails = []


def check(name, ok, detail=""):
    print(f"[{'OK ' if ok else 'FALHOU'}] {name} {detail}")
    if not ok:
        fails.append(name)


src = open(PATH, encoding="utf-8").read()
orig = open(MIG0001, encoding="utf-8").read()

# 1. Delimitadores $$ balanceados (pares)
n_dollar = src.count("$$")
check("$$ balanceados (par)", n_dollar % 2 == 0, f"count={n_dollar}")
# 2. Parênteses balanceados (ignora conteúdo de strings/comentários de forma simples)
stripped = re.sub(r"--[^\n]*", "", src)
stripped = re.sub(r"'([^']|'')*'", "''", stripped)
check("parênteses balanceados", stripped.count("(") == stripped.count(")"),
      f"abertos={stripped.count('(')} fechados={stripped.count(')')}")
# 3. Statements
stmts = [s for s in sqlparse.split(src) if s.strip()]
check("statements identificados", len(stmts) > 0, f"count={len(stmts)}")
# 4. Nenhuma alteração de schema/política/tabela (fora dos corpos de função $$...$$)
code_only = re.sub(r"\$\$.*?\$\$", "", src, flags=re.S)
for pat, label in [
    (r"\bcreate\s+table\b", "CREATE TABLE"),
    (r"\balter\s+table\b", "ALTER TABLE"),
    (r"\bdrop\s+(table|function|policy)\b", "DROP"),
    (r"\bcreate\s+policy\b", "CREATE POLICY"),
    (r"\bdrop\s+policy\b", "DROP POLICY"),
    (r"\balter\s+policy\b", "ALTER POLICY"),
    (r"\bcreate\s+trigger\b", "CREATE TRIGGER"),
    (r"\bdrop\s+trigger\b", "DROP TRIGGER"),
    (r"\bcreate\s+index\b", "CREATE INDEX"),
    (r"\binsert\s+into\b", "INSERT"),
    (r"\bdelete\s+from\b", "DELETE FROM"),
    (r"\bupdate\s+\w+\s+set\b", "UPDATE"),
]:
    found = re.search(pat, code_only, re.I)
    check(f"sem {label} (fora dos corpos de função)", not found, f"encontrado={bool(found)}")
# 5. Funções redefinidas (11) e search_path vazio em todas
fns = re.findall(r"create or replace function (?:public|private)\.(\w+)\(", src, re.I)
check("11 funções redefinidas", len(fns) == 11, f"count={len(fns)} funcoes={sorted(set(fns))}")
private_fns = re.findall(r"create or replace function private\.(\w+)\(", src, re.I)
check("10 funções internas redefinidas em private", len(private_fns) == 10,
      f"count={len(private_fns)} funcoes={sorted(set(private_fns))}")
public_fns = re.findall(r"create or replace function public\.(\w+)\(", src, re.I)
check("só get_public_doorbell redefinida em public", public_fns == ["get_public_doorbell"],
      f"funcoes={public_fns}")
moves = re.findall(r"alter function public\.(\w+)\([^)]*\) set schema private", src, re.I)
check("10 ALTER FUNCTION ... SET SCHEMA private", len(moves) == 10,
      f"count={len(moves)} funcoes={sorted(set(moves))}")
check("schema private criado", "create schema if not exists private" in src.lower())
check("sem GRANT USAGE/CREATE em private para papéis da API",
      not re.search(r"grant\s+(usage|create|all)[^;]*on\s+schema\s+private", src, re.I))
check("revoga ALL em private de public/anon/authenticated/service_role",
      "revoke all on schema private from public, anon, authenticated, service_role" in src.lower())
check("sem REVOKE ON ALL FUNCTIONS IN SCHEMA",
      not re.search(r"revoke[^;]*on\s+all\s+functions\s+in\s+schema", src, re.I))
check("gen_short_code limita 6..12",
      "len < 6 or len > 12" in src and "22023" in src)
check("default privileges: revoke global de PUBLIC",
      bool(re.search(r"alter default privileges for role postgres\s+revoke execute on functions from public", src, re.I)))
check("default privileges: revoke em public",
      bool(re.search(r"alter default privileges for role postgres in schema public\s+revoke execute on functions from anon, authenticated, service_role", src, re.I)))
check("default privileges: revoke em private",
      bool(re.search(r"alter default privileges for role postgres in schema private\s+revoke execute on functions from anon, authenticated, service_role", src, re.I)))
n_search = len(re.findall(r"set\s+search_path\s*=\s*''", src, re.I))
check("search_path vazio em todas as 11 funções", n_search == 11, f"count={n_search}")
# 6. gen_random_bytes qualificado
check("extensions.gen_random_bytes presente",
      "extensions.gen_random_bytes" in src)
check("sem gen_random_bytes sem qualificar",
      not re.search(r"(?<!extensions\.)gen_random_bytes\s*\(", src))
# 7. is_last_owner com guarda de membership
m = re.search(r"function private\.is_last_owner.*?^as \$\$(.*?)^\$\$;", src, re.I | re.M | re.S)
body = m.group(1) if m else ""
check("is_last_owner tem guarda private.is_doorbell_member",
      "private.is_doorbell_member(p_doorbell)" in body)
check("is_last_owner mantém a lógica A1 (exists owner + not exists outro owner)",
      "role = 'owner'" in body and "user_id <> p_user" in body)
# 8. Referências qualificadas nas funções SECURITY DEFINER (sem tabela sem schema)
#    Verifica que não há FROM/JOIN/INTO com nome de tabela sem "public." ou "auth." ou "storage."
for fn in ["is_doorbell_member", "is_doorbell_owner", "is_last_owner",
           "handle_new_user", "add_owner_as_member", "get_public_doorbell"]:
    mm = re.search(rf"function (?:public|private)\.{fn}\b.*?^as \$\$(.*?)^\$\$;", src, re.I | re.M | re.S)
    b = mm.group(1) if mm else ""
    bad = re.findall(r"\b(?:from|join|into|update)\s+(?!public\.|auth\.|storage\.|pg_)(\w+)", b, re.I)
    check(f"{fn}: sem referência de tabela sem schema", not bad, f"achados={bad}")
# 9. REVOKE/GRANT presentes para cada função
for fn in ["gen_short_code", "set_updated_at", "handle_new_user", "add_owner_as_member",
           "prevent_owner_id_change", "is_doorbell_member", "is_doorbell_owner",
           "is_last_owner", "is_doorbell_member_by_folder", "is_doorbell_owner_by_folder",
           "get_public_doorbell"]:
    has_revoke = re.search(rf"revoke all on function (?:public|private)\.{fn}\(", src, re.I) is not None
    check(f"REVOKE presente para {fn}", has_revoke)
# 10. A 0001 não foi alterada (hash)
import hashlib
h = hashlib.sha256(orig.encode("utf-8")).hexdigest()
check("hash da 0001 inalterado",
      h == "ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e",
      f"sha256={h[:16]}...")

print()
print("FALHAS:", len(fails), fails if fails else "(nenhuma)")
sys.exit(1 if fails else 0)
