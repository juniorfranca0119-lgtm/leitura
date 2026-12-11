# Ressalvas e pendências — rodada final

Projeto: TOQ by OPPA — M1 (NÃO aprovada) · Candidata 0003 (NÃO aprovada, NÃO aplicada)
Commit-base obrigatório: `70902828f4b170969e949eea631413ab6566f39f` (leitura, `toq-oppa-m1-0003-revisada/`)
Código local conferido idêntico à base (src/ e migrations, diff vazio); commit local do app `47dd7e79`, sem alterações nesta rodada, sem push.
Hashes: 0001 `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e` · 0002 `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a` · 0003 candidata `867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6` (inalterada nesta rodada).
Supabase real: nenhum acesso, nenhum DDL, nenhuma operação real.

## Classificação por requisito
| Requisito | Classificação |
|---|---|
| Compatibilidade PostgreSQL 17.12 isolado | VALIDADO |
| Concorrência: invariante ≥1 proprietário, rollback integral | VALIDADO |
| Eliminação total de deadlocks 40P01 | PARCIALMENTE VALIDADO (residual documentado, retry/backoff) |
| Preparação abandonada/cancelamento | VALIDADO (isolado + mock Admin API) |
| Proposta de expiração (72 h recomendado) | PENDENTE (decisão do Jun; não implementada) |
| Proposta de interface de exclusão | PENDENTE (mockup; não ativada) |
| Auditoria de segurança das 8 funções | VALIDADO (isolado) |
| Regressão M1 | VALIDADO (74/74, exit 0) |
| Aplicação da 0003 / testes no Supabase real | BLOQUEADO POR AUTORIZAÇÃO |
| M1 aprovada / 0003 aprovada | NÃO — decisão exclusiva do Senhor Jun |

## Pendências anteriores (inalteradas)
Google OAuth desabilitado no Dashboard, convites de membros sem decisão, alteração de papel de membro sem policy de UPDATE, retenção LGPD 90 dias, smoke test real autorizado, UX de exclusão de conta sem tela ativa.

## Decisões aguardando o Senhor Jun
1. Revisar este pacote e decidir sobre aplicar a 0003 (autorização formal específica, com procedimento de aplicação e verificação pós-aplicação).
2. Prazo de expiração de preparações (recomendado 72 h) e sua implementação.
3. Interface de exclusão de conta: aprovar proposta e autorizar implementação/ativação.
4. Retry/backoff também na exclusão explícita de campainha/saída (deadlock residual).
