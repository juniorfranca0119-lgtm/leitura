# Privacidade do DTO final da exclusão de conta

Projeto: TOQ by OPPA — M1 (NÃO aprovada; 0003 candidata não aprovada nem aplicada)
Commit-base: 15898b312ed78c155a51499d8b0c7b818166fe16 (leitura, toq-oppa-m1-ajustes-finais/)
Commit local novo: 518fe17744027bb40653200d3ef660e442dbae4f (sem push; agente principal fará)
Data: 2026-12-11

## Classificação: Corrigido e validado (mocks)

## Mudança
`SafeAccountDeletionDoorbell` não contém mais `doorbell_id`. Cada item
leva apenas `item_index` (índice local sequencial 0,1,2,... gerado nesta
resposta para renderização; não é identificador persistente nem localiza
a campainha), `title`, `action`, `blocked`,
`successor_display_name` (validado ou `Outro membro da campainha`) e
`message`. Título livre contendo UUID, e-mail ou sequência telefônica
(9+ dígitos) é substituído pelo rótulo neutro `Campainha`, para que
nenhum UUID/dado pessoal seja serializado mesmo por esse campo.

## Caminhos de resposta inspecionados
- `POST /api/account/delete` preview: `{ok, plan: DTO seguro}`.
- delete/deleted: `{ok, deleted, plan: DTO seguro}`.
- blocked (409): só itens bloqueados do DTO seguro + erro genérico.
- prepared_but_account_not_deleted (502) e error (500): só código,
  mensagem segura e retryable; sem plano.
- `POST /api/account/cancel-preparation`: só ok/cancelled/message ou
  erro genérico; sem plano nem IDs.
- 401/400 das duas rotas: mensagens genéricas.
Nenhum caminho devolve plano bruto da RPC, `doorbell_id`,
`successor_user_id`, `user_id`, e-mail, telefone ou token. userId segue
só da sessão; corpo estrito inalterado. Auth/autorização/RLS intactos.

## Testes
Novo `src/lib/account/dto-final.test.ts` (11 casos): serialização
`JSON.stringify` do payload final de preview, preparação/exclusão,
bloqueio, cancelamento e erros, com regex de UUID e ausência de
`doorbell_id`/`successor_user_id`/`user_id`/UUIDs conhecidos/@/token;
fallback neutro para e-mail, telefone, UUID, nome longo e vazio; nome
válido preservado; título-UUID neutralizado. Mocks — não é teste no
Supabase real (nenhum acesso ao real).
