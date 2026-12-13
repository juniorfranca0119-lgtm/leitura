-- =====================================================================
-- TOQ by OPPA — migration CANDIDATA 0003 REVISADA (NÃO APLICADA)
-- Último proprietário: remoção concorrente + exclusão de conta com
-- transferência de propriedade (decisão formal do Senhor Jun,
-- 11/12/2026).
--
-- Status: candidata revisada para revisão independente do Senhor Jun.
-- Esta autorização NÃO aprova a M1, NÃO aprova a 0003 e NÃO autoriza
-- aplicar esta migration no Supabase real. Não executar sem
-- autorização formal, expressa e específica de aplicação.
-- Versão anterior da candidata (substituída por esta revisão):
--   SHA-256 a0e48a876ad1bab3b21e069028f728e3b8565e38c0504437d742fbd96bc3b9ef
--   (permitia cascata de exclusão de conta deixar campainha órfã;
--    comportamento REVOGADO pela decisão de produto abaixo.)
--
-- Base obrigatória: estado pós-0001 + pós-0002 (ambas CONGELADAS).
--   SHA-256 da 0001_init.sql (Revisão 2):
--   ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e
--   SHA-256 da 0002_security_hardening.sql (final):
--   1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a
-- Nenhum byte das migrations 0001/0002 é alterado por este arquivo.
--
-- DECISÃO DE PRODUTO (Senhor Jun, 11/12/2026):
--   1. Último proprietário que pede exclusão da conta: transferir a
--      propriedade para outro membro elegível ANTES de excluir a conta.
--   2. Sem membro elegível: a conta NÃO é excluída; o usuário deve
--      excluir a campainha (explicitamente) ou alterar os membros antes.
--   3. Nunca deixar campainha sem proprietário por exclusão de conta.
--   4. Nunca excluir campainha automaticamente como efeito colateral
--      da exclusão da conta. Transferência preserva demais membros,
--      papéis e dados da campainha.
--
-- INVARIANTE: nenhuma transação pode persistir uma campainha existente
-- com zero proprietários, nem apagar uma campainha por cascata de
-- exclusão de conta.
--
-- MECANISMOS (defesa em profundidade):
--   A. public.toq_account_deletion_preview(uuid) — somente leitura,
--      EXECUTE apenas service_role: lista as campainhas afetadas, a
--      ação necessária e o sucessor determinístico, ou o bloqueio.
--   B. public.toq_prepare_account_deletion(uuid) — transacional,
--      EXECUTE apenas service_role: sob locks, revalida o plano; se
--      alguma campainha estiver bloqueada, levanta exceção SEM alterar
--      nada; senão promove sucessores e reatribui owner_id quando o
--      solicitante é o criador, tudo numa única transação (RPC).
--      Idempotente: repetir após falha posterior é seguro.
--      O fluxo de aplicação (servidor) só chama a Auth Admin API para
--      excluir a conta DEPOIS do sucesso desta função. A exclusão da
--      conta em si não é a mesma transação do banco da aplicação; a
--      atomicidade garantida é: ou a preparação inteira commita, ou
--      nada muda e a conta não é excluída pelo fluxo. Se a Admin API
--      falhar depois da preparação, o estado é co-propriedade (nunca
--      órfã) e a operação pode ser repetida.
--   C. Triggers como última linha de defesa, inclusive contra exclusão
--      de conta fora do fluxo (Admin API direta, SQL privilegiado):
--      - BEFORE DELETE em doorbell_members: remoção do último
--        proprietário é bloqueada mesmo em cascata de conta (a
--        permissão genérica por pg_trigger_depth() da candidata
--        anterior foi REMOVIDA). A única cascata permitida é a da
--        exclusão explícita da própria campainha, detectada porque a
--        linha pai já não existe na transação.
--      - BEFORE UPDATE em doorbell_members: rebaixamento owner->member
--        (ou troca de user_id/doorbell_id de um proprietário) do
--        último proprietário é bloqueado.
--      - BEFORE DELETE em doorbells: exclusão em cascata
--        (pg_trigger_depth() > 1, ou seja, vinda da exclusão da conta
--        do criador via FK owner_id) é bloqueada; exclusão explícita
--        da campainha (depth = 1, policy doorbells_delete_owner)
--        continua permitida.
--   D. private.prevent_owner_id_change() é substituída (mesmo OID,
--      trigger doorbells_owner_immutable intacto) para permitir a
--      reatribuição de owner_id SOMENTE dentro da transferência: a
--      função de preparação grava uma autorização de uso único em
--      private.owner_id_transfer_authorizations (tabela sem nenhum
--      privilégio para papéis da API), vinculada ao txid da transação,
--      e o trigger só aceita a troca se existir autorização exata
--      (campainha, antigo, novo, txid), consumindo-a. Um GUC não
--      bastaria: dentro de SECURITY DEFINER current_user é o dono da
--      função, e GUC pode ser ligado por quem tem SQL direto. Exige
--      ainda que o novo owner_id já seja proprietário da campainha.
--      Qualquer outro UPDATE de owner_id continua proibido.
--   E. Preparações pendentes são registradas em
--      private.account_deletion_preparations: quem já preparou a
--      exclusão da conta não é escolhido sucessor de outra conta
--      (evita ping-pong de owner_id entre dois proprietários que
--      excluem as contas ao mesmo tempo). Cancelar a preparação
--      (toq_cancel_account_deletion_preparation) remove o registro,
--      sem desfazer promoções/reatribuições já commitadas.
--
-- CRITÉRIO DETERMINÍSTICO DE SUCESSOR (sem arbitrariedade):
--   - Se já existe outro proprietário: nenhum membro é promovido; se o
--     solicitante é o criador (doorbells.owner_id), owner_id passa ao
--     outro proprietário mais antigo.
--   - Se o solicitante é o único proprietário: promove-se o membro
--     elegível mais antigo. Elegível = membership atual role='member',
--     user_id <> solicitante, conta existente em auth.users e profile
--     existente em public.profiles.
--   - Ordenação em todos os casos: doorbell_members.created_at ASC,
--     desempate user_id ASC. Mesmo estado => mesmo sucessor.
--   - A membership do solicitante NÃO é removida na preparação: ela
--     cai na cascata da exclusão da conta (já não é a última). Se a
--     exclusão da conta não se completar, o solicitante continua
--     proprietário ao lado do sucessor — sem perda de acesso e sem
--     órfã. A interface deve confirmar a transferência antes.
--
-- LOCKS E DEADLOCKS: remoções/promoções serializam na linha da
-- campainha com FOR NO KEY UPDATE (conflita entre si e com DELETE da
-- campainha, mas não com o FOR KEY SHARE das FKs, reduzindo os
-- deadlocks 40P01 observados com FOR UPDATE). A preparação trava as
-- campainhas em ordem de id e depois as memberships em ordem
-- (doorbell_id, user_id). Como o executor trava a linha-alvo de um
-- DELETE/UPDATE antes do trigger, ordens inversas residuais podem
-- gerar 40P01 em corridas raras: a transação abortada não persiste
-- estado parcial e a invariante se mantém; o chamador deve repetir
-- com backoff (o fluxo de aplicação repete a preparação).
--
-- SEGURANÇA: funções SECURITY DEFINER com search_path='', referências
-- qualificadas, sem SQL dinâmico. As duas funções públicas seguem o
-- padrão de public.get_public_doorbell: schema public (para RPC do
-- servidor) com EXECUTE revogado de PUBLIC/anon/authenticated e
-- concedido só a service_role — nunca chamáveis pelo navegador com a
-- Publishable Key nem por usuário autenticado. Funções de trigger em
-- private, sem EXECUTE para papéis da API. Nenhuma mensagem de erro
-- contém e-mail/telefone; o DETAIL do bloqueio contém apenas ids e
-- títulos das campainhas do próprio solicitante, para o servidor
-- informar o que precisa ser resolvido.
--
-- ATOMICIDADE DO ARQUIVO: sem BEGIN/COMMIT; todas as instruções são
-- compatíveis com uma única transação. Método futuro recomendado,
-- SOMENTE após autorização específica: `supabase db push`. O arquivo
-- é reaplicável sobre o mesmo estado (create or replace / drop
-- trigger if exists), mas o caminho normal é uma única aplicação via
-- histórico de migrations.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. Último proprietário: remoção (DELETE) — sem permissão de cascata
-- ---------------------------------------------------------------------
create or replace function private.prevent_last_owner_removal()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_other_owners integer;
begin
  if old.role <> 'owner' then
    return old;
  end if;

  -- Serializa remoções de proprietários da mesma campainha. Se a linha
  -- pai não existe nesta transação, é a cascata da exclusão explícita
  -- da própria campainha (ou limpeza de órfão): permitir. Na cascata
  -- de exclusão de CONTA a campainha existe, o lock é obtido e a
  -- recontagem abaixo bloqueia a remoção do último proprietário,
  -- abortando a exclusão da conta inteira (rollback).
  perform 1
    from public.doorbells
   where id = old.doorbell_id
     for no key update;

  if not found then
    return old;
  end if;

  select count(*)
    into v_other_owners
    from public.doorbell_members
   where doorbell_id = old.doorbell_id
     and role = 'owner'
     and user_id <> old.user_id;

  if v_other_owners = 0 then
    raise exception 'ultimo proprietario nao pode ser removido'
      using errcode = '23514',
            constraint = 'doorbell_members_last_owner',
            hint = 'Transfira a propriedade ou exclua a campainha antes.';
  end if;

  return old;
end;
$$;

comment on function private.prevent_last_owner_removal() is
  'Trigger BEFORE DELETE (0003 revisada): impede persistir campainha existente sem proprietario, inclusive em cascata de exclusao de conta. So permite a cascata da exclusao explicita da propria campainha (linha pai inexistente na transacao).';

revoke all on function private.prevent_last_owner_removal()
  from public, anon, authenticated, service_role;

drop trigger if exists doorbell_members_prevent_last_owner_removal
  on public.doorbell_members;

create trigger doorbell_members_prevent_last_owner_removal
  before delete on public.doorbell_members
  for each row
  execute function private.prevent_last_owner_removal();

-- ---------------------------------------------------------------------
-- 2. Último proprietário: rebaixamento / troca de identidade (UPDATE)
-- ---------------------------------------------------------------------
create or replace function private.prevent_last_owner_demotion()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_other_owners integer;
begin
  if old.role <> 'owner' then
    return new;
  end if;
  if new.role = 'owner'
     and new.user_id = old.user_id
     and new.doorbell_id = old.doorbell_id then
    return new;
  end if;

  perform 1
    from public.doorbells
   where id = old.doorbell_id
     for no key update;

  if not found then
    return new;
  end if;

  select count(*)
    into v_other_owners
    from public.doorbell_members
   where doorbell_id = old.doorbell_id
     and role = 'owner'
     and user_id <> old.user_id;

  if v_other_owners = 0 then
    raise exception 'ultimo proprietario nao pode ser rebaixado'
      using errcode = '23514',
            constraint = 'doorbell_members_last_owner',
            hint = 'Transfira a propriedade antes de rebaixar o ultimo proprietario.';
  end if;

  return new;
end;
$$;

comment on function private.prevent_last_owner_demotion() is
  'Trigger BEFORE UPDATE (0003 revisada): impede rebaixar ou trocar a identidade do ultimo proprietario de uma campainha existente.';

revoke all on function private.prevent_last_owner_demotion()
  from public, anon, authenticated, service_role;

drop trigger if exists doorbell_members_prevent_last_owner_demotion
  on public.doorbell_members;

create trigger doorbell_members_prevent_last_owner_demotion
  before update of role, user_id, doorbell_id on public.doorbell_members
  for each row
  execute function private.prevent_last_owner_demotion();

-- ---------------------------------------------------------------------
-- 3. Campainha nunca é apagada por cascata de exclusão de conta
-- ---------------------------------------------------------------------
create or replace function private.prevent_doorbell_cascade_delete()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  -- depth = 1: DELETE direto/explícito da campainha (policy
  -- doorbells_delete_owner ou operação privilegiada deliberada).
  -- depth > 1: cascata de FK — a única FK que apaga doorbells é
  -- doorbells.owner_id <- auth.users (exclusão da conta do criador).
  if pg_catalog.pg_trigger_depth() > 1 then
    raise exception 'campainha nao pode ser excluida pela exclusao da conta'
      using errcode = '23514',
            constraint = 'doorbells_account_deletion_blocked',
            hint = 'Transfira a propriedade ou exclua a campainha explicitamente antes de excluir a conta.';
  end if;
  return old;
end;
$$;

comment on function private.prevent_doorbell_cascade_delete() is
  'Trigger BEFORE DELETE em doorbells (0003 revisada): bloqueia exclusao de campainha em cascata de conta do criador; exclusao explicita continua permitida.';

revoke all on function private.prevent_doorbell_cascade_delete()
  from public, anon, authenticated, service_role;

drop trigger if exists doorbells_prevent_cascade_delete
  on public.doorbells;

create trigger doorbells_prevent_cascade_delete
  before delete on public.doorbells
  for each row
  execute function private.prevent_doorbell_cascade_delete();

-- ---------------------------------------------------------------------
-- 4. owner_id: imutável, exceto reatribuição controlada na transferência
--    (substitui a função da 0001 movida para private pela 0002;
--     o trigger doorbells_owner_immutable continua o mesmo)
-- ---------------------------------------------------------------------
create table if not exists private.owner_id_transfer_authorizations (
  doorbell_id  uuid not null,
  old_owner_id uuid not null,
  new_owner_id uuid not null,
  txid         bigint not null,
  primary key (doorbell_id, txid)
);
revoke all on table private.owner_id_transfer_authorizations
  from public, anon, authenticated, service_role;

create table if not exists private.account_deletion_preparations (
  user_id     uuid primary key references auth.users (id) on delete cascade,
  prepared_at timestamptz not null default pg_catalog.now()
);
revoke all on table private.account_deletion_preparations
  from public, anon, authenticated, service_role;

create or replace function private.prevent_owner_id_change()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_authorized integer;
begin
  if old.owner_id is not distinct from new.owner_id then
    return new;
  end if;

  delete from private.owner_id_transfer_authorizations a
   where a.doorbell_id = old.id
     and a.old_owner_id = old.owner_id
     and a.new_owner_id = new.owner_id
     and a.txid = pg_catalog.txid_current();
  get diagnostics v_authorized = row_count;

  if v_authorized = 1
     and exists (
       select 1
         from public.doorbell_members m
        where m.doorbell_id = old.id
          and m.user_id = new.owner_id
          and m.role = 'owner'
     ) then
    return new;
  end if;

  raise exception 'owner_id não pode ser alterado';
end;
$$;

comment on function private.prevent_owner_id_change() is
  'Trigger BEFORE UPDATE em doorbells (0001/0002, revisada na 0003 candidata): owner_id imutavel, exceto reatribuicao autorizada de uso unico gravada pela transferencia na mesma transacao, com novo owner_id ja proprietario.';

revoke all on function private.prevent_owner_id_change()
  from public, anon, authenticated, service_role;

-- ---------------------------------------------------------------------
-- 5. Plano de exclusão de conta (lógica compartilhada preview/prepare)
--    Retorna jsonb; não altera nada. Quem chama com locks é o prepare.
-- ---------------------------------------------------------------------
create or replace function private.account_deletion_plan(p_user uuid)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_items jsonb := '[]'::jsonb;
  v_can_delete boolean := true;
  r record;
  v_other_owner uuid;
  v_eligible uuid;
  v_successor uuid;
  v_action text;
begin
  if not exists (select 1 from auth.users u where u.id = p_user) then
    raise exception 'conta nao encontrada' using errcode = 'P0002';
  end if;

  for r in
    select d.id, d.title, d.owner_id
      from public.doorbells d
     where d.owner_id = p_user
        or exists (
             select 1 from public.doorbell_members m
              where m.doorbell_id = d.id
                and m.user_id = p_user
                and m.role = 'owner'
           )
     order by d.id
  loop
    select m.user_id into v_other_owner
      from public.doorbell_members m
     where m.doorbell_id = r.id
       and m.role = 'owner'
       and m.user_id <> p_user
       and not exists (
             select 1 from private.account_deletion_preparations pr
              where pr.user_id = m.user_id
           )
     order by m.created_at asc, m.user_id asc
     limit 1;

    select m.user_id into v_eligible
      from public.doorbell_members m
     where m.doorbell_id = r.id
       and m.role = 'member'
       and m.user_id <> p_user
       and exists (select 1 from auth.users u where u.id = m.user_id)
       and exists (select 1 from public.profiles p where p.id = m.user_id)
       and not exists (
             select 1 from private.account_deletion_preparations pr
              where pr.user_id = m.user_id
           )
     order by m.created_at asc, m.user_id asc
     limit 1;

    if v_other_owner is not null then
      v_successor := v_other_owner;
      v_action := case when r.owner_id = p_user
                       then 'reassign_owner_id' else 'none' end;
    elsif v_eligible is not null then
      v_successor := v_eligible;
      v_action := case when r.owner_id = p_user
                       then 'promote_and_reassign' else 'promote_member' end;
    else
      v_successor := null;
      v_action := 'blocked';
      v_can_delete := false;
    end if;

    v_items := v_items || pg_catalog.jsonb_build_object(
      'doorbell_id', r.id,
      'title', r.title,
      'action', v_action,
      'successor_user_id', v_successor
    );
  end loop;

  return pg_catalog.jsonb_build_object(
    'user_id', p_user,
    'can_delete', v_can_delete,
    'doorbells', v_items
  );
end;
$$;

comment on function private.account_deletion_plan(uuid) is
  'Plano somente leitura da exclusao de conta (0003 revisada): acao por campainha e sucessor deterministico (created_at, user_id). Uso interno das funcoes publicas service_role-only.';

revoke all on function private.account_deletion_plan(uuid)
  from public, anon, authenticated, service_role;

-- ---------------------------------------------------------------------
-- 6. Preview (somente leitura) — RPC do servidor, só service_role
-- ---------------------------------------------------------------------
create or replace function public.toq_account_deletion_preview(p_user uuid)
returns jsonb
language sql
stable
security definer
set search_path = ''
as $$
  select private.account_deletion_plan(p_user);
$$;

comment on function public.toq_account_deletion_preview(uuid) is
  'Preview da exclusao de conta (0003 revisada): lista campainhas, acoes e sucessores ou bloqueios. EXECUTE somente service_role; chamar apenas do servidor apos autenticar o solicitante.';

revoke all on function public.toq_account_deletion_preview(uuid)
  from public, anon, authenticated;
grant execute on function public.toq_account_deletion_preview(uuid)
  to service_role;

-- ---------------------------------------------------------------------
-- 7. Preparação transacional da exclusão de conta — só service_role
--    Transfere propriedade; NÃO exclui a conta (isso é a Auth Admin
--    API, chamada pelo servidor somente após o sucesso daqui).
-- ---------------------------------------------------------------------
create or replace function public.toq_prepare_account_deletion(p_user uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_plan jsonb;
  v_blocked jsonb;
  item jsonb;
  v_doorbell uuid;
  v_successor uuid;
  v_action text;
  v_rows integer;
begin
  if not exists (select 1 from auth.users u where u.id = p_user) then
    raise exception 'conta nao encontrada' using errcode = 'P0002';
  end if;

  -- Locks em ordem determinística: campainhas por id, depois
  -- memberships por (doorbell_id, user_id). Serializa contra remoção
  -- de membros/proprietários e exclusão de campainha concorrentes
  -- (deadlock residual 40P01 aborta sem parcial; repetir).
  perform 1
    from public.doorbells d
   where d.owner_id = p_user
      or exists (
           select 1 from public.doorbell_members m
            where m.doorbell_id = d.id
              and m.user_id = p_user
              and m.role = 'owner'
         )
   order by d.id
     for no key update;

  perform 1
    from public.doorbell_members m
   where m.doorbell_id in (
           select d.id from public.doorbells d
            where d.owner_id = p_user
               or exists (
                    select 1 from public.doorbell_members m2
                     where m2.doorbell_id = d.id
                       and m2.user_id = p_user
                       and m2.role = 'owner'
                  )
         )
   order by m.doorbell_id, m.user_id
     for update;

  -- Revalida sob lock. Bloqueio em qualquer campainha aborta tudo,
  -- antes de qualquer alteração (sem estado parcial).
  v_plan := private.account_deletion_plan(p_user);

  if not (v_plan ->> 'can_delete')::boolean then
    select pg_catalog.jsonb_agg(i)
      into v_blocked
      from pg_catalog.jsonb_array_elements(v_plan -> 'doorbells') i
     where i ->> 'action' = 'blocked';
    raise exception 'exclusao de conta bloqueada: campainha sem membro elegivel'
      using errcode = '23514',
            constraint = 'account_deletion_blocked',
            detail = v_blocked::text,
            hint = 'Exclua a campainha ou adicione um membro elegivel antes de excluir a conta.';
  end if;

  insert into private.account_deletion_preparations (user_id)
  values (p_user)
  on conflict (user_id) do update set prepared_at = pg_catalog.now();

  for item in
    select i from pg_catalog.jsonb_array_elements(v_plan -> 'doorbells') i
  loop
    v_doorbell := (item ->> 'doorbell_id')::uuid;
    v_successor := nullif(item ->> 'successor_user_id', '')::uuid;
    v_action := item ->> 'action';

    if v_action in ('promote_member', 'promote_and_reassign') then
      update public.doorbell_members
         set role = 'owner'
       where doorbell_id = v_doorbell
         and user_id = v_successor
         and role = 'member';
      get diagnostics v_rows = row_count;
      if v_rows <> 1 then
        raise exception 'transferencia de propriedade falhou'
          using errcode = '40001',
                hint = 'Estado alterado concorrentemente; repita a operacao.';
      end if;
    end if;

    if v_action in ('reassign_owner_id', 'promote_and_reassign') then
      insert into private.owner_id_transfer_authorizations
        (doorbell_id, old_owner_id, new_owner_id, txid)
      values (v_doorbell, p_user, v_successor, pg_catalog.txid_current());
      update public.doorbells
         set owner_id = v_successor
       where id = v_doorbell
         and owner_id = p_user;
      get diagnostics v_rows = row_count;
      if v_rows <> 1 then
        raise exception 'transferencia de propriedade falhou'
          using errcode = '40001',
                hint = 'Estado alterado concorrentemente; repita a operacao.';
      end if;
    end if;
  end loop;

  return v_plan || pg_catalog.jsonb_build_object('prepared', true);
end;
$$;

comment on function public.toq_prepare_account_deletion(uuid) is
  'Preparacao transacional da exclusao de conta (0003 revisada): transfere propriedade ao sucessor deterministico e reatribui owner_id do criador; bloqueia sem parcial se nao houver elegivel. Nao exclui a conta. EXECUTE somente service_role, apenas do servidor.';

revoke all on function public.toq_prepare_account_deletion(uuid)
  from public, anon, authenticated;
grant execute on function public.toq_prepare_account_deletion(uuid)
  to service_role;

-- ---------------------------------------------------------------------
-- 8. Cancelar preparação pendente — só service_role
--    Remove o registro (o usuário volta a poder ser sucessor); NÃO
--    desfaz promoções/reatribuições já commitadas.
-- ---------------------------------------------------------------------
create or replace function public.toq_cancel_account_deletion_preparation(p_user uuid)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_rows integer;
begin
  delete from private.account_deletion_preparations where user_id = p_user;
  get diagnostics v_rows = row_count;
  return v_rows = 1;
end;
$$;

comment on function public.toq_cancel_account_deletion_preparation(uuid) is
  'Cancela o registro de preparacao de exclusao de conta (0003 revisada). Nao desfaz transferencias ja commitadas. EXECUTE somente service_role.';

revoke all on function public.toq_cancel_account_deletion_preparation(uuid)
  from public, anon, authenticated;
grant execute on function public.toq_cancel_account_deletion_preparation(uuid)
  to service_role;
