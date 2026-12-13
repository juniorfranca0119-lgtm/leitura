-- TOQ by OPPA — 0005 candidata (NÃO aplicada)
-- Corrige o achado A1: /api/bell/ring não consulta doorbells direto.
-- RPC de fronteira do servidor, EXECUTE somente service_role.
-- lat/lng existem só para geofence no servidor e nunca vão ao visitante.

begin;

create or replace function public.get_doorbell_for_ring(p_code text)
returns table (
  id                uuid,
  title             text,
  status            public.doorbell_status,
  lat               double precision,
  lng               double precision,
  geofence_radius_m int,
  geofence_mode     text
)
language sql
stable
security definer
set search_path = ''
as $$
  select d.id, d.title, d.status, d.lat, d.lng,
         d.geofence_radius_m, d.geofence_mode
  from public.doorbells d
  where d.short_code = lower(p_code)
  limit 1;
$$;

revoke all on function public.get_doorbell_for_ring(text)
  from public, anon, authenticated, service_role;
grant execute on function public.get_doorbell_for_ring(text)
  to service_role;

commit;
