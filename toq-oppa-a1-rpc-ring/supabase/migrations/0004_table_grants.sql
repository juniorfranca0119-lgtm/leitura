-- TOQ by OPPA — 0004 candidata: privilégios de tabela (DML) mínimos
-- Motivo: no dev, anon/authenticated/service_role só têm
-- REFERENCES/TRIGGER/TRUNCATE nas 6 tabelas public; sem SELECT/INSERT/
-- UPDATE/DELETE a Data API responde 403 antes mesmo da RLS.
-- RLS continua sendo a barreira por linha; estes grants só permitem
-- que as policies existentes sejam avaliadas. anon: nenhum DML.
begin;

-- authenticated: somente o que as policies existentes permitem
grant select, update on public.profiles to authenticated;
grant select, insert, update, delete on public.doorbells to authenticated;
grant select, insert, delete on public.doorbell_members to authenticated;
grant select on public.ring_events to authenticated;
grant select on public.messages to authenticated;
grant select, delete on public.push_subscriptions to authenticated;

-- service_role: escrita do servidor (API), sem TRUNCATE novo
grant select, insert, update, delete on
  public.profiles,
  public.doorbells,
  public.doorbell_members,
  public.ring_events,
  public.messages,
  public.push_subscriptions
to service_role;

commit;
