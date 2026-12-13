# TOQ by OPPA — Etapa E: decisão formal da M1

Data: 13/12/2026  
Autoridade da decisão: Senhor Jun. Este documento prepara a decisão; não aprova a M1 por conta própria.

## Evidências a favor

- Etapa A: pacote auditado, hashes 86/86, lint/typecheck/build exit 0, testes 200/200 (mocks).
- Tela inicial Proprietário/Visitante/Entregador implementada localmente, testes 204/204, lint/typecheck/build exit 0.
- Etapa C: 0003 aplicada somente no dev, pós-checagens conferidas, Security Advisor 0/0/0.
- Etapa D transacional no dev real: 7/7, rollback integral, limpeza 0/0.
- D2 real no dev: login 200/200, campainha 201/200, membro 201, upload de fachada 200, URL assinada de 1 h aberta 200, RPCs preview/prepare/cancel 200, limpeza confirmada 0/0.
- 0004 de grants aplicada somente no dev após achado real de 403; `anon` sem DML, `authenticated` mínimo pelas policies, `service_role` DML.

## Ressalvas e pendências conhecidas

1. A1: `/api/bell/ring` consulta `doorbells` direto via `service_role` incluindo lat/lng, divergindo da regra da RPC pública. Alinhar ou formalizar exceção antes de exposição pública/M2.
2. A3: teto de retry no código é 5, efetivo atual 3.
3. Rota pública `/c/[code]` ainda não existe; visitante/entregador têm entrada na tela inicial, mas não a página final.
4. Magic Link/OTP por e-mail, Google OAuth, Turnstile na interface e handlers HTTP locais com sessão real não foram exercitados de ponta a ponta.
5. 0003 e 0004 aplicadas via SQL Editor, sem registro no histórico de migrations; reconciliar/versionar antes de CLI/`db push` ou outro ambiente.
6. Pacote da tela inicial e 0004 ainda não publicados em `main`; nenhum deploy; produção não acessada.
7. Retenção LGPD de 90 dias, interface de exclusão de conta, expiração de preparação abandonada, convite de membros e alteração de papel seguem pendentes de decisão/etapa própria.
8. Item de validação pausado permanece em etapa própria, com autorização expressa.

## Recomendação da Orion

**Aprovar a M1 com ressalvas**, entendendo M1 como base do proprietário validada no dev, e não como produto público pronto. As ressalvas acima viram condições obrigatórias antes de exposição pública, beta ou M2, conforme o caso.

## Decisão do Senhor Jun

- [x] Aprovo a M1 com as ressalvas acima. — Decisão do Senhor Jun em 13/12/2026: “Aprovo a M1 com as ressalvas acima”.
- [ ] Não aprovo a M1 ainda.
- [ ] Aprovo a M1 sem ressalvas.
