-- =====================================================================
-- TOQ by OPPA — migration complementar 0002 FINAL
-- Endurecimento de segurança + redução da exposição RPC dos helpers
--
-- Base obrigatória: estado pós-0001_init.sql Revisão 2 (CONGELADA).
--   SHA-256 da 0001:
--   ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e
--
-- Premissa: as versões anteriores da 0002 (SHA-256
-- 7d593239628a15adb1de367442dd2eb1c5612f310b505a06cce0add73d91c70d e
-- 5000fde173a397d938aeae605629dfe818f19cd5fc650b55780bd81b727633d8)
-- nunca foram aplicadas. Esta versão final as substitui como candidata
-- e deve transformar diretamente o estado pós-0001. Ela não é uma
-- migration incremental para um banco onde uma 0002 anterior já tenha
-- sido aplicada.
--
-- Diferença para a 0002 revisada (revisão RPC): somente a seção 8
-- restaura, de forma restrita ao schema `extensions`, o default de
-- EXECUTE para PUBLIC em funções futuras criadas por `postgres`
-- (ver justificativa na seção 8). Nenhuma outra instrução mudou.
--
-- Objetivo principal:
--   * mover os helpers internos de RLS/Storage, gen_short_code e as
--     funções de trigger do schema exposto `public` para o schema
--     interno `private`;
--   * manter somente o EXECUTE mínimo para que as políticas e o
--     DEFAULT continuem funcionando, sem conceder USAGE em `private`
--     a nenhum papel da API;
--   * impedir a chamada RPC desses helpers pelo PostgREST, desde que
--     `private` NÃO esteja configurado como schema exposto da Data API;
--   * limitar gen_short_code a comprimentos de 6 a 12 caracteres;
--   * manter search_path vazio e referências qualificadas;
--   * fazer funções futuras criadas por `postgres` nascerem sem EXECUTE
--     automático para os papéis da API (grant explícito passa a ser
--     necessário).
--
-- `get_public_doorbell` permanece em `public`, pois é a função de
-- fronteira destinada à chamada pelo servidor, mas continua executável
-- exclusivamente por `service_role`.
--
-- ATOMICIDADE: este arquivo propositalmente NÃO contém BEGIN/COMMIT.
-- Todas as instruções são compatíveis com uma única transação. O
-- método recomendado de aplicação é `supabase db push` (CLI), que
-- executa cada migration dentro de uma transação junto com o registro
-- em supabase_migrations.schema_migrations. Um COMMIT dentro do
-- arquivo encerraria essa transação antes do registro no histórico e
-- quebraria a atomicidade entre migration e histórico. Se o SQL
-- Editor for usado como alternativa, envolva manualmente, numa única
-- execução: BEGIN; <conteúdo deste arquivo> <insert no histórico>
-- COMMIT; — nunca execute o arquivo em autocommit instrução a
-- instrução, pois uma falha no meio deixaria estado parcial.
--
-- Esta migration NÃO altera tabelas, colunas, tipos, índices, buckets,
-- publicação Realtime nem a semântica das 17 políticas. As referências
-- das políticas, dos triggers e do DEFAULT de doorbells.short_code são
-- preservadas porque ALTER FUNCTION ... SET SCHEMA move o mesmo objeto
-- (mesmo OID) ao qual essas dependências apontam; a definição textual
-- passa a exibir o schema `private`, sem mudança de comportamento.
--
-- NÃO EXECUTAR sem autorização expressa e específica. A preparação e
-- a validação local não autorizam aplicação no Supabase real.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. Schema interno
--
-- `private` não deve ser adicionado aos schemas expostos da Data API.
-- Nenhum papel da API recebe USAGE ou CREATE em `private`. A sonda em
-- PostgreSQL 17.12 demonstrou que políticas, triggers e o DEFAULT já
-- guardam referências resolvidas ao OID da função: para avaliá-las,
-- `authenticated`/`service_role` precisam apenas do EXECUTE concedido
-- abaixo nas funções pertinentes, não de USAGE no schema. Sem USAGE,
-- uma chamada SQL direta qualificada a private.* também é negada com
-- "permission denied for schema private", mesmo havendo EXECUTE.
-- `service_role` não recebe EXECUTE nos helpers de RLS porque ignora
-- RLS (BYPASSRLS); mantém EXECUTE apenas em gen_short_code, para o
-- DEFAULT em inserts administrativos.
-- ---------------------------------------------------------------------
create schema if not exists private;

revoke all on schema private from public, anon, authenticated, service_role;

-- ---------------------------------------------------------------------
-- 2. Mover as funções internas para `private`
--
-- ALTER FUNCTION ... SET SCHEMA preserva o OID da função. Portanto:
--   * políticas RLS/Storage continuam apontando para os mesmos helpers;
--   * triggers continuam apontando para as mesmas funções;
--   * o DEFAULT de doorbells.short_code continua apontando para
--     gen_short_code.
-- Não é necessário recriar políticas ou triggers. Depois da mudança,
-- pg_get_expr/pg_get_triggerdef exibem os nomes qualificados com
-- `private`, o que foi verificado nos testes isolados.
-- ---------------------------------------------------------------------
alter function public.gen_short_code(int) set schema private;
alter function public.set_updated_at() set schema private;
alter function public.handle_new_user() set schema private;
alter function public.add_owner_as_member() set schema private;
alter function public.prevent_owner_id_change() set schema private;
alter function public.is_doorbell_member(uuid) set schema private;
alter function public.is_doorbell_owner(uuid) set schema private;
alter function public.is_last_owner(uuid, uuid) set schema private;
alter function public.is_doorbell_member_by_folder(text) set schema private;
alter function public.is_doorbell_owner_by_folder(text) set schema private;

-- ---------------------------------------------------------------------
-- 3. private.gen_short_code — DEFAULT de doorbells.short_code
--
-- Mudanças em relação à 0001/0002 anterior:
--   * schema interno `private` (fora da superfície RPC, se não exposto);
--   * search_path vazio;
--   * extensions.gen_random_bytes qualificado;
--   * comprimento limitado a 6..12, com erro controlado fora do
--     intervalo (inclusive NULL);
--   * mesmo alfabeto de 31 caracteres sem 0/o/1/l/i e mesmo padrão 8.
-- Continua SECURITY INVOKER (não há justificativa para SECURITY
-- DEFINER). EXECUTE para authenticated e service_role é necessário
-- porque o DEFAULT é avaliado no contexto de quem faz o INSERT.
-- ---------------------------------------------------------------------
create or replace function private.gen_short_code(len int default 8)
returns text
language plpgsql
volatile
set search_path = ''
as $$
declare
  alphabet constant text := 'abcdefghjkmnpqrstuvwxyz23456789';
  bytes bytea;
  result text := '';
  i int;
begin
  if len is null or len < 6 or len > 12 then
    raise exception 'gen_short_code: comprimento deve estar entre 6 e 12'
      using errcode = '22023';
  end if;

  bytes := extensions.gen_random_bytes(len);
  for i in 0 .. len - 1 loop
    result := result || substr(alphabet, (get_byte(bytes, i) % length(alphabet)) + 1, 1);
  end loop;
  return result;
end;
$$;

revoke all on function private.gen_short_code(int)
  from public, anon, authenticated, service_role;
grant execute on function private.gen_short_code(int)
  to authenticated, service_role;

-- ---------------------------------------------------------------------
-- 4. Funções de trigger em `private`
--
-- As definições e a semântica são as mesmas da 0001, apenas com
-- search_path vazio e referências qualificadas. Nenhum papel da API
-- recebe EXECUTE direto. Os testes em PostgreSQL 17.12 comprovaram
-- que os triggers continuam disparando sem EXECUTE, inclusive para
-- service_role, porque a invocação por trigger não faz a checagem de
-- ACL de uma chamada direta.
-- ---------------------------------------------------------------------
create or replace function private.set_updated_at()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  new.updated_at := now();
  return new;
end;
$$;

revoke all on function private.set_updated_at()
  from public, anon, authenticated, service_role;

create or replace function private.handle_new_user()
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

revoke all on function private.handle_new_user()
  from public, anon, authenticated, service_role;

create or replace function private.add_owner_as_member()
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

revoke all on function private.add_owner_as_member()
  from public, anon, authenticated, service_role;

create or replace function private.prevent_owner_id_change()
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

revoke all on function private.prevent_owner_id_change()
  from public, anon, authenticated, service_role;

-- ---------------------------------------------------------------------
-- 5. Helpers de RLS em `private`
--
-- `authenticated` mantém EXECUTE porque o PostgreSQL exige EXECUTE na
-- função para avaliar expressões de política no contexto do usuário
-- que executa a consulta, mesmo quando a função é SECURITY DEFINER.
-- Revogar esse EXECUTE quebraria SELECT/UPDATE/DELETE legítimos
-- (demonstrado na sonda de testes). USAGE no schema, por outro lado,
-- não é necessário para referências de política já resolvidas ao OID
-- e por isso não é concedido.
--
-- A proteção contra RPC vem de os helpers não estarem num schema
-- exposto pelo PostgREST. Além disso, sem USAGE em `private`, nem uma
-- chamada SQL direta qualificada como authenticated consegue nomear
-- essas funções. `private` não deve ser adicionado aos schemas
-- expostos da Data API; se for, o EXECUTE de authenticated volta a
-- permitir chamadas RPC aos helpers.
-- ---------------------------------------------------------------------
create or replace function private.is_doorbell_member(p_doorbell uuid)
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

revoke all on function private.is_doorbell_member(uuid)
  from public, anon, authenticated, service_role;
grant execute on function private.is_doorbell_member(uuid)
  to authenticated;

create or replace function private.is_doorbell_owner(p_doorbell uuid)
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

revoke all on function private.is_doorbell_owner(uuid)
  from public, anon, authenticated, service_role;
grant execute on function private.is_doorbell_owner(uuid)
  to authenticated;

-- is_last_owner mantém a guarda de membership da 0002 anterior: só
-- responde de forma verdadeira a quem já é membro da campainha. Para
-- usuário não relacionado, retorna false sem revelar se p_user é ou
-- não o último proprietário. A política members_delete_owner_or_self
-- só avalia campainhas das quais o chamador é dono ou o próprio
-- membro, portanto a guarda não bloqueia operações legítimas e a
-- regra A1 permanece válida.
create or replace function private.is_last_owner(p_doorbell uuid, p_user uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select case when not private.is_doorbell_member(p_doorbell) then false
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

revoke all on function private.is_last_owner(uuid, uuid)
  from public, anon, authenticated, service_role;
grant execute on function private.is_last_owner(uuid, uuid)
  to authenticated;

-- ---------------------------------------------------------------------
-- 6. Helpers de Storage em `private`
--
-- Mantêm o cast seguro da Revisão 2 da 0001: pasta NULL ou não-UUID
-- retorna false e a política nega o acesso, sem erro de cast.
-- ---------------------------------------------------------------------
create or replace function private.is_doorbell_member_by_folder(p_folder text)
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
  return private.is_doorbell_member(v_doorbell);
end;
$$;

revoke all on function private.is_doorbell_member_by_folder(text)
  from public, anon, authenticated, service_role;
grant execute on function private.is_doorbell_member_by_folder(text)
  to authenticated;

create or replace function private.is_doorbell_owner_by_folder(p_folder text)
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
  return private.is_doorbell_owner(v_doorbell);
end;
$$;

revoke all on function private.is_doorbell_owner_by_folder(text)
  from public, anon, authenticated, service_role;
grant execute on function private.is_doorbell_owner_by_folder(text)
  to authenticated;

-- ---------------------------------------------------------------------
-- 7. public.get_public_doorbell — função de fronteira do servidor
--
-- Permanece em `public` para preservar o contrato de chamada pelo
-- servidor via Data API/RPC, mas somente service_role pode executá-la.
-- Contrato, colunas e semântica inalterados; apenas search_path vazio.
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

revoke all on function public.get_public_doorbell(text)
  from public, anon, authenticated, service_role;
grant execute on function public.get_public_doorbell(text)
  to service_role;

-- ---------------------------------------------------------------------
-- 8. Funções futuras criadas por `postgres`
--
-- Sem isto, uma função nova pode nascer executável pelos papéis da API:
--   * o PostgreSQL concede EXECUTE a PUBLIC por um default global;
--   * projetos Supabase existentes também concedem EXECUTE a anon,
--     authenticated e service_role para funções novas em `public`.
--
-- A revogação do default de PUBLIC precisa ser global (sem IN SCHEMA),
-- pois privilégios default por schema só adicionam privilégios ao
-- default global, não o removem. As revogações por schema removem os
-- grants diretos automáticos em public/private.
--
-- Consequência deliberada: toda função futura criada por `postgres`
-- que deva ser chamável precisará de GRANT EXECUTE explícito na mesma
-- migration que a criar. Isto vale também para service_role. Funções
-- criadas por outro papel não são cobertas por estas linhas e exigem
-- revisão própria.
--
-- Correção da revisão final — alcance do revoke global: sem um
-- contrapeso, o revoke global também alcançaria funções futuras
-- criadas por `postgres` no schema `extensions`. Extensões instaladas
-- ou atualizadas como `postgres` (ex.: pelo Dashboard) criam funções
-- de biblioteca que convencionalmente dependem de EXECUTE amplo;
-- sem ele, nasceriam inacessíveis aos papéis da aplicação
-- (demonstrado em PostgreSQL 17.12 isolado com pg_trgm:
-- similarity() sem EXECUTE para PUBLIC/authenticated). Como
-- `extensions` não é schema exposto da Data API, restaurar o default
-- somente nele não reabre exposição RPC e preserva o uso normal de
-- extensões futuras. Defaults por schema somam-se ao global, portanto
-- esta linha não afeta `public`/`private`, que continuam fechados.
-- Não se restaura default em auth/storage/realtime/graphql_public:
-- são schemas da plataforma (funções criadas pelos papéis internos
-- dela, não cobertos aqui) ou expostos (graphql_public); função
-- futura de `postgres` nesses schemas deve nascer fechada e receber
-- GRANT explícito se precisar ser chamável.
-- ---------------------------------------------------------------------
alter default privileges for role postgres
  revoke execute on functions from public;
alter default privileges for role postgres in schema public
  revoke execute on functions from anon, authenticated, service_role;
alter default privileges for role postgres in schema private
  revoke execute on functions from anon, authenticated, service_role;
create schema if not exists extensions;
alter default privileges for role postgres in schema extensions
  grant execute on functions to public;

-- ---------------------------------------------------------------------
-- Fim da migration 0002 final.
-- Não altera a semântica das 17 políticas, dos triggers ou do DEFAULT;
-- apenas move funções internas para `private`, redefine-as com
-- search_path vazio, restringe privilégios, limita gen_short_code e
-- fecha os defaults de EXECUTE de funções futuras criadas por postgres
-- (com restore restrito ao schema `extensions`, seção 8).
-- =====================================================================
