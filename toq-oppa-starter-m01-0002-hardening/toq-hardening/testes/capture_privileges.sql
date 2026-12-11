-- Captura do estado de privilégios das funções (antes/depois da 0002).
-- Uso: psql -f capture_privileges.sql  (como superusuário, banco toqtest)
-- Saída 1: definição de cada função (SECURITY DEFINER, search_path, ACL).
-- Saída 2: matriz efetiva de EXECUTE por papel e função
--   (has_function_privilege). ACL NULL = padrão do PostgreSQL
--   (EXECUTE para PUBLIC).

-- --- 1. Definição das funções ---
SELECT p.proname AS funcao,
       pg_get_function_identity_arguments(p.oid) AS argumentos,
       p.prosecdef AS security_definer,
       p.proconfig AS search_path_config,
       p.proacl AS acl
FROM pg_proc p
JOIN pg_namespace n ON n.oid = p.pronamespace
WHERE n.nspname = 'public'
  AND p.proname IN (
    'gen_short_code','set_updated_at','handle_new_user',
    'add_owner_as_member','is_doorbell_member','is_doorbell_owner',
    'is_last_owner','is_doorbell_member_by_folder',
    'is_doorbell_owner_by_folder','prevent_owner_id_change',
    'get_public_doorbell')
ORDER BY p.proname;

-- --- 2. Matriz efetiva de EXECUTE (papel x função) ---
SELECT r.rolname AS papel,
       f.funcao AS funcao,
       has_function_privilege(r.rolname, f.oid, 'EXECUTE') AS pode_executar
FROM pg_roles r
CROSS JOIN (
  SELECT p.oid, p.proname AS funcao
  FROM pg_proc p
  JOIN pg_namespace n ON n.oid = p.pronamespace
  WHERE n.nspname = 'public'
    AND p.proname IN (
      'gen_short_code','set_updated_at','handle_new_user',
      'add_owner_as_member','is_doorbell_member','is_doorbell_owner',
      'is_last_owner','is_doorbell_member_by_folder',
      'is_doorbell_owner_by_folder','prevent_owner_id_change',
      'get_public_doorbell')
) f
WHERE r.rolname IN ('anon','authenticated','service_role')
ORDER BY f.funcao, r.rolname;
