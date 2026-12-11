-- =====================================================================
-- TOQ by OPPA — migration complementar 0002: endurecimento de segurança
-- (Security Advisor / privilégios de funções)
--
-- Base: 0001_init.sql Revisão 2 (CONGELADA — não alterar).
--   SHA-256 da 0001: ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e
--
-- Esta migration NÃO altera tabelas, colunas, políticas, triggers,
-- buckets, publicação Realtime nem contratos públicos. Ela apenas:
--   (a) redefine as funções com search_path vazio e referências de
--       schema totalmente qualificadas;
--   (b) restringe EXECUTE direto nas funções (revoga de PUBLIC/anon e,
--       nas funções de trigger, também de authenticated/service_role;
--       os testes em PostgreSQL 17 isolado comprovaram que os triggers
--       continuam a disparar sem EXECUTE — ver relatório de testes);
--   (c) corrige gen_short_code para usar extensions.gen_random_bytes;
--   (d) impede que is_last_owner revele informação a usuários sem
--       relação com a campainha.
--
-- Redigida a partir da especificação do usuário (nenhum arquivo-fonte
-- de proposta foi localizado no workspace); revisada criticamente e
-- validada por testes em PostgreSQL 17 isolado.
--
-- NÃO EXECUTAR sem autorização expressa. A aplicação futura depende de
-- aprovação formal do senhor Jun.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. gen_short_code — DEFAULT de doorbells.short_code
--    Antes: sem search_path; usava gen_random_bytes sem qualificar
--    (B11). Depois: search_path vazio; extensions.gen_random_bytes.
--    NÃO é SECURITY DEFINER (sem justificativa para mudar).
--    EXECUTE mantido para authenticated (o DEFAULT é avaliado durante
--    o INSERT do usuário) e service_role (inserts administrativos).
--    Revogado de PUBLIC e anon.
--    Corpo inalterado em semântica: mesmo alfabeto (31 caracteres, sem
--    0/o/1/l/i) e mesmo comprimento padrão (8).
-- ---------------------------------------------------------------------
create or replace function public.gen_short_code(len int default 8)
returns text
language plpgsql
volatile
set search_path = ''
as $$
declare
  alphabet constant text := 'abcdefghjkmnpqrstuvwxyz23456789';
  bytes bytea := extensions.gen_random_bytes(len);
  result text := '';
  i int;
begin
  for i in 0 .. len - 1 loop
    result := result || substr(alphabet, (get_byte(bytes, i) % length(alphabet)) + 1, 1);
  end loop;
  return result;
end;
$$;

revoke all on function public.gen_short_code(int) from public;
revoke all on function public.gen_short_code(int) from anon;
grant execute on function public.gen_short_code(int) to authenticated, service_role;

-- ---------------------------------------------------------------------
-- 2. set_updated_at — função de trigger (doorbells_updated_at)
--    Antes: sem search_path. Depois: search_path vazio (usa só now(),
--    do pg_catalog, que é sempre pesquisado mesmo com search_path vazio).
--    NÃO é SECURITY DEFINER (sem justificativa para mudar).
--    EXECUTE revogado de PUBLIC, anon, authenticated e service_role:
--    funções de trigger não precisam de EXECUTE para disparar (o
--    sistema as invoca diretamente, sem checagem de ACL) — comprovado
--    por testes em PostgreSQL 17 isolado (sonda 5/5 e relatório de
--    testes, itens 15 e A). Se um dia for necessário chamá-la
--    diretamente, conceda EXECUTE explicitamente ao papel que precisar.
-- ---------------------------------------------------------------------
create or replace function public.set_updated_at()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  new.updated_at := now();
  return new;
end;
$$;

revoke all on function public.set_updated_at() from public, anon, authenticated, service_role;

-- ---------------------------------------------------------------------
-- 3. handle_new_user — trigger em auth.users (cria o profile)
--    Antes: SECURITY DEFINER, search_path = public.
--    Depois: SECURITY DEFINER, search_path vazio. Referências já
--    qualificadas (public.profiles; coalesce/split_part são pg_catalog).
--    EXECUTE revogado de PUBLIC, anon, authenticated e service_role
--    (função de trigger; ver nota na seção 2).
-- ---------------------------------------------------------------------
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  insert into public.profiles (id, display_name)
  values (new.id, coalesce(new.raw_user_meta_data ->> 'name', split_part(new.email, '@', 1)))
  on conflict (id) do nothing;
  return new;
end;
$$;

revoke all on function public.handle_new_user() from public, anon, authenticated, service_role;

-- ---------------------------------------------------------------------
-- 4. add_owner_as_member — trigger em doorbells (dono entra como owner)
--    Antes: SECURITY DEFINER, search_path = public.
--    Depois: SECURITY DEFINER, search_path vazio. Referência já
--    qualificada (public.doorbell_members).
--    EXECUTE revogado de PUBLIC, anon, authenticated e service_role
--    (função de trigger; ver nota na seção 2).
-- ---------------------------------------------------------------------
create or replace function public.add_owner_as_member()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  insert into public.doorbell_members (doorbell_id, user_id, role)
  values (new.id, new.owner_id, 'owner')
  on conflict do nothing;
  return new;
end;
$$;

revoke all on function public.add_owner_as_member() from public, anon, authenticated, service_role;

-- ---------------------------------------------------------------------
-- 5. prevent_owner_id_change — trigger em doorbells (owner_id imutável)
--    Antes: SECURITY DEFINER, search_path = public.
--    Depois: SECURITY DEFINER, search_path vazio. Não acessa tabelas
--    nem usa nomes não qualificados (só compara OLD/NEW).
--    EXECUTE revogado de PUBLIC, anon, authenticated e service_role
--    (função de trigger; ver nota na seção 2).
-- ---------------------------------------------------------------------
create or replace function public.prevent_owner_id_change()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  if old.owner_id is distinct from new.owner_id then
    raise exception 'owner_id não pode ser alterado';
  end if;
  return new;
end;
$$;

revoke all on function public.prevent_owner_id_change() from public, anon, authenticated, service_role;

-- ---------------------------------------------------------------------
-- 6. is_doorbell_member — helper de RLS (SELECT de membros)
--    Antes: SECURITY DEFINER, search_path = public.
--    Depois: SECURITY DEFINER, search_path vazio. Referências já
--    qualificadas (public.doorbell_members, auth.uid()).
--    EXECUTE: revogado de PUBLIC e anon; mantido para authenticated,
--    porque as políticas de SELECT (doorbells, doorbell_members,
--    ring_events, messages) chamam esta função durante as consultas
--    dos usuários autenticados. service_role não precisa (ignora RLS).
-- ---------------------------------------------------------------------
create or replace function public.is_doorbell_member(p_doorbell uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.doorbell_members
    where doorbell_id = p_doorbell and user_id = auth.uid()
  );
$$;

revoke all on function public.is_doorbell_member(uuid) from public;
revoke all on function public.is_doorbell_member(uuid) from anon;
grant execute on function public.is_doorbell_member(uuid) to authenticated;

-- ---------------------------------------------------------------------
-- 7. is_doorbell_owner — helper de RLS (UPDATE/DELETE por donos)
--    Antes: SECURITY DEFINER, search_path = public.
--    Depois: SECURITY DEFINER, search_path vazio. Referências já
--    qualificadas (public.doorbell_members, auth.uid()).
--    EXECUTE: revogado de PUBLIC e anon; mantido para authenticated,
--    porque as políticas de UPDATE/DELETE de doorbells, INSERT/DELETE
--    de doorbell_members e as políticas do Storage a chamam durante
--    as operações dos usuários autenticados. service_role não precisa
--    (ignora RLS).
-- ---------------------------------------------------------------------
create or replace function public.is_doorbell_owner(p_doorbell uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.doorbell_members
    where doorbell_id = p_doorbell and user_id = auth.uid() and role = 'owner'
  );
$$;

revoke all on function public.is_doorbell_owner(uuid) from public;
revoke all on function public.is_doorbell_owner(uuid) from anon;
grant execute on function public.is_doorbell_owner(uuid) to authenticated;

-- ---------------------------------------------------------------------
-- 8. is_last_owner — proteção do último proprietário (A1)
--    Antes: SECURITY DEFINER, search_path = public. Qualquer usuário
--    autenticado podia chamá-la diretamente com (doorbell, usuário)
--    arbitrários e descobrir se aquele usuário era o (último)
--    proprietário de uma campainha com a qual não tinha relação
--    (oráculo de informação).
--    Depois: SECURITY DEFINER, search_path vazio, COM GUARDA DE
--    MEMBERSHIP. A função só responde de forma verdadeira a quem é
--    membro da campainha (public.is_doorbell_member(p_doorbell),
--    que usa o auth.uid() do chamador). Para quem não tem relação
--    com a campainha, retorna false sem revelar nada.
--    A semântica para uso legítimo é preservada: a política
--    members_delete_owner_or_self só avalia linhas de campainhas
--    das quais o chamador é dono ou das quais é o próprio membro,
--    ou seja, o chamador sempre é membro quando a função é chamada
--    pela política — a guarda não bloqueia nenhuma operação legítima
--    (ver relatório de testes, item B).
--    EXECUTE: revogado de PUBLIC e anon; mantido para authenticated,
--    porque a política de DELETE de doorbell_members a chama durante
--    as exclusões dos usuários autenticados. service_role não precisa
--    (ignora RLS).
-- ---------------------------------------------------------------------
create or replace function public.is_last_owner(p_doorbell uuid, p_user uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select case when not public.is_doorbell_member(p_doorbell) then false
  else
    exists (
      select 1 from public.doorbell_members
      where doorbell_id = p_doorbell and user_id = p_user and role = 'owner'
    )
    and not exists (
      select 1 from public.doorbell_members
      where doorbell_id = p_doorbell and role = 'owner' and user_id <> p_user
    )
  end;
$$;

revoke all on function public.is_last_owner(uuid, uuid) from public;
revoke all on function public.is_last_owner(uuid, uuid) from anon;
grant execute on function public.is_last_owner(uuid, uuid) to authenticated;

-- ---------------------------------------------------------------------
-- 9. is_doorbell_member_by_folder — helper do Storage (leitura)
--    Antes: SECURITY DEFINER, search_path = public.
--    Depois: SECURITY DEFINER, search_path vazio. Referências já
--    qualificadas (public.is_doorbell_member).
--    EXECUTE: revogado de PUBLIC e anon; mantido para authenticated,
--    porque a política facades_select_member a chama durante as
--    leituras de fotos pelos membros. service_role não precisa
--    (ignora RLS).
-- ---------------------------------------------------------------------
create or replace function public.is_doorbell_member_by_folder(p_folder text)
returns boolean
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_doorbell uuid;
begin
  if p_folder is null then
    return false;
  end if;
  begin
    v_doorbell := p_folder::uuid;
  exception when invalid_text_representation then
    return false;
  end;
  return public.is_doorbell_member(v_doorbell);
end;
$$;

revoke all on function public.is_doorbell_member_by_folder(text) from public;
revoke all on function public.is_doorbell_member_by_folder(text) from anon;
grant execute on function public.is_doorbell_member_by_folder(text) to authenticated;

-- ---------------------------------------------------------------------
-- 10. is_doorbell_owner_by_folder — helper do Storage (escrita)
--     Antes: SECURITY DEFINER, search_path = public.
--     Depois: SECURITY DEFINER, search_path vazio. Referências já
--     qualificadas (public.is_doorbell_owner).
--     EXECUTE: revogado de PUBLIC e anon; mantido para authenticated,
--     porque as políticas facades_insert_owner, facades_update_owner
--     e facades_delete_owner a chamam durante as operações de escrita
--     dos donos. service_role não precisa (ignora RLS).
-- ---------------------------------------------------------------------
create or replace function public.is_doorbell_owner_by_folder(p_folder text)
returns boolean
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_doorbell uuid;
begin
  if p_folder is null then
    return false;
  end if;
  begin
    v_doorbell := p_folder::uuid;
  exception when invalid_text_representation then
    return false;
  end;
  return public.is_doorbell_owner(v_doorbell);
end;
$$;

revoke all on function public.is_doorbell_owner_by_folder(text) from public;
revoke all on function public.is_doorbell_owner_by_folder(text) from anon;
grant execute on function public.is_doorbell_owner_by_folder(text) to authenticated;

-- ---------------------------------------------------------------------
-- 11. get_public_doorbell — rota pública (só service_role)
--     Antes: SECURITY DEFINER, search_path = public; EXECUTE já
--     revogado de public/anon/authenticated e concedido só a
--     service_role (0001).
--     Depois: SECURITY DEFINER, search_path vazio. Referências já
--     qualificadas (public.doorbells; lower é pg_catalog).
--     EXECUTE reafirmado (idempotente): revogado de public, anon e
--     authenticated; concedido só a service_role. Nenhuma mudança
--     de contrato (colunas e semântica mantidas).
-- ---------------------------------------------------------------------
create or replace function public.get_public_doorbell(p_code text)
returns table (
  id                uuid,
  title             text,
  address_line      text,
  reference_note    text,
  facade_photo_path text,
  status            public.doorbell_status,
  quick_instruction text,
  geofence_radius_m int,
  geofence_mode     text
)
language sql
stable
security definer
set search_path = ''
as $$
  select d.id, d.title, d.address_line, d.reference_note, d.facade_photo_path,
         d.status, d.quick_instruction, d.geofence_radius_m, d.geofence_mode
  from public.doorbells d
  where d.short_code = lower(p_code)
  limit 1;
$$;

revoke all on function public.get_public_doorbell(text) from public, anon, authenticated;
grant execute on function public.get_public_doorbell(text) to service_role;

-- ---------------------------------------------------------------------
-- Fim da migration 0002.
-- Nada aqui altera tabelas, colunas, políticas, triggers, buckets,
-- publicação Realtime ou contratos. Apenas funções e seus privilégios.
-- =====================================================================
