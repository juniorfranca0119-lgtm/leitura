# Correção B — Retry de deadlock nos fluxos concorrentes

Projeto: TOQ by OPPA — M1 (NÃO aprovada; 0003 candidata, não aprovada nem aplicada)
Data: 2026-12-11. Commit-base leitura: ebec4d5d213b40e2ded4e3ecd24c3f4218abaf45 (toq-oppa-m1-0003-final/)
Commit local anterior: 47dd7e79. Novo commit local (sem push): f7ee64a35a6fe8adbad8561fa227989f6d0a3552
Migrations inalteradas byte a byte: 0001 ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e; 0002 1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a; 0003 candidata 867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6.
Nada aplicado/executado no Supabase real; sem DDL, deploy, exclusões reais ou M2.

## Correção — VALIDADA (unitário/mocks; deadlock real reproduzido antes em PG 17.12 isolado)
- Novo helper `src/lib/retry.ts` (`withTransientRetry`): máximo 3 tentativas (teto rígido 5), backoff exponencial curto (100ms, 200ms) com jitter, sleep/random injetáveis. Só repete `40P01`/`40001`; autorização (42501), validação/regra (23514 etc.) e negação RLS (0 linhas sem erro) nunca são repetidos.
- Aplicado a: exclusão de campainha e limpeza de vínculo da foto (`src/lib/doorbells/delete.ts`), remoção/saída de membro (`src/lib/doorbells/members.ts`). O prepare de exclusão de conta já tinha retry limitado e ganhou jitter/backoff exponencial.
- Idempotência: em 40P01/40001 a transação reverteu integralmente, repetir não duplica efeito. Foto já removida é confirmada por listagem (sem retry cego de Storage, que não devolve código SQL). 0 linhas sem erro não é repetido nem afirmado como exclusão (pode ser RLS ou já excluída por outra via) — mensagem clara.
- Esgotamento: mensagem de conflito temporário pedindo nova tentativa em instantes, com estado real (foto removida/campainha mantida quando aplicável). Sem retry infinito, sem contornar RLS.
- Nenhum trigger/migration alterado.

## Testes
`src/lib/retry.test.ts` (9) e `src/lib/doorbells/retry-operations.test.ts` (6): sucesso na 1ª, deadlock→sucesso, serialization→sucesso, esgotamento, autorização/validação sem retry, não duplicação, backoff/jitter, teto de tentativas.
