# Limpeza do pacote — ajustes finais M1

Data: 2026-12-11. M1 não aprovada; 0003 candidata não aplicada.

## Removido
- `testes/__pycache__/run_tests.cpython-312.pyc` e qualquer `__pycache__/`/`*.pyc` (o cache era regenerado ao rodar os testes Python; removido também após a reexecução PG 17.12 desta rodada).
- Pacote montado a partir de `git archive` do código versionado: sem `node_modules`, `.next`, `.env.local` ou segredos.

## Preservado
Scripts de reprodução (`testes/setup_cluster.sh`, `run_tests.py`, `run_final_tests.py`), fixtures SQL (`testes/fixtures/`), evidências textuais (resultados PG 17.12 anteriores e desta rodada), relatórios, código-fonte completo em `toq/`, `package.json`/`package-lock.json` e demais arquivos de instalação/execução.

## Verificação
Busca por `__pycache__`, `*.pyc`, `node_modules`, `.next` e `.env.local` no pacote e na listagem do ZIP: zero ocorrências. O ZIP desta rodada sobe integralmente pelo conector do GitHub (somente arquivos UTF-8), sem a omissão anterior.

## Classificação
**Corrigido e validado.**
