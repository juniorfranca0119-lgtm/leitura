# Transferência de propriedade na exclusão de conta

Decisão: Senhor Jun, 11/12/2026. Implementação candidata (não aplicada): migration 0003 revisada + fluxo servidor em `src/lib/account/delete-account.ts` e `src/app/api/account/delete/route.ts`.

## Onde vive cada parte

1. **Banco (candidata 0003)** — `public.toq_account_deletion_preview(p_user)` (somente leitura) e `public.toq_prepare_account_deletion(p_user)` (transacional), EXECUTE apenas `service_role`. Não são chamáveis pelo navegador nem por usuário autenticado (`42501` testado).
2. **Aplicação (servidor)** — rota autenticada `POST /api/account/delete` com `{action:'preview'}` ou `{action:'delete', confirm:true}`. O `userId` vem só da sessão; `service_role` nunca vai ao navegador. Ordem: preview → (bloqueio? informa e para) → prepare (retry em `40P01`/`40001`, até 3 tentativas) → Auth Admin API `deleteUser`.
3. **Última linha de defesa (triggers)** — exclusão de conta fora do fluxo (Admin API direta/SQL privilegiado) aborta inteira se deixaria órfã ou apagaria campainha em cascata.

Não foi adotado trigger em `auth.users` (schema gerenciado pelo Supabase): os triggers nas tabelas da aplicação produzem o mesmo efeito de abortar a transação da exclusão da conta.

## Atomicidade realista

- O **prepare é uma única transação** (RPC): locks em ordem determinística, revalidação do plano sob lock, bloqueio em qualquer campainha levanta `23514` **antes** de qualquer alteração. Ou transfere tudo, ou nada muda.
- A **exclusão da conta** (Auth Admin API) é outra operação, fora dessa transação. Por isso o fluxo só a chama após o sucesso do prepare. Se ela falhar depois, o estado é **co-propriedade** (solicitante continua proprietário ao lado do sucessor; `owner_id` já reatribuído quando era o criador) — nunca órfã, nunca campainha apagada — e repetir a operação é seguro porque o prepare é idempotente. A rota responde `502 ACCOUNT_NOT_DELETED` repetível, sem fingir exclusão.
- A membership do solicitante **não** é removida no prepare: ela cai na cascata da exclusão da conta, quando já não é a última. Isso preserva o acesso se a exclusão não se completar. A interface deve confirmar a transferência ao usuário antes do prepare.

## Critério determinístico de sucessor

Para cada campainha em que o solicitante é proprietário (membership `owner`) **ou** criador (`doorbells.owner_id`, mesmo sem membership):

1. **Já existe outro proprietário** (sem preparação de exclusão pendente): nenhum membro é promovido. Se o solicitante é o criador, `owner_id` passa ao outro proprietário mais antigo. Ação `reassign_owner_id` ou `none`.
2. **Solicitante é o único proprietário**: promove-se o membro elegível mais antigo. Elegível = membership atual `role='member'`, diferente do solicitante, conta existente em `auth.users`, profile existente em `public.profiles`, sem preparação de exclusão pendente. Se o solicitante é o criador, `owner_id` também passa ao sucessor. Ações `promote_member` / `promote_and_reassign`.
3. **Sem elegível**: ação `blocked`; a conta não é excluída e o usuário é informado de quais campainhas excluir ou alterar antes.

Ordenação em todos os casos: `doorbell_members.created_at ASC`, desempate `user_id ASC`. Mesmo estado, mesmo sucessor — sem arbitrariedade. Demais membros, papéis e dados da campainha são preservados (testado).

## Criador e `owner_id`

`owner_id` continua imutável para qualquer UPDATE comum (authenticated, service_role, inclusive com GUC ligado — testado). A única exceção é a reatribuição dentro do prepare: ele grava uma autorização de uso único em `private.owner_id_transfer_authorizations` (sem privilégios para papéis da API), vinculada a campainha/antigo/novo/`txid_current()`, e `private.prevent_owner_id_change()` só aceita a troca consumindo essa autorização e exigindo que o novo `owner_id` já seja proprietário. Um GUC sozinho foi descartado: dentro de `SECURITY DEFINER`, `current_user` é o dono da função, e quem tem SQL direto poderia ligar o GUC.

Casos cobertos e testados: criador único com elegível; criador com co-proprietário; criador removido da membership (outro proprietário assume `owner_id`); único proprietário não-criador (`owner_id` histórico do criador permanece); membro comum excluindo a conta (sem efeito na campainha).

## Preparações pendentes e cancelamento

O prepare registra o solicitante em `private.account_deletion_preparations`. Quem tem preparação pendente não é escolhido sucessor de outra conta — isso evita o ping-pong de `owner_id` quando dois proprietários excluem as contas ao mesmo tempo (reproduzido antes da correção; depois, o sucessor final é o membro elegível). `public.toq_cancel_account_deletion_preparation(p_user)` (service_role-only) remove o registro e restaura a elegibilidade, sem desfazer promoções/reatribuições já commitadas. O registro cai em cascata quando a conta é excluída.

Ressalva: preparação abandonada sem cancelamento mantém o usuário fora da escolha de sucessor até cancelar ou excluir a conta. A interface deve oferecer o cancelamento; expiração automática não foi implementada (decisão pendente, ver ressalvas).
