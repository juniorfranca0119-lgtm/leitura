# Ciclo de preparação, abandono e cancelamento

Projeto: TOQ by OPPA — M1 (NÃO aprovada) · Candidata 0003 (NÃO aprovada, NÃO aplicada)
Commit-base obrigatório: `70902828f4b170969e949eea631413ab6566f39f` (leitura, `toq-oppa-m1-0003-revisada/`)
Código local conferido idêntico à base (src/ e migrations, diff vazio); commit local do app `47dd7e79`, sem alterações nesta rodada, sem push.
Hashes: 0001 `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e` · 0002 `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a` · 0003 candidata `867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6` (inalterada nesta rodada).
Supabase real: nenhum acesso, nenhum DDL, nenhuma operação real.

## Resultado: VALIDADO em PG 17.12 isolado (Admin API por mock local — NÃO é Supabase real)
Testado em `testes/run_final_tests.py`:
- Prepare + Admin API (mock) bem-sucedida: conta removida, campainha preservada com o sucessor, demais membros mantidos.
- Prepare + falha da Admin API (mock): estado de co-propriedade, solicitante mantém acesso, nenhuma órfã; repetição após falha conclui.
- Cancelamento retorna `true`; repetir retorna `false` (idempotente). Cancelamento **não desfaz** promoção/reatribuição já confirmadas.
- Duas preparações concorrentes do mesmo usuário: 12/12 idempotentes.
- Usuário com preparação pendente não é escolhido sucessor de outra conta; após cancelar, volta a ser elegível.
- Interrupção antes do commit da preparação: rollback integral, sem parcial; recuperação conclui o fluxo.
- Interrupção após commit da preparação e antes da Admin API: acesso e invariante mantidos; retomada conclui.
- Preparação abandonada (sem expiração implementada): o registro pendente apenas exclui o usuário como sucessor de outras contas e mantém a co-propriedade já transferida; não deixa órfã nem causa perda de acesso indevida. Expiração automática é proposta separada (`PROPOSTA_EXPIRACAO_PREPARACAO.md`), não implementada.
