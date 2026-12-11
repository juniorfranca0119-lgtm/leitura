-- Referências dependentes das funções: políticas, triggers e DEFAULT.
-- Serve para demonstrar que ALTER FUNCTION ... SET SCHEMA preserva as
-- dependências (mesmo OID), mudando apenas a qualificação exibida de
-- public.* para private.* nas funções internas.
\pset tuples_only on
\pset format unaligned
\pset fieldsep '|'
SELECT 'policy' AS tipo,
       schemaname || '.' || tablename || '.' || policyname AS objeto,
       cmd || '|' || coalesce(qual, '') || '|' || coalesce(with_check, '')
         || '|' || coalesce(array_to_string(roles, ','), '') AS definicao
FROM pg_policies
WHERE schemaname IN ('public', 'storage')
UNION ALL
SELECT 'trigger',
       n.nspname || '.' || c.relname || '.' || t.tgname,
       pg_get_triggerdef(t.oid, true)
FROM pg_trigger t
JOIN pg_class c ON c.oid = t.tgrelid
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE NOT t.tgisinternal
UNION ALL
SELECT 'column_default',
       'public.doorbells.short_code',
       pg_get_expr(d.adbin, d.adrelid)
FROM pg_attrdef d
JOIN pg_class c ON c.oid = d.adrelid
JOIN pg_namespace n ON n.oid = c.relnamespace
JOIN pg_attribute a ON a.attrelid = c.oid AND a.attnum = d.adnum
WHERE n.nspname = 'public'
  AND c.relname = 'doorbells'
  AND a.attname = 'short_code'
ORDER BY tipo, objeto;
