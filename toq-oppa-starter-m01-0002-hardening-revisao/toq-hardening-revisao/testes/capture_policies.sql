-- Captura da definição completa das políticas (antes/depois da 0002).
-- Uso: psql -f capture_policies.sql  (como superusuário, banco toqtest)
-- A saída é determinística (ORDER BY) e serve para diff antes/depois.
\pset tuples_only on
\pset format unaligned
\pset fieldsep '|'
SELECT schemaname || '|' || tablename || '|' || policyname || '|' || cmd
       || '|' || coalesce(qual, '') || '|' || coalesce(with_check, '')
       || '|' || coalesce(array_to_string(roles, ','), '')
FROM pg_policies
WHERE schemaname IN ('public', 'storage')
ORDER BY schemaname, tablename, policyname;
