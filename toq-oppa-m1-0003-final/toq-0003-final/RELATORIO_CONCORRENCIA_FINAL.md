# Concorrência e deadlocks — rodada final

Projeto: TOQ by OPPA — M1 (NÃO aprovada) · Candidata 0003 (NÃO aprovada, NÃO aplicada)
Commit-base obrigatório: `70902828f4b170969e949eea631413ab6566f39f` (leitura, `toq-oppa-m1-0003-revisada/`)
Código local conferido idêntico à base (src/ e migrations, diff vazio); commit local do app `47dd7e79`, sem alterações nesta rodada, sem push.
Hashes: 0001 `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e` · 0002 `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a` · 0003 candidata `867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6` (inalterada nesta rodada).
Supabase real: nenhum acesso, nenhum DDL, nenhuma operação real.

## Resultado: invariante VALIDADO; eliminação total de deadlock PARCIALMENTE VALIDADO (limitação documentada)
Método: PostgreSQL 17.12 isolado, duas conexões reais com barreira de largada simultânea, **N=12 repetições por cenário crítico** (não é prova de ausência de deadlock; é busca de intermitência). Em todas as execuções: rollback integral da transação abortada e invariante ≥1 proprietário preservada; nenhuma campainha órfã persistida.

| Cenário | Resultado | Erros observados |
|---|---|---|
| Dois proprietários saindo | 12/12, resta exatamente 1 | 23514 ×12 (bloqueio correto do último) |
| Remover co-proprietário × prepare do criador | 12/12 invariante | 40P01 ocasional (1 em uma das rodadas) |
| Dois prepare simultâneos | 12/12, sucessor final é o membro | — |
| Prepare × remoção do elegível único | 12/12; conta só exclui sem órfã (se elegível some, exclusão bloqueia 23514) | 23514 |
| Prepare × exclusão explícita da campainha | 12/12 invariante | — |
| Rebaixar co-proprietário × prepare | 12/12 invariante | — |
| Conta do criador sem prepare × saída do co-proprietário | 12/12, campainha e conta preservadas | 23514 ×12 |
| Múltiplas campainhas, prepare A × prepare B | 12/12 invariante nas duas | — |
| Excluir campainha × sair do proprietário | 12/12 invariante | **40P01 na maioria das repetições** (11–12 de 12 por rodada) |
| Duas preparações do mesmo usuário | 12/12 idempotente | — |

Totais por rodada completa: 23514 ×36 (bloqueios de proteção, esperados) e 40P01 ×11–15 (varia entre rodadas), nenhum 40001 observado.

## Deadlock residual 40P01 — análise
- Onde: principalmente exclusão explícita da campainha concorrente com remoção de membership. O executor trava a linha-alvo do DELETE/UPDATE antes do trigger; a trigger trava a linha pai (`FOR NO KEY UPDATE`) e a exclusão da campainha trava pai→filhos em ordem inversa. É estrutural com triggers BEFORE por linha: eliminar exigiria mudar o desenho (ex.: locks prévios no fluxo de aplicação para toda remoção, o que não cobre SQL direto/Admin API).
- Efeito: uma das transações aborta com 40P01, **sem estado parcial** e sem violar a invariante. Não é perda de dados; é falha transitória recuperável.
- Não enfraquecemos RLS nem proteções para "resolver" o deadlock.
- Estratégia de recuperação (já no fluxo de aplicação para o prepare; recomendada para exclusão de campainha/saída): retry com backoff exponencial curto e jitter em 40P01/40001, máximo de tentativas com mensagem clara ao usuário ("operação concorrente, tente novamente"). O `delete-account.ts` já repete o prepare em 40P01/40001.
- Classificação: **PARCIALMENTE VALIDADO** — deadlock residual conhecido, documentado e recuperável; ausência de deadlocks NÃO é declarada.
