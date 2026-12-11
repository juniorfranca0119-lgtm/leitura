# Evidências de testes

Projeto: TOQ by OPPA — M1 (NÃO aprovada; 0003 candidata não aprovada nem aplicada)
Commit-base: 15898b312ed78c155a51499d8b0c7b818166fe16 (leitura, toq-oppa-m1-ajustes-finais/)
Commit local novo: 518fe17744027bb40653200d3ef660e442dbae4f (sem push; agente principal fará)
Data: 2026-12-11

- `npm ci` exit 0; lint exit 0; typecheck exit 0; build exit 0.
- `npm test`: 16 arquivos, 140/140 PASS, exit 0. Novos:
  `dto-final.test.ts` 11 casos de serialização completa do DTO.
- Suítes PG 17.12 isoladas da candidata não foram reexecutadas nesta
  rodada pontual (migrations inalteradas por hash); evidências anteriores
  preservadas em `testes/` do pacote. PG isolado ≠ Supabase real.
- Supabase real: nenhum acesso, DDL, dado ou configuração alterada.
- Manifesto: ver RELATORIO/ressalvas e `verificar_sha256.py` executado
  sobre o pacote e sobre o ZIP extraído (resultado no relatório de
  entrega ao agente principal).

## Complemento 2026-12-11 (entrega final v2)

Auditoria da entrega anterior contra a especificação final e fechamento
da única lacuna: suítes PostgreSQL 17.12 isoladas reexecutadas a
partir do pacote, sem modificar migrations.

- Servidor: PostgreSQL 17.12 (binário embutido zonky 17.12.0, socket
  Unix, sem TCP, dados fictícios; cluster parado ao final).
- `testes/run_tests.py`: **53/53 PASS**, exit 0
  (`testes/resultados_dto_v2_pg17.txt`).
- `testes/run_final_tests.py`: **43/43 PASS**, exit 0
  (`testes/resultados_dto_v2_final_pg17.txt`).
- Regressão do app reexecutada em ambiente limpo: `npm ci`, lint,
  typecheck, build exit 0; `npm test` **140/140** (16 arquivos).
- Hashes das migrations reconferidos e inalterados (0001
  `ef4a92f4…b34e`, 0002 `1b7d66c0…238a`, 0003 candidata
  `867a487e…21d6`).
- Código da aplicação não foi alterado neste complemento; nenhum novo
  commit de código. PG isolado ≠ Supabase real; real: nenhum acesso.
