# Auditoria de segurança da candidata 0003 — rodada final

Projeto: TOQ by OPPA — M1 (NÃO aprovada) · Candidata 0003 (NÃO aprovada, NÃO aplicada)
Commit-base obrigatório: `70902828f4b170969e949eea631413ab6566f39f` (leitura, `toq-oppa-m1-0003-revisada/`)
Código local conferido idêntico à base (src/ e migrations, diff vazio); commit local do app `47dd7e79`, sem alterações nesta rodada, sem push.
Hashes: 0001 `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e` · 0002 `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a` · 0003 candidata `867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6` (inalterada nesta rodada).
Supabase real: nenhum acesso, nenhum DDL, nenhuma operação real.

## Resultado: VALIDADO em PG 17.12 isolado
Funções auditadas: `private.prevent_last_owner_removal`, `private.prevent_last_owner_demotion`, `private.prevent_doorbell_cascade_delete`, `private.prevent_owner_id_change`, `private.account_deletion_plan`, `public.toq_account_deletion_preview`, `public.toq_prepare_account_deletion`, `public.toq_cancel_account_deletion_preparation`.

Verificado por catálogo e por tentativas reais como cada papel no cluster isolado:
- As 8 funções são SECURITY DEFINER com `search_path=''` (`proconfig` conferido), referências qualificadas, sem SQL dinâmico.
- RPCs públicas: `anon` e `authenticated` recebem **42501** nas três; só `service_role` executa. Tentativas negadas não alteram estado.
- Tabelas e funções `private`: inacessíveis para anon/authenticated/service_role (42501, sem USAGE no schema).
- Exclusão de conta fora do fluxo (DELETE direto em auth.users simulando Admin API direta): bloqueada com rollback — criador único, único proprietário não-criador e criador com co-proprietário (campainha não apaga em cascata).
- Exclusão explícita da campainha: proprietário consegue (RLS), membro comum recebe 0 linhas.
- `owner_id`: UPDATE direto bloqueado; GUC não autoriza; autorização de uso único com txid errado não autoriza; autorização correta com sucessor não-proprietário é bloqueada. Só a transferência do prepare reatribui, consumindo a autorização.
- Sem escalada por SECURITY DEFINER/GUC/permissões encontrada nos testes; mensagens de erro sem e-mail/telefone (DETAIL só ids/títulos das campainhas do solicitante).
- Ressalvas: papéis que desabilitam triggers (superusuário) estão fora do alcance, como em qualquer desenho por trigger; build do Supabase real não foi testada (BLOQUEADO POR AUTORIZAÇÃO).
