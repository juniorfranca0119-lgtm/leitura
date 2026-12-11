#!/usr/bin/env python3
"""Verifica SHA256SUMS.txt do pacote (sem caminhos absolutos).

Uso, a partir da raiz do pacote extraído:
    python3 verificar_sha256.py

Confere: formato das linhas, ausência de auto-entrada do manifesto,
arquivos listados existentes, hashes divergentes, caminhos inválidos
(absolutos ou com ..) e arquivos do pacote não listados.
Exit 0 somente se tudo conferir.
"""
import hashlib
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent
MANIFEST = ROOT / "SHA256SUMS.txt"
LINE = re.compile(r"^([0-9a-f]{64})  (.+)$")


def main() -> int:
    if not MANIFEST.is_file():
        print("ERRO: SHA256SUMS.txt não encontrado")
        return 1
    listed = {}
    errors = []
    for number, raw in enumerate(
        MANIFEST.read_text(encoding="utf-8").splitlines(), start=1
    ):
        if not raw.strip():
            continue
        match = LINE.match(raw)
        if not match:
            errors.append(f"linha {number}: formato inválido")
            continue
        digest, rel = match.groups()
        if rel == "SHA256SUMS.txt":
            errors.append(f"linha {number}: manifesto não deve listar a si próprio")
        if rel.startswith("/") or ".." in pathlib.PurePosixPath(rel).parts:
            errors.append(f"linha {number}: caminho inválido: {rel}")
        if rel in listed:
            errors.append(f"linha {number}: caminho duplicado: {rel}")
        listed[rel] = digest
    for rel, digest in listed.items():
        path = ROOT / rel
        if not path.is_file():
            errors.append(f"arquivo ausente: {rel}")
            continue
        actual = hashlib.sha256(path.read_bytes()).hexdigest()
        if actual != digest:
            errors.append(f"hash divergente: {rel}")
    present = {
        p.relative_to(ROOT).as_posix()
        for p in ROOT.rglob("*")
        if p.is_file() and p != MANIFEST
    }
    for rel in sorted(present - set(listed)):
        errors.append(f"arquivo não listado: {rel}")
    if errors:
        print(f"FALHA: {len(errors)} problema(s)")
        for error in errors:
            print(f" - {error}")
        return 1
    print(f"OK: {len(listed)} arquivos conferidos, hashes íntegros")
    return 0


if __name__ == "__main__":
    sys.exit(main())
