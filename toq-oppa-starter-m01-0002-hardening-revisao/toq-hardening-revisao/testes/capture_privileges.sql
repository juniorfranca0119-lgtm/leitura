-- Captura do estado de schemas, funções, privilégios e defaults
-- (antes/depois da 0002 revisada). Uso como superusuário no banco toqtest.
-- ACL NULL = padrão do PostgreSQL (EXECUTE para PUBLIC em funções).

-- --- 1. Schema private e USAGE/CREATE efetivos ---
\pset tuples_only on
\pset format unaligned
\pset fieldsep '|'
SELECT 'schema_usage' AS tipo,
       r.rolname AS papel,
       coalesce((SELECT has_schema_privilege(r.rolname, n.oid, 'USAGE')
                 FROM pg_namespace n WHERE n.nspname = 'private'), false) AS usage_private,
       coalesce((SELECT has_schema_privilege(r.rolname, n.oid, 'CREATE')
                 FROM pg_namespace n WHERE n.nspname = 'private'), false) AS create_private
FROM pg_roles r
WHERE r.rolname IN ('anon','authenticated','service_role')
ORDER BY r.rolname;

-- --- 2. Definição das 11 funções (schema, definer, search_path, ACL) ---
SELECT n.nspname AS schema,
       p.proname AS funcao,
       pg_get_function_identity_arguments(p.oid) AS argumentos,
       p.prosecdef AS security_definer,
       p.proconfig AS search_path_config,
       p.proacl AS acl
FROM pg_proc p
JOIN pg_namespace n ON n.oid = p.pronamespace
WHERE n.nspname IN ('public','private')
  AND p.proname IN (
    'gen_short_code','set_updated_at','handle_new_user',
    'add_owner_as_member','is_doorbell_member','is_doorbell_owner',
    'is_last_owner','is_doorbell_member_by_folder',
    'is_doorbell_owner_by_folder','prevent_owner_id_change',
    'get_public_doorbell')
ORDER BY p.proname, n.nspname;

-- --- 3. Matriz efetiva de EXECUTE (papel x função) ---
SELECT r.rolname AS papel,
       f.schema AS schema,
       f.funcao AS funcao,
       has_function_privilege(r.rolname, f.oid, 'EXECUTE') AS pode_executar
FROM pg_roles r
CROSS JOIN (
  SELECT p.oid, n.nspname AS schema, p.proname AS funcao
  FROM pg_proc p
  JOIN pg_namespace n ON n.oid = p.pronamespace
  WHERE n.nspname IN ('public','private')
    AND p.proname IN (
      'gen_short_code','set_updated_at','handle_new_user',
      'add_owner_as_member','is_doorbell_member','is_doorbell_owner',
      'is_last_owner','is_doorbell_member_by_folder',
      'is_doorbell_owner_by_folder','prevent_owner_id_change',
      'get_public_doorbell')
) f
WHERE r.rolname IN ('anon','authenticated','service_role')
ORDER BY f.funcao, r.rolname;

-- --- 4. Default privileges de funções ---
SELECT pg_get_userbyid(d.defaclrole) AS criador,
       coalesce(n.nspname, '(global)') AS schema,
       d.defaclobjtype AS tipo_objeto,
       d.defaclacl AS acl_default
FROM pg_default_acl d
LEFT JOIN pg_namespace n ON n.oid = d.defaclnamespace
WHERE d.defaclobjtype = 'f'
ORDER BY criador, schema;
