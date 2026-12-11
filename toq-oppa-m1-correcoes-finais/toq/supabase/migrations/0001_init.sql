-- =====================================================================
-- TOQ by OPPA — schema inicial
-- Postgres / Supabase. Rodar como migração (supabase db push).
-- REVISÃO 2026-12-10 (ver RELATORIO_REVISAO_0001.md): corrige A1 e A2 da
-- auditoria, torna a publicação Realtime idempotente e restringe a
-- escrita no Storage ao dono. NÃO EXECUTAR sem autorização expressa.
-- REVISÃO 2 — 2026-12-10 (multi-proprietários, ver §13 do relatório):
-- qualquer membro com role='owner' pode editar a campainha;
-- owner_id é referência histórica imutável do criador, protegida por
-- trigger. NÃO EXECUTAR sem autorização expressa.
-- Pacote de referência: toq-oppa-starter-m01-env-a-push.zip
-- =====================================================================

create extension if not exists pgcrypto;

-- ---------------------------------------------------------------------
-- Tipos
-- ---------------------------------------------------------------------
create type public.doorbell_status as enum ('active', 'silent', 'delivery_mode');
create type public.visitor_role    as enum ('courier', 'food_delivery', 'visitor', 'service');
create type public.ring_status     as enum ('ringing', 'answered', 'missed', 'dismissed');
create type public.member_role     as enum ('owner', 'member');
create type public.sender_type     as enum ('visitor', 'resident');

-- ---------------------------------------------------------------------
-- Utilitários
-- ---------------------------------------------------------------------

-- Código curto, alfabeto sem caracteres ambíguos (sem 0/o/1/l/i). 31^8 ≈ 8,5e11.
create or replace function public.gen_short_code(len int default 8)
returns text
language plpgsql
volatile
as $$
declare
  alphabet constant text := 'abcdefghjkmnpqrstuvwxyz23456789';
  bytes bytea := gen_random_bytes(len);
  result text := '';
  i int;
begin
  for i in 0 .. len - 1 loop
    result := result || substr(alphabet, (get_byte(bytes, i) % length(alphabet)) + 1, 1);
  end loop;
  return result;
end;
$$;

create or replace function public.set_updated_at()
returns trigger
language plpgsql
as $$
begin
  new.updated_at := now();
  return new;
end;
$$;

-- ---------------------------------------------------------------------
-- profiles (dados privados do morador)
-- ---------------------------------------------------------------------
create table public.profiles (
  id           uuid primary key references auth.users (id) on delete cascade,
  display_name text,
  phone        text,                       -- NUNCA exposto em rota pública
  created_at   timestamptz not null default now()
);

-- Cria o profile automaticamente no cadastro
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  insert into public.profiles (id, display_name)
  values (new.id, coalesce(new.raw_user_meta_data ->> 'name', split_part(new.email, '@', 1)))
  on conflict (id) do nothing;
  return new;
end;
$$;

create trigger on_auth_user_created
  after insert on auth.users
  for each row execute function public.handle_new_user();

-- ---------------------------------------------------------------------
-- doorbells
-- ---------------------------------------------------------------------
create table public.doorbells (
  id                uuid primary key default gen_random_uuid(),
  owner_id          uuid not null references auth.users (id) on delete cascade,
  short_code        text not null unique default public.gen_short_code(8),
  title             text not null check (char_length(title) between 1 and 80),
  address_line      text not null check (char_length(address_line) between 1 and 200),
  reference_note    text check (char_length(reference_note) <= 200),
  facade_photo_path text,                  -- caminho no bucket privado "facades"
  quick_instruction text check (char_length(quick_instruction) <= 200),
  status            public.doorbell_status not null default 'active',
  lat               double precision not null check (lat between -90 and 90),
  lng               double precision not null check (lng between -180 and 180),
  geofence_radius_m int  not null default 150 check (geofence_radius_m between 30 and 500),
  geofence_mode     text not null default 'soft' check (geofence_mode in ('soft', 'strict')),
  created_at        timestamptz not null default now(),
  updated_at        timestamptz not null default now(),
  constraint short_code_format check (short_code ~ '^[a-z0-9]{6,12}$')
);

create trigger doorbells_updated_at
  before update on public.doorbells
  for each row execute function public.set_updated_at();

-- Revisão 2 — 2026-12-10 (multi-proprietários): owner_id é a referência
-- histórica do criador e NÃO pode ser alterado por UPDATE, por nenhum
-- papel — nem por outro dono, nem pelo service_role (triggers disparam
-- para todos os papéis, inclusive service_role, que ignora RLS mas não
-- ignora triggers). Sem este trigger, a política doorbells_update_owner
-- (abaixo) permitiria a qualquer dono trocar o owner_id e tomar para si
-- o direito exclusivo de edição. A função não acessa nenhuma tabela e
-- não usa nomes não qualificados: só compara OLD/NEW e levanta exceção.
-- É security definer com set search_path = public, no mesmo padrão das
-- demais funções do arquivo, por defesa em profundidade.
create or replace function public.prevent_owner_id_change()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  if old.owner_id is distinct from new.owner_id then
    raise exception 'owner_id não pode ser alterado';
  end if;
  return new;
end;
$$;

create trigger doorbells_owner_immutable
  before update on public.doorbells
  for each row execute function public.prevent_owner_id_change();

create index doorbells_owner_idx on public.doorbells (owner_id);

-- ---------------------------------------------------------------------
-- doorbell_members
-- ---------------------------------------------------------------------
create table public.doorbell_members (
  doorbell_id uuid not null references public.doorbells (id) on delete cascade,
  user_id     uuid not null references auth.users (id) on delete cascade,
  role        public.member_role not null default 'member',
  created_at  timestamptz not null default now(),
  primary key (doorbell_id, user_id)
);

create index doorbell_members_user_idx on public.doorbell_members (user_id);

-- Dono entra automaticamente como membro "owner"
create or replace function public.add_owner_as_member()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  insert into public.doorbell_members (doorbell_id, user_id, role)
  values (new.id, new.owner_id, 'owner')
  on conflict do nothing;
  return new;
end;
$$;

create trigger doorbells_add_owner
  after insert on public.doorbells
  for each row execute function public.add_owner_as_member();

-- Helpers de RLS (security definer evita recursão de policy)
create or replace function public.is_doorbell_member(p_doorbell uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select exists (
    select 1 from public.doorbell_members
    where doorbell_id = p_doorbell and user_id = auth.uid()
  );
$$;

create or replace function public.is_doorbell_owner(p_doorbell uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select exists (
    select 1 from public.doorbell_members
    where doorbell_id = p_doorbell and user_id = auth.uid() and role = 'owner'
  );
$$;

-- Revisão 2026-12-10 (A1): verdadeiro quando p_user é dono de p_doorbell
-- e não existe nenhum outro dono. Usado pela política de DELETE em
-- doorbell_members para impedir que a campainha fique sem proprietário.
-- É security definer (mesmo padrão dos helpers acima) para evitar
-- recursão de RLS e ler a tabela independentemente do chamador.
create or replace function public.is_last_owner(p_doorbell uuid, p_user uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select exists (
    select 1 from public.doorbell_members
    where doorbell_id = p_doorbell and user_id = p_user and role = 'owner'
  )
  and not exists (
    select 1 from public.doorbell_members
    where doorbell_id = p_doorbell and role = 'owner' and user_id <> p_user
  );
$$;

-- Revisão 2026-12-10 (A2): wrappers de cast seguro para o caminho do
-- Storage. O cast direto ((...)[1])::uuid lançava erro quando o primeiro
-- segmento não era UUID válido; aqui o cast é feito dentro de um bloco
-- com tratamento de exceção e retorna false, de modo que a política
-- nega o acesso em vez de falhar com erro. NULL (arquivo na raiz)
-- também nega. Seguem o mesmo padrão security definer dos helpers acima.
create or replace function public.is_doorbell_member_by_folder(p_folder text)
returns boolean
language plpgsql
stable
security definer
set search_path = public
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

create or replace function public.is_doorbell_owner_by_folder(p_folder text)
returns boolean
language plpgsql
stable
security definer
set search_path = public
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

-- ---------------------------------------------------------------------
-- ring_events (cada toque)
-- ---------------------------------------------------------------------
create table public.ring_events (
  id                  uuid primary key default gen_random_uuid(),
  doorbell_id         uuid not null references public.doorbells (id) on delete cascade,
  session_token_hash  text not null unique,           -- sha256 hex; o token em si nunca é salvo
  visitor_role        public.visitor_role not null,
  status              public.ring_status not null default 'ringing',
  location_verified   boolean not null default false,
  distance_m          int,
  ip_hash             text,                           -- sha256(ip + salt)
  answered_by         uuid references auth.users (id) on delete set null,
  answered_at         timestamptz,
  created_at          timestamptz not null default now(),
  expires_at          timestamptz not null default (now() + interval '15 minutes')
);

create index ring_events_doorbell_created_idx on public.ring_events (doorbell_id, created_at desc);
create index ring_events_pending_idx on public.ring_events (status, created_at) where status = 'ringing';

-- ---------------------------------------------------------------------
-- messages (chat / respostas rápidas)
-- ---------------------------------------------------------------------
create table public.messages (
  id              uuid primary key default gen_random_uuid(),
  ring_event_id   uuid not null references public.ring_events (id) on delete cascade,
  sender          public.sender_type not null,
  body            text check (char_length(body) <= 500),
  quick_reply_key text check (char_length(quick_reply_key) <= 40),
  created_at      timestamptz not null default now(),
  constraint message_has_content check (body is not null or quick_reply_key is not null)
);

create index messages_ring_created_idx on public.messages (ring_event_id, created_at);

-- ---------------------------------------------------------------------
-- push_subscriptions
-- ---------------------------------------------------------------------
create table public.push_subscriptions (
  id            uuid primary key default gen_random_uuid(),
  user_id       uuid not null references auth.users (id) on delete cascade,
  endpoint      text not null unique,
  p256dh        text not null,
  auth          text not null,
  user_agent    text,
  failed_count  int not null default 0,
  created_at    timestamptz not null default now(),
  last_seen_at  timestamptz not null default now()
);

create index push_subscriptions_user_idx on public.push_subscriptions (user_id);

-- ---------------------------------------------------------------------
-- Função pública (lista fixa de colunas; SEM lat/lng, SEM dono)
-- Só o servidor (service_role) pode chamar.
-- Nota de revisão 2026-12-10 (B1, M5, M6 — contrato MANTIDO, sem
-- alteração de colunas): o status é retornado intencionalmente, pois
-- a UI precisa dele (silent registra sem notificar; delivery_mode
-- mostra opções de entrega). A página SSR deve retornar 404 genérico
-- tanto para código inexistente quanto para campainha indisponível,
-- sem distinguir os casos. O `id` e o `facade_photo_path` brutos são
-- identificadores internos: a aplicação deve gerar a URL assinada
-- (1 h) no servidor a partir do caminho e nunca expor o caminho bruto
-- como URL pública. A função ainda não é usada pelo código atual
-- (bell/ring busca por short_code com service_role); a adoção pela
-- SSR da rota /c/[code] é decisão da M2.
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
set search_path = public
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
-- Row Level Security
-- ---------------------------------------------------------------------
alter table public.profiles           enable row level security;
alter table public.doorbells          enable row level security;
alter table public.doorbell_members   enable row level security;
alter table public.ring_events        enable row level security;
alter table public.messages           enable row level security;
alter table public.push_subscriptions enable row level security;

-- profiles: só o próprio usuário
create policy profiles_select_own on public.profiles
  for select to authenticated using (id = auth.uid());
create policy profiles_update_own on public.profiles
  for update to authenticated using (id = auth.uid()) with check (id = auth.uid());

-- doorbells: membros leem; só o dono cria/edita/apaga
create policy doorbells_select_member on public.doorbells
  for select to authenticated using (public.is_doorbell_member(id));
create policy doorbells_insert_owner on public.doorbells
  for insert to authenticated with check (owner_id = auth.uid());
-- Revisão 2 — 2026-12-10 (multi-proprietários): qualquer membro com
-- role='owner' pode editar a campainha, não só o criador. O WITH CHECK
-- anterior (owner_id = auth.uid()) negava a edição a um co-proprietário,
-- porque owner_id é coluna única (o criador) e não muda numa edição
-- normal. O novo WITH CHECK exige apenas que quem edita seja dono
-- (membership). A imutabilidade de owner_id é garantida pelo trigger
-- doorbells_owner_immutable (acima), não pela política — o WITH CHECK de
-- uma política não consegue comparar a linha antiga com a nova.
create policy doorbells_update_owner on public.doorbells
  for update to authenticated
  using (public.is_doorbell_owner(id))
  with check (public.is_doorbell_owner(id));
create policy doorbells_delete_owner on public.doorbells
  for delete to authenticated using (public.is_doorbell_owner(id));

-- doorbell_members: membros veem a lista; só o dono gerencia
create policy members_select_member on public.doorbell_members
  for select to authenticated using (public.is_doorbell_member(doorbell_id));
create policy members_insert_owner on public.doorbell_members
  for insert to authenticated with check (public.is_doorbell_owner(doorbell_id));
-- Revisão 2026-12-10 (A1): o último dono não pode ser removido. A
-- condição `not public.is_last_owner(...)` bloqueia a remoção da
-- membership quando ela é a única com role='owner' da campainha.
-- Deliberadamente feito em política RLS (não em trigger): exclusões em
-- cascata (ex.: excluir a campainha) ignoram RLS e continuam
-- funcionando, enquanto um trigger BEFORE DELETE bloquearia a exclusão
-- da própria campainha. A negação via RLS exclui 0 linhas (sem erro);
-- a aplicação deve verificar a contagem de linhas afetadas.
create policy members_delete_owner_or_self on public.doorbell_members
  for delete to authenticated
  using ((public.is_doorbell_owner(doorbell_id) or user_id = auth.uid())
    and not public.is_last_owner(doorbell_id, user_id));

-- ring_events: membros só leem (escrita via API / service_role)
create policy rings_select_member on public.ring_events
  for select to authenticated using (public.is_doorbell_member(doorbell_id));

-- messages: membros só leem (escrita via API / service_role)
create policy messages_select_member on public.messages
  for select to authenticated using (
    exists (
      select 1 from public.ring_events r
      where r.id = messages.ring_event_id
        and public.is_doorbell_member(r.doorbell_id)
    )
  );

-- push_subscriptions: só o dono da assinatura
create policy push_select_own on public.push_subscriptions
  for select to authenticated using (user_id = auth.uid());
create policy push_delete_own on public.push_subscriptions
  for delete to authenticated using (user_id = auth.uid());
-- insert/upsert é feito pela API com service_role (endpoint é único entre usuários)

-- ---------------------------------------------------------------------
-- Storage: bucket privado para fotos de fachada
-- Convenção de caminho: <doorbell_id>/<arquivo>
-- ---------------------------------------------------------------------
insert into storage.buckets (id, name, public)
values ('facades', 'facades', false)
on conflict (id) do nothing;

-- Revisão 2026-12-10 (A2 + M4): a política única FOR ALL foi dividida.
-- A2: o cast direto para UUID foi substituído pelos helpers
-- is_doorbell_member_by_folder / is_doorbell_owner_by_folder, que
-- negam o acesso quando o primeiro segmento do caminho não é UUID
-- válido, em vez de lançar erro. M4: leitura continua para membros,
-- mas escrita (insert/update/delete) passa a ser só do dono — coerente
-- com o RLS de doorbells, em que só o dono cria/edita/apaga a
-- campainha (a foto é parte da campainha). Se o senhor Jun decidir que
-- membros também podem enviar foto, basta reverter para FOR ALL com
-- os helpers de cast seguro. O service_role ignora RLS e continua
-- podendo gerar URLs assinadas no servidor.
create policy facades_select_member on storage.objects
  for select to authenticated
  using (
    bucket_id = 'facades'
    and public.is_doorbell_member_by_folder((storage.foldername(name))[1])
  );

create policy facades_insert_owner on storage.objects
  for insert to authenticated
  with check (
    bucket_id = 'facades'
    and public.is_doorbell_owner_by_folder((storage.foldername(name))[1])
  );

create policy facades_update_owner on storage.objects
  for update to authenticated
  using (
    bucket_id = 'facades'
    and public.is_doorbell_owner_by_folder((storage.foldername(name))[1])
  )
  with check (
    bucket_id = 'facades'
    and public.is_doorbell_owner_by_folder((storage.foldername(name))[1])
  );

create policy facades_delete_owner on storage.objects
  for delete to authenticated
  using (
    bucket_id = 'facades'
    and public.is_doorbell_owner_by_folder((storage.foldername(name))[1])
  );

-- ---------------------------------------------------------------------
-- Realtime (painel do morador)
-- ---------------------------------------------------------------------
-- Revisão 2026-12-10 (M3): publicação Realtime idempotente. O
-- `ALTER PUBLICATION ... ADD TABLE` original falhava na segunda
-- execução se a tabela já estivesse na publicação; agora cada tabela
-- só é adicionada quando ainda não está em pg_publication_tables,
-- de modo que uma nova tentativa após falha parcial não falha aqui.
do $$
begin
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime' and schemaname = 'public'
      and tablename = 'ring_events'
  ) then
    alter publication supabase_realtime add table public.ring_events;
  end if;
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime' and schemaname = 'public'
      and tablename = 'messages'
  ) then
    alter publication supabase_realtime add table public.messages;
  end if;
end
$$;

-- ---------------------------------------------------------------------
-- Retenção (LGPD): apagar toques e mensagens com mais de 90 dias.
-- PENDÊNCIA DOCUMENTADA (A3, auditoria 2026-12-10): mantida inativa
-- nesta revisão, por depender de configuração externa (pg_cron
-- habilitado no projeto). Deve ser ativada antes da beta. O job
-- abaixo apaga só ring_events; messages vão por cascata. Requer a
-- extensão pg_cron habilitada no projeto. Descomentar quando ativa:
--
-- select cron.schedule(
--   'toq-retention',
--   '17 3 * * *',
--   $$ delete from public.ring_events where created_at < now() - interval '90 days' $$
-- );
-- ---------------------------------------------------------------------
