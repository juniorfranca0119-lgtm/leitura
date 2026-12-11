# Nota técnica — Expiração de 72 horas (NÃO implementada)

Projeto: TOQ by OPPA — M1 (NÃO aprovada; 0003 candidata, não aprovada nem aplicada)
Data: 2026-12-11. Commit-base leitura: ebec4d5d213b40e2ded4e3ecd24c3f4218abaf45 (toq-oppa-m1-0003-final/)
Commit local anterior: 47dd7e79. Novo commit local (sem push): f7ee64a35a6fe8adbad8561fa227989f6d0a3552
Migrations inalteradas byte a byte: 0001 ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e; 0002 1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a; 0003 candidata 867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6.
Nada aplicado/executado no Supabase real; sem DDL, deploy, exclusões reais ou M2.

Decisão pendente do Senhor Jun. Nesta rodada: nenhuma migration, job, cron, limpeza automática, remoção de registros ou desfazimento de transferências.

## Impacto futuro, se aprovada
- Expiração preguiçosa recomendada na rodada anterior: ao ler/preparar, preparações com mais de 72h são tratadas como expiradas e o registro é removido na mesma transação; sem job/cron e sem tocar transferências confirmadas nem excluir conta/campainha.
- Exigiria alteração na candidata 0003 (funções de preview/prepare/cancel e critério de sucessor) ou migration posterior, com novos testes PG isolado de concorrência (expiração × prepare × cancelamento) e decisão de UX (aviso ao usuário, relógio exibido).
- Riscos a validar: sucessor voltando a ser elegível após expiração, ping-pong de owner_id, preparação expirada durante Admin API em andamento.
- Alternativas já comparadas: 24h (mais seguro, pior UX), 72h (recomendado), 7 dias (melhor UX, janela maior de sucessor inelegível).
