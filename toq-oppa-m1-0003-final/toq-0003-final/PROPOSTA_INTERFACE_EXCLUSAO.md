# Proposta de interface de exclusão de conta — não ativada

Projeto: TOQ by OPPA — M1 (NÃO aprovada) · Candidata 0003 (NÃO aprovada, NÃO aplicada)
Commit-base obrigatório: `70902828f4b170969e949eea631413ab6566f39f` (leitura, `toq-oppa-m1-0003-revisada/`)
Código local conferido idêntico à base (src/ e migrations, diff vazio); commit local do app `47dd7e79`, sem alterações nesta rodada, sem push.
Hashes: 0001 `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e` · 0002 `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a` · 0003 candidata `867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6` (inalterada nesta rodada).
Supabase real: nenhum acesso, nenhum DDL, nenhuma operação real.

Mockup visual estático: `interface/proposta-interface-exclusao.html` (abrir no navegador; dados fictícios, nenhuma chamada ao Supabase, nenhum token).

## Fluxo proposto (sobre o backend já existente: preview/prepare/cancel + Admin API no servidor)
1. **Prévia** (`POST /api/account/delete` em modo preview, sessão autentica; `userId` nunca vem do corpo): lista campainhas afetadas, ação por campainha e quem recebe a propriedade (nome de exibição do sucessor, sem e-mail/telefone).
2. **Explicação antes da confirmação:** texto claro de que a transferência ocorre antes da exclusão, membros/dados são preservados e nenhuma campainha é apagada automaticamente; confirmação explícita (digitar senha ou confirmação reforçada, a decidir).
3. **Bloqueio sem elegível:** botão de excluir desabilitado, campainha(s) listada(s) e orientação: adicionar membro ou excluir explicitamente a campainha no painel, depois tentar de novo.
4. **Falha da Admin API:** estado `prepared_but_account_not_deleted` exibido sem fingir exclusão: "transferência concluída, conta ainda não excluída", com tentar novamente e cancelar preparação pendente.
5. **Cancelar preparação pendente:** ação visível enquanto houver registro; aviso de que cancelar não desfaz transferência já confirmada.
6. **Prazo:** se a expiração de 72 h for aprovada, mostrar validade da preparação.

## Segurança/privacidade
- Navegador nunca vê `service_role`, tokens administrativos nem IDs desnecessários; sucessores identificados por nome de exibição.
- Sem convites de membros e sem alteração de papéis nesta interface (fora de escopo).
- Estados de erro distinguem preview/prepare/Admin API e indicam se é seguro repetir.
- Acessibilidade: foco gerenciado no diálogo, textos de estado anunciados, botões com rótulos completos.

Classificação: **PENDENTE** (proposta para decisão; implementação/ativação exige autorização e a 0003 aplicada).
