# Ressalvas e pendências — fechamento DTO v3

Data: 2026-12-11. M1 não aprovada; 0003 candidata não aprovada nem aplicada.

## Classificação das duas ressalvas

1. Testes dos handlers HTTP reais: **CORRIGIDA E VALIDADA** (mocks de sessão/RPC/Admin API; handlers, validação, fluxo e DTO reais).
2. Sanitização de telefones em títulos (8 dígitos): **CORRIGIDA E VALIDADA** (unitário + integração DTO/JSON + handlers).

## Pendências (decisão do Senhor Jun)

- Auditoria/aprovação desta entrega e da M1.
- Decisão e eventual autorização formal para aplicar a migration 0003.
- Publicação do pacote no leitura (agente principal).
- Expiração de 72 horas da preparação abandonada (proposta anterior, não implementada).
- Interface de exclusão de conta (proposta anterior, não ativada).
- Google OAuth, convites de membros, alteração de papel de membro.
- Retenção LGPD de 90 dias.
- Smoke test real autorizado no dev.

## Limitações registradas

- Nenhum teste no Supabase real; fluxo de exclusão/cancelamento depende da 0003 não aplicada e responde erro seguro (503 no cancelamento) enquanto isso.
- Sanitização de título é conservadora: títulos com 8+ dígitos são neutralizados neste DTO mesmo se não forem telefone; dado original no banco intacto.
- Deadlock residual 40P01 segue mitigado por retry/backoff, não eliminado (rodadas anteriores).
