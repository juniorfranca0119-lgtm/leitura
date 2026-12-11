# Ressalvas e pendências

- Correção do JSON malformado: **CORRIGIDA E VALIDADA** com mocks de dependências externas; nenhum teste no Supabase real.
- Comportamento definido: corpo vazio equivale a `{}`; corpo com bytes exige content-type JSON e JSON válido, senão 400 sem chamar a RPC.
- M1 não aprovada; migration 0003 candidata, não aprovada nem aplicada — decisão e eventual aplicação exclusivamente do Senhor Jun.
- Endpoint de cancelamento continua dependente da 0003: sem ela, 503 seguro.
- Pendências anteriores inalteradas: expiração de 72h da preparação, interface de exclusão de conta, Google OAuth, convites, papel de membro, LGPD 90 dias, smoke real autorizado.
- Publicação do pacote no GitHub pelo agente principal.
