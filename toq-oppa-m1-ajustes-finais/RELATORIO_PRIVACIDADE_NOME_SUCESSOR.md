# Privacidade do nome do sucessor — ajustes finais M1

Projeto: TOQ by OPPA — M1 (não aprovada; 0003 candidata, não aprovada nem aplicada)
Data: 2026-12-11
Commit-base: `91e6a336dcabd338027e4f0cc3771b42a08b569d` (leitura, `toq-oppa-m1-correcoes-finais/`)
Commit local: `6b1c58d403c42e37e052293340d0758a8fe02e61`

## Problema
`profiles.display_name` é campo livre e era devolvido como `successor_display_name` apenas com `trim()`. Um usuário poderia ter cadastrado e-mail ou telefone nesse campo, vazando dado privado ao navegador de outro membro.

## Correção
Nova função pura `safeSuccessorDisplayName()` em `toq/src/lib/account/delete-account.ts`, aplicada em duas camadas: na busca servidor (`server-deps.ts`, que só guarda nomes válidos) e na montagem do DTO (`toSafeAccountDeletionPlan`). Regra conservadora documentada no código:

- Só passa texto de até 60 caracteres, com pelo menos 2 letras, composto apenas por letras Unicode, espaços (normalizados), hífen, apóstrofo (reto ou tipográfico) e ponto, com no máximo 2 dígitos e nenhuma sequência de 3+ dígitos.
- Vira exatamente `Outro membro da campainha` se: vazio/nulo/não-texto, acima de 60 caracteres, caracteres de controle, padrão de e-mail ou qualquer `@`, padrão de UUID, URL, 7+ dígitos (telefone), formato telefônico com 4+ dígitos, símbolos/`_`/`<`/`>` etc., ou menos de 2 letras.
- Falha na consulta ao perfil já devolvia mapa vazio; o DTO usa a identificação neutra, sem vazar o erro.
- Nenhum dado de perfil foi modificado; RLS/permissões intactos; busca continua só no servidor; DTO seguro e fluxos preservados.

Compromisso assumido: nomes legítimos com números ou símbolos incomuns podem virar identificação neutra. É o comportamento seguro desejado; o nome real continua no banco, apenas não é exposto.

## Testes (mocks/unitários)
Novo `src/lib/account/successor-name.test.ts`, 32 testes: nome comum válido e normalização; vazio/nulo/tipos inválidos; e-mails; telefones BR com/sem +55, DDD, espaços, hífens, parênteses, internacional e 0800; UUID sozinho e embutido; URL; controle; texto excessivamente longo; falha na consulta ao perfil; JSON final completo sem e-mail, telefone, UUID do sucessor/usuário, `successor_user_id`, token ou `service_role`.

## Classificação
**Corrigido e validado** (unitários/mocks; fluxo real depende da 0003 não aplicada e não foi executado).
