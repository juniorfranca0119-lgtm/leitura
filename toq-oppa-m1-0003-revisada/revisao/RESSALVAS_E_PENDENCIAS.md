# Ressalvas e pendências — revisão da candidata 0003

A M1 não está aprovada. A 0003 revisada não está aprovada nem aplicada. Nada foi alterado no Supabase real.

## Ressalvas técnicas

1. **PostgreSQL 16.16 vs 17.12** — testes isolados nesta rodada rodaram em 16.16 (binário 17 indisponível no ambiente). Revalidar a suíte em 17.12 isolado antes de aplicar. Risco avaliado como baixo (recursos estáveis), mas não verificado.
2. **Deadlock residual** — `40P01` continua concebível em corrida rara (ordem de locks do executor vs prepare). Contido: abort sem parcial, invariante preservada, retry no fluxo. Não eliminado em toda corrida.
3. **Preparação abandonada** — sem cancelamento, o usuário fica fora da escolha de sucessor de outras contas e continua co-proprietário das campainhas transferidas. Não há expiração automática. Decisão pendente: prazo/expiração e UX de cancelamento.
4. **Sem interface** — existe rota/módulo servidor de exclusão de conta, mas nenhuma tela no dashboard (preview, confirmação da transferência, bloqueio, cancelamento). Trabalho futuro.
5. **Rota depende da migration** — sem a 0003 aplicada, `/api/account/delete` responde erro sem excluir nada. O fluxo só passa a funcionar após aplicação autorizada.
6. **Security Advisor real não executado** — funções `SECURITY DEFINER` em `public` com EXECUTE só `service_role` seguem o padrão de `get_public_doorbell`; confirmar no painel após eventual aplicação autorizada, junto com RPCs como anon/authenticated/service_role e smoke test.
7. **Papéis privilegiados** — quem pode desabilitar triggers ou é superusuário continua fora do modelo de ameaça, como nas rodadas anteriores.
8. **Elegibilidade exige profile** — membro sem linha em `profiles` é inelegível. Se o produto quiser outro critério (ex.: conta confirmada, atividade recente), é decisão do Senhor Jun; a ordenação determinística permanece.

## Pendências de decisão/autorização do Senhor Jun

1. Revisar e, se aprovar, autorizar formalmente a **aplicação** da 0003 revisada (procedimento recomendado: `supabase db push`, transação única com histórico; antes, confirmar estado pós-0002 e `private` fora dos Exposed schemas; depois, Security Advisor + testes RPC + smoke test autorizado).
2. Decidir expiração/cancelamento de preparação abandonada e a UX de exclusão de conta.
3. Pendências anteriores que continuam abertas: habilitação do provedor Google, convite de membros, alteração de papel de membro (agora com proteção de rebaixamento do último proprietário, mas ainda sem policy de UPDATE para authenticated), retenção LGPD de 90 dias antes do beta, smoke test real da M1.

## Procedimento futuro de aplicação (somente após autorização específica)

1. Confirmar hashes das três migrations e estado real pós-0002, `private` não exposto.
2. Aplicar via `supabase db push` (transação + histórico `schema_migrations`).
3. Security Advisor, RPCs preview/prepare como anon/authenticated (devem negar) e service_role, smoke test com contas de teste autorizadas: criador único com elegível, sem elegível (bloqueio), co-proprietário, membro comum.
4. Monitorar logs por `23514`/`40P01` nos primeiros dias.
