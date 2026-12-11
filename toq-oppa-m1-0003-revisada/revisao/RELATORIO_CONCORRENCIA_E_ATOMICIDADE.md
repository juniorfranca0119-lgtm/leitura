# Concorrência e atomicidade — candidata 0003 revisada

Ambiente: PostgreSQL 16.16 isolado, socket Unix, sem TCP, stubs, usuários fictícios. Supabase real: nenhum acesso. Evidência completa em `EVIDENCIAS_TESTES_0003.md` e `testes/resultados.txt` (53/53 PASS).

## Cenários executados

| Cenário | Resultado |
|---|---|
| Dois proprietários removendo-se ao mesmo tempo (3×) | Resta exatamente 1 proprietário em 3/3; invariante mantida |
| Dois proprietários preparando exclusão de conta ao mesmo tempo | Ambos preparam sem erro fatal; sem ping-pong de `owner_id`; sucessor final é o membro elegível; as duas contas excluem e a campainha fica com ele |
| Transferência × remoção do membro elegível (3×) | A remoção venceu nas 3 corridas: prepare bloqueou com `23514` (sem elegível), nada alterado, conta não excluída, invariante mantida. É o desfecho correto para esse entrelaçamento: o usuário é informado do bloqueio |
| Transferência × exclusão explícita da campainha (3×) | Prepare concluiu e a exclusão explícita do proprietário também; campainha inexistente ao final, sem órfã. Excluir a própria campainha continua sendo direito do proprietário |
| Exclusão da campainha × saída de proprietário (3×) | Exclusão venceu; saída abortou; sem órfã nem parcial |
| Falha durante a transferência (bloqueio numa de duas campainhas) | Prepare aborta inteiro; a campainha transferível também não muda (sem parcial) |
| Rollback após prepare na mesma transação | Transferência desfeita integralmente |
| Falha na exclusão da conta (cascata bloqueada / Admin API simulada em mock) | Banco: rollback integral da exclusão da conta. App: `prepared_but_account_not_deleted` repetível, sem fingir sucesso |
| Transferência por não autorizado (`anon`/`authenticated`) | `42501` em preview/prepare/cancel; nada alterado |
| Invariante ≥1 proprietário | Verificada após todos os cenários e no estado final |

## Locks e deadlocks (`40P01`)

- Remoções/promoções serializam na linha da campainha com `FOR NO KEY UPDATE`: conflita entre si e com o DELETE da campainha, mas **não** com o `FOR KEY SHARE` que as FKs adquirem — foi isso que gerava parte dos `40P01` observados com `FOR UPDATE` na candidata anterior. Nos cenários acima, nenhum `40P01` ocorreu.
- O prepare trava campainhas por `id` e memberships por `(doorbell_id, user_id)`: ordem determinística entre prepares concorrentes.
- Resíduo teórico: o executor trava a linha-alvo de um DELETE/UPDATE de membership **antes** do trigger travar a campainha, enquanto o prepare trava campainha → memberships. Em corrida rara, o PostgreSQL pode detectar deadlock e abortar uma das transações com `40P01`. Isso **não** viola a invariante nem deixa parcial; o fluxo de aplicação repete o prepare (até 3×, backoff) e a operação abortada do outro lado pode ser repetida pelo usuário. Classificação: **PARCIAL** — contido e recuperável, não eliminado em toda corrida concebível.

## Atomicidade

- Prepare: transação única; bloqueio detectado sob lock antes de qualquer escrita; promoções e reatribuições de `owner_id` commitam juntas ou nada.
- Prepare + exclusão da conta: duas operações (banco + Auth Admin API), sem transação distribuída. Garantias: conta só é excluída após transferência commitada; falha posterior deixa co-propriedade repetível; exclusão fora do fluxo é abortada pelos triggers. Nunca órfã, nunca campainha apagada em cascata.
- Idempotência: repetir o prepare após sucesso é no-op seguro (testado); repetir o fluxo inteiro após falha da Admin API conclui.
