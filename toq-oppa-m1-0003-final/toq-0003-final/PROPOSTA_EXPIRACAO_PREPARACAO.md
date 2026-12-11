# Proposta de expiração de preparações abandonadas — NÃO implementada

Projeto: TOQ by OPPA — M1 (NÃO aprovada) · Candidata 0003 (NÃO aprovada, NÃO aplicada)
Commit-base obrigatório: `70902828f4b170969e949eea631413ab6566f39f` (leitura, `toq-oppa-m1-0003-revisada/`)
Código local conferido idêntico à base (src/ e migrations, diff vazio); commit local do app `47dd7e79`, sem alterações nesta rodada, sem push.
Hashes: 0001 `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e` · 0002 `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a` · 0003 candidata `867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6` (inalterada nesta rodada).
Supabase real: nenhum acesso, nenhum DDL, nenhuma operação real.

Aguardando decisão do Senhor Jun. Nenhuma expiração automática foi implementada nesta rodada.

Contexto: o registro em `private.account_deletion_preparations` serve para (a) não escolher como sucessor quem está saindo e (b) marcar transferência já feita. Ele **não** bloqueia o acesso do próprio usuário. Abandonar a preparação deixa co-propriedade (sucessor já promovido) — estado seguro, mas o usuário fica inelegível como sucessor de terceiros enquanto o registro existir.

| Prazo | Segurança | Concorrência | UX |
|---|---|---|---|
| 24 h | Janela curta de inelegibilidade; menor acúmulo de registros órfãos de intenção. Risco: usuário que demora a confirmar perde o "lugar" e um prepare posterior pode escolher outro sucessor (ainda determinístico e seguro). | Menos preparações pendentes simultâneas; menos exclusões de sucessores em cascata. | Pode surpreender quem volta no dia seguinte e vê a prévia mudar. |
| **72 h (recomendado)** | Equilíbrio: cobre fim de semana/falha de e-mail sem manter inelegibilidade por muito tempo. | Preparações pendentes tipicamente resolvidas ou expiradas antes de afetar terceiros. | Prazo comunicável ("sua preparação vale por 3 dias"). |
| 7 dias | Maior janela de inelegibilidade como sucessor; registros esquecidos por mais tempo. | Mais usuários simultaneamente inelegíveis em comunidades pequenas, podendo bloquear exclusões de terceiros sem elegível. | Mais confortável para o solicitante, pior para terceiros. |

Recomendação: **72 horas**, com expiração preguiçosa (considerar expirado ao ler, sem job) + limpeza oportunista, aviso na interface com o prazo, e cancelamento manual sempre disponível. A expiração remove só o registro — nunca desfaz transferência confirmada nem exclui conta/campainha. Implementação exige autorização específica (toca a candidata 0003 e o fluxo do app).
