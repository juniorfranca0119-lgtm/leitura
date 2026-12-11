# Ressalvas e pendências

Projeto: TOQ by OPPA — M1 (NÃO aprovada; 0003 candidata não aprovada nem aplicada)
Commit-base: 15898b312ed78c155a51499d8b0c7b818166fe16 (leitura, toq-oppa-m1-ajustes-finais/)
Commit local novo: 518fe17744027bb40653200d3ef660e442dbae4f (sem push; agente principal fará)
Data: 2026-12-11

- Correção do DTO: **Corrigido e validado (mocks)**.
- M1 não aprovada; migration 0003 candidata não aprovada nem aplicada.
  Aprovação e eventual aplicação são exclusivas do Senhor Jun.
- Endpoint de cancelamento/preview/preparação dependem da 0003; sem ela,
  falham de forma segura. Nenhum fluxo real ativado.
- Pendências anteriores inalteradas: decisão/aplicação da 0003,
  expiração 72h, interface de exclusão, Google OAuth, convites, papel de
  membro, LGPD 90 dias, smoke real autorizado.
- Título de campainha com 9+ dígitos ou UUID/e-mail é neutralizado só
  neste DTO; dado no banco não é modificado.
