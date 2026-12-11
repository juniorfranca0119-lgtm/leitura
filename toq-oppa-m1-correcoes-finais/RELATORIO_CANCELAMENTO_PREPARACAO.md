# Correção C — Cancelamento de preparação na aplicação

Projeto: TOQ by OPPA — M1 (NÃO aprovada; 0003 candidata, não aprovada nem aplicada)
Data: 2026-12-11. Commit-base leitura: ebec4d5d213b40e2ded4e3ecd24c3f4218abaf45 (toq-oppa-m1-0003-final/)
Commit local anterior: 47dd7e79. Novo commit local (sem push): f7ee64a35a6fe8adbad8561fa227989f6d0a3552
Migrations inalteradas byte a byte: 0001 ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e; 0002 1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a; 0003 candidata 867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6.
Nada aplicado/executado no Supabase real; sem DDL, deploy, exclusões reais ou M2.

## Correção — VALIDADA (unitário/mocks; fluxo real BLOQUEADO POR AUTORIZAÇÃO até aplicar a 0003)
- Novo endpoint server-side `POST /api/account/cancel-preparation`: usuário só da sessão autenticada, corpo estrito vazio (userId arbitrário rejeitado), RPC `toq_cancel_account_deletion_preparation(uuid)` chamada só no servidor com cliente administrativo; service_role nunca ao navegador.
- Respostas: cancelada (200, explicando que remove a marca mas não desfaz transferências confirmadas nem exclui a conta), inexistente/repetida (200 idempotente, `cancelled:false`), sessão expirada/ausente (401), falha de banco (500 genérico, `retryable` em 40P01/40001), RPC ausente porque a 0003 não foi aplicada (503 seguro, sem detalhes internos, nada alterado).
- Lógica testável `cancelAccountDeletionPreparation()` em `src/lib/account/delete-account.ts`; não finge conta excluída nem transferência revertida.

## Testes
`src/lib/account/privacy-cancel.test.ts`: cancelamento, inexistente/repetido idempotente, RPC ausente segura, falha sem vazar SQL, deadlock repetível. Autorização de sessão é da rota (mesmo padrão das demais rotas autenticadas); não executado contra Supabase real.
