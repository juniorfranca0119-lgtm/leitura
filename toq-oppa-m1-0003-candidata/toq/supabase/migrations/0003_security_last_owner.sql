-- =====================================================================
-- TOQ by OPPA — migration CANDIDATA 0003 (NÃO APLICADA)
-- Proteção transacional contra remoção concorrente do último proprietário
--
-- Status: candidata preparada para revisão do Senhor Jun em 11/12/2026.
-- Esta autorização NÃO aprova a M1 e NÃO autoriza aplicar esta
-- migration no Supabase real. Não executar sem autorização formal,
-- expressa e específica de aplicação.
--
-- Base obrigatória: estado pós-0001 + pós-0002 (ambas CONGELADAS).
--   SHA-256 da 0001_init.sql (Revisão 2):
--   ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e
--   SHA-256 da 0002_security_hardening.sql (final):
--   1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a
-- Nenhum byte das migrations 0001/0002 é alterado por este arquivo.
--
-- Problema corrigido (reproduzido em PostgreSQL isolado na rodada
-- complementar da M1): a política members_delete_owner_or_self usa
-- private.is_last_owner() sem lock. Em READ COMMITTED, com dois
-- proprietários, duas transações concorrentes removendo cada uma a si
-- veem "existe outro proprietário", excluem linhas diferentes e
-- commitam, persistindo uma campainha com ZERO proprietários.
--
-- Invariante protegida por esta candidata, para exclusões DIRETAS de
-- membership (depth de trigger = 1, caminho da aplicação/RLS e também
-- de service_role/postgres em DELETE direto):
--   nenhuma transação pode persistir a remoção do último proprietário
--   de uma campainha que continua existindo.
--
-- Mecanismo: trigger BEFORE DELETE em public.doorbell_members que,
-- somente para role='owner':
--   1. trava a linha pai em public.doorbells (SELECT ... FOR UPDATE),
--      serializando remoções de proprietários da mesma campainha;
--   2. já serializado, reconta os OUTROS proprietários (a contagem em
--      READ COMMITTED enxerga o estado commitado mais recente e as
--      alterações da própria transação);
--   3. se não restar outro proprietário, levanta exceção controlada
--      (SQLSTATE 23514, sem dados pessoais), abortando a transação.
-- A política RLS existente permanece intacta: ela continua negando com
-- 0 linhas no caso sequencial comum; o trigger é a defesa transacional
-- complementar para o caso concorrente (e para papéis que ignoram RLS
-- em DELETE direto). Membros comuns (role='member') retornam de
-- imediato, sem lock e sem custo adicional.
--
-- Cascatas (pg_trigger_depth() > 1) são PERMITIDAS de propósito:
--   * excluir a campainha (FK doorbell_members.doorbell_id) continua
--     funcionando, inclusive pelo último proprietário;
--   * excluir a conta do criador (FK doorbells.owner_id) apaga a
--     campainha em cascata mesmo havendo co-proprietários — comportamento
--     pré-existente, NÃO alterado por esta candidata;
--   * excluir a conta do único proprietário não-criador (FK
--     doorbell_members.user_id) NÃO é bloqueada: a conta pode ser
--     excluída, mas a campainha pode ficar sem proprietário. Este é um
--     comportamento ESCOLHIDO para não impedir exclusão de conta
--     (LGPD/operação do Supabase Auth) e permanece decisão pendente do
--     Senhor Jun (alternativas no relatório da candidata). Ou seja: a
--     invariante acima cobre remoção direta de membership, não a
--     cascata de exclusão de conta.
-- Somente papéis privilegiados conseguem disparar DELETE dentro de
-- outro trigger; authenticated/anon não criam triggers nem funções, e
-- quem pode criar trigger também poderia desabilitar este — fora do
-- modelo de ameaça dos papéis da API.
--
-- Segurança da função: schema private (não exposto na Data API, sem
-- USAGE para papéis da API, padrão da 0002), SECURITY DEFINER para que
-- lock e recontagem não dependam da visibilidade RLS do chamador (que
-- muda durante a própria remoção), search_path vazio, referências
-- qualificadas, sem SQL dinâmico e sem entrada do usuário além de OLD.
-- EXECUTE revogado de PUBLIC/anon/authenticated/service_role: função de
-- trigger não é chamável diretamente nem via RPC; a invocação por
-- trigger não faz a checagem de ACL de chamada direta (mesmo padrão
-- validado na 0002).
--
-- ATOMICIDADE: este arquivo propositalmente NÃO contém BEGIN/COMMIT.
-- Todas as instruções são compatíveis com uma única transação. Método
-- futuro recomendado, SOMENTE após autorização específica de
-- aplicação: `supabase db push` (CLI), que executa a migration em
-- transação junto com o registro em
-- supabase_migrations.schema_migrations. Se o SQL Editor for usado,
-- envolva manualmente numa única execução: BEGIN; <este arquivo>
-- <insert no histórico> COMMIT; — nunca em autocommit instrução a
-- instrução.
--
-- Reexecução: `create or replace function` + `drop trigger if exists`
-- tornam o arquivo reaplicável sem erro sobre o mesmo estado, mas o
-- caminho normal é aplicá-lo uma única vez via histórico de migrations.
-- =====================================================================

create or replace function private.prevent_last_owner_removal()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_other_owners integer;
begin
  -- Membro comum: sem lock, sem recontagem, sem custo.
  if old.role <> 'owner' then
    return old;
  end if;

  -- Cascata de FK (excluir campainha ou excluir conta): permitir.
  -- Ver justificativa e ressalva no cabeçalho desta migration.
  if pg_catalog.pg_trigger_depth() > 1 then
    return old;
  end if;

  -- Serializa remoções de proprietários da mesma campainha. A segunda
  -- transação concorrente espera aqui até o COMMIT/ROLLBACK da primeira
  -- e só então reconta, enxergando o estado já commitado.
  perform 1
    from public.doorbells
   where id = old.doorbell_id
     for update;

  if not found then
    -- Campainha já não existe nesta transação (ex.: limpeza de órfãos):
    -- não há invariante a proteger.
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
            hint = 'Adicione outro proprietario antes de remover o ultimo.';
  end if;

  return old;
end;
$$;

comment on function private.prevent_last_owner_removal() is
  'Trigger BEFORE DELETE: serializa remocoes de proprietarios travando a linha da campainha e impede persistir campainha existente sem proprietario em exclusao direta de membership. Cascatas de FK (excluir campainha/conta) sao permitidas; ver cabecalho da migration 0003 candidata.';

-- Função de trigger: nenhum papel da API executa diretamente. Mesmo com
-- os default privileges fechados pela 0002, revogar explicitamente.
revoke all on function private.prevent_last_owner_removal()
  from public, anon, authenticated, service_role;

drop trigger if exists doorbell_members_prevent_last_owner_removal
  on public.doorbell_members;

create trigger doorbell_members_prevent_last_owner_removal
  before delete on public.doorbell_members
  for each row
  execute function private.prevent_last_owner_removal();

comment on trigger doorbell_members_prevent_last_owner_removal
  on public.doorbell_members is
  'Protecao transacional do ultimo proprietario (migration 0003 candidata): complementa a policy members_delete_owner_or_self no caso concorrente.';
