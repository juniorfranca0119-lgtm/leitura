# Correção A — Privacidade da resposta da API

Projeto: TOQ by OPPA — M1 (NÃO aprovada; 0003 candidata, não aprovada nem aplicada)
Data: 2026-12-11. Commit-base leitura: ebec4d5d213b40e2ded4e3ecd24c3f4218abaf45 (toq-oppa-m1-0003-final/)
Commit local anterior: 47dd7e79. Novo commit local (sem push): f7ee64a35a6fe8adbad8561fa227989f6d0a3552
Migrations inalteradas byte a byte: 0001 ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e; 0002 1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a; 0003 candidata 867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6.
Nada aplicado/executado no Supabase real; sem DDL, deploy, exclusões reais ou M2.

## Problema
A rota devolvia o plano bruto da RPC, incluindo `successor_user_id` e `user_id`, na prévia e na preparação concluída.

## Correção — VALIDADA (unitário/mocks)
- `toSafeAccountDeletionPlan()` em `src/lib/account/delete-account.ts` transforma o plano em DTO seguro mínimo: `doorbell_id`, título, ação prevista, `blocked`, `successor_display_name` e mensagem segura. Nunca `successor_user_id`, `user_id`, e-mail, telefone, token ou plano bruto.
- Nome de exibição buscado só no servidor (`src/lib/account/server-deps.ts`, `profiles.display_name` via cliente administrativo); somente o nome sai. Sem nome/falha de busca: identificação neutra "Outro membro da campainha", sem UUID.
- Rota `POST /api/account/delete` responde só o DTO (prévia, excluída e bloqueio 409). Corpo com schema estrito: campos extras (ex.: userId/UUID/plano do navegador) são rejeitados; userId só da sessão.
- Erros de banco viram mensagem genérica, sem SQL, detalhes internos, tokens ou credenciais.

## Testes
`src/lib/account/privacy-cancel.test.ts`: inspeção do JSON completo comprovando ausência de UUID do sucessor e do usuário, de `successor_user_id`/`user_id`, e-mail/telefone/token/service_role; nome presente, ausente e vazio. Mocks — não é teste contra Supabase real.
