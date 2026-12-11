#!/usr/bin/env python3
"""Validação da PROPOSTA (não implementada) em PostgreSQL isolado.

Aplica, SOMENTE neste banco descartável, o DDL proposto para uma futura
migration 0003 (trigger BEFORE DELETE que trava a linha da campainha e
reconta proprietários) e repete o cenário concorrente + cascata.
Nada disto entra no código nem nas migrations congeladas.
"""
import threading
import psycopg2
from test_concorrencia import A, B, C, D, as_user, conn, owners_count, seed, setup_db

PROPOSAL_DDL = """
create or replace function private.prevent_last_owner_removal()
returns trigger language plpgsql security definer set search_path = ''
as $$
declare v_owners int;
begin
  if old.role <> 'owner' then return old; end if;
  -- Serializa remoções de proprietários da mesma campainha.
  perform 1 from public.doorbells where id = old.doorbell_id for update;
  if not found then
    return old;  -- campainha já excluída: cascata, permitir
  end if;
  select count(*) into v_owners from public.doorbell_members
   where doorbell_id = old.doorbell_id and role = 'owner';
  if v_owners <= 1 then
    raise exception 'ultimo proprietario nao pode ser removido'
      using errcode = 'raise_exception';
  end if;
  return old;
end $$;
create trigger doorbell_members_prevent_last_owner
  before delete on public.doorbell_members
  for each row execute function private.prevent_last_owner_removal();
"""


def main():
    setup_db()
    c = conn(); c.autocommit = True
    c.cursor().execute(PROPOSAL_DDL)
    c.close()
    print("DDL da proposta aplicado SOMENTE no banco isolado descartável")

    def seed_setup(**kw):
        # Setup como superusuário: desliga o trigger só para montar o cenário.
        cc = conn(); cc.autocommit = True
        cc.cursor().execute("ALTER TABLE public.doorbell_members DISABLE TRIGGER doorbell_members_prevent_last_owner")
        cc.close(); seed(**kw)
        cc = conn(); cc.autocommit = True
        cc.cursor().execute("ALTER TABLE public.doorbell_members ENABLE TRIGGER doorbell_members_prevent_last_owner")
        cc.close()

    for attempt in range(1, 4):
        seed_setup(owners=(A, B), members=(C,))
        barrier = threading.Barrier(2)
        outcome = {}

        def worker(uid, key):
            cc, cur = as_user(uid)
            try:
                cur.execute("BEGIN")
                barrier.wait(timeout=30)  # largada simultânea
                cur.execute(
                    "DELETE FROM public.doorbell_members WHERE doorbell_id=%s AND user_id=%s",
                    (D, uid))
                outcome[key] = f"excluiu {cur.rowcount}"
                cc.commit()
            except Exception as e:  # trigger bloqueia a segunda
                outcome[key] = f"bloqueado: {str(e).strip().splitlines()[0]}"
                cc.rollback()
            finally:
                cc.close()

        ts = [threading.Thread(target=worker, args=(u, k)) for u, k in ((A, "A"), (B, "B"))]
        [t.start() for t in ts]; [t.join() for t in ts]
        print(f"tentativa {attempt}: A={outcome.get('A')} | B={outcome.get('B')} | "
              f"proprietários restantes={owners_count()}")

    # Cascata: excluir a campainha continua funcionando (owner, via RLS).
    seed_setup(owners=(A,), members=(C,))
    cc, cur = as_user(A)
    cur.execute("DELETE FROM public.doorbells WHERE id=%s", (D,))
    print(f"cascata excluir campainha: linhas={cur.rowcount}")
    cc.commit(); cc.close()


if __name__ == "__main__":
    main()
