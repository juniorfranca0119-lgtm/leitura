# Ressalvas e pendências

Projeto: TOQ by OPPA — M1 (NÃO aprovada; 0003 candidata, não aprovada nem aplicada)
Data: 2026-12-11. Commit-base leitura: ebec4d5d213b40e2ded4e3ecd24c3f4218abaf45 (toq-oppa-m1-0003-final/)
Commit local anterior: 47dd7e79. Novo commit local (sem push): f7ee64a35a6fe8adbad8561fa227989f6d0a3552
Migrations inalteradas byte a byte: 0001 ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e; 0002 1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a; 0003 candidata 867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6.
Nada aplicado/executado no Supabase real; sem DDL, deploy, exclusões reais ou M2.

## Classificações
- Correção A privacidade: **VALIDADA** (mocks)
- Correção B retry: **VALIDADA** (mocks; deadlock de origem reproduzido em PG isolado em rodada anterior)
- Correção C cancelamento: **VALIDADA** (mocks); ativação real **BLOQUEADA POR AUTORIZAÇÃO** (depende da 0003)
- Expiração 72h: **PENDENTE** (só nota técnica)
- Aplicação da 0003 / testes no real / M1 aprovada: **BLOQUEADO POR AUTORIZAÇÃO**

## Arquivos modificados (10; +787/−65 vs 47dd7e79; diff completo em DIFF.txt)
Novos: `src/app/api/account/cancel-preparation/route.ts`, `src/lib/account/privacy-cancel.test.ts`, `src/lib/account/server-deps.ts`, `src/lib/doorbells/retry-operations.test.ts`, `src/lib/retry.test.ts`, `src/lib/retry.ts`.
Modificados: `src/app/api/account/delete/route.ts`, `src/lib/account/delete-account.ts`, `src/lib/doorbells/delete.ts`, `src/lib/doorbells/members.ts`.

## Limitações/pendências
- Nome de exibição do sucessor depende de `profiles.display_name`; sem ele, identificação neutra.
- Retry não elimina deadlock (estrutural); reduz impacto com recuperação limitada.
- Endpoint de cancelamento responde 503 seguro enquanto a 0003 não for aplicada.
- Pendências anteriores: decisão/aplicação da 0003, expiração 72h, interface de exclusão, Google, convites, papel de membro, LGPD 90 dias, smoke real autorizado.
