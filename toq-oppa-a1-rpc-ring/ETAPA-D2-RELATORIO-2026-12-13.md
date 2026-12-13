# TOQ by OPPA — Etapa D2: cobertura real no dev

Data: 13/12/2026  
Ambiente: Supabase dev `toq-by-oppa-dev` (`sa-east-1`)  
Autorizações do Senhor Jun: D2 com usuário/dados temporários e limpeza ao final; aplicação da 0004 de grants somente no dev e repetição da D2.

## Achado que bloqueou a primeira rodada

Login real de dois usuários temporários respondeu 200, mas criar/ler campainha com sessão real respondeu 403. Conferência somente leitura: `anon`, `authenticated` e `service_role` só tinham `REFERENCES/TRIGGER/TRUNCATE` nas 6 tabelas `public`, sem `SELECT/INSERT/UPDATE/DELETE`. Os usuários temporários dessa rodada foram removidos (200/200).

## 0004 de grants aplicada somente no dev

Arquivo: `d2/0004_table_grants.sql`, 27 linhas, SHA-256 `6781454c8cff245e2339c3729de363c9f50f056eb5f9ee705c11f8ea1f31d2c0`.

Execução única no SQL Editor do dev: “Success. No rows returned”. Pós-checagem: 37 privilégios DML — `anon` nenhum; `authenticated` 13, somente o que as policies existentes permitem; `service_role` 24, DML nas 6 tabelas. Ressalva: execução via SQL Editor não registra a 0004 no histórico de migrations; reconciliar antes de CLI/`db push`, nunca reaplicar às cegas.

## D2 repetida — resultados reais

- Criação de usuários temporários owner/member: 200/200.
- Login real owner/member: 200/200.
- Criação de campainha com sessão real: 201; leitura: 200, título “D2 Teste”.
- Adição de membro: 201.
- Upload da foto de fachada no bucket privado `facades`: 200; vínculo na campainha: 204.
- URL assinada de 1 h: 200, presente; abertura da URL: 200, 283 bytes.
- RPC `toq_account_deletion_preview`: 200, `can_delete=true`, ação `promote_and_reassign`.
- RPC `toq_prepare_account_deletion`: 200, `prepared=true`.
- RPC `toq_cancel_account_deletion_preparation`: 200, resultado `true`.
- Limpeza: exclusão da fachada 200; exclusão da campainha 200 com 1 linha; exclusão dos usuários 200/200.
- Confirmação posterior somente leitura: campainhas “D2 Teste” = 0; usuários `toq-d2-*` = 0.

Evidência: `d2/evidencia-2026-12-13.json` (sem senhas, tokens ou chaves).

## Ressalvas

- Login testado por senha de usuário temporário criado administrativamente; Magic Link/OTP pela interface e envio de e-mail não foram exercitados.
- Handlers HTTP locais da aplicação com sessão real não foram exercitados; as chamadas reais foram Auth, Data API/RLS, Storage e RPCs.
- A 0004 precisa entrar no pacote/versionamento formal e no histórico de migrations antes de qualquer outro ambiente.
- M1 segue NÃO aprovada; nenhum deploy; produção não acessada; `main` não alterada.

## Situação final

**APTO COM RESSALVAS** para a decisão formal da M1 (Etapa E), considerando as ressalvas acima e os achados anteriores A1–A3.
