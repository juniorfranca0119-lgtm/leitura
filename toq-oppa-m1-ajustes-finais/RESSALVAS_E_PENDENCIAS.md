# Ressalvas e pendências — ajustes finais M1

Data: 2026-12-11.

- M1 não aprovada; migration 0003 candidata, não aprovada nem aplicada. Aprovação e eventual aplicação são exclusivas do Senhor Jun.
- Testes desta rodada: unitários/mocks na aplicação e PostgreSQL 17.12 isolado (binário embutido, não a build do Supabase). Nenhum teste no Supabase real; nenhum DDL, exclusão real, deploy ou alteração de configuração.
- Nome do sucessor: validação conservadora pode substituir nomes legítimos incomuns pela identificação neutra. Sem impacto no banco.
- Pendências anteriores inalteradas: decisão/aplicação da 0003, expiração de 72h da preparação (não implementada), interface de exclusão de conta, Google OAuth, convites, alteração de papéis de membros, retenção LGPD de 90 dias e smoke test real autorizado.
- Repositório leitura é público; pacote sem credenciais, `.env.local` ou segredos.
