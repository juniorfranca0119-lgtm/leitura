-- Stubs mínimos do Supabase para testar as migrations 0001 (rev. 2) e
-- 0002 (hardening) em PostgreSQL 17 isolado (sem conexão com o Supabase
-- real). Adaptado de testes-rls/setup_stubs.sql da auditoria final.
-- Criado ANTES de rodar as migrations. Desvios documentados:
--  * auth.uid() lê a variável de sessão app.uid (no Supabase, lê o JWT).
--  * storage.foldername() é reimplementada (no Supabase é função interna).
--  * storage.objects tem só as colunas usadas pelas políticas.
--  * A publicação supabase_realtime é criada vazia.
--  * pg_cron NÃO é instalado (o job de retenção está comentado).
--  * pgcrypto é instalado no schema `extensions` (como no Supabase
--    real, onde a extensão fica em `extensions`); a 0001 faz
--    `create extension if not exists pgcrypto` e o comando vira no-op.
-- Executar como superusuário (postgres) no banco de testes.

-- pgcrypto no schema extensions (espelha o Supabase real)
CREATE SCHEMA IF NOT EXISTS extensions;
CREATE EXTENSION IF NOT EXISTS pgcrypto WITH SCHEMA extensions;

-- Papéis do Supabase (sem login; RLS usa `authenticated`)
-- (criados ANTES de qualquer GRANT que os referencie)
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
    CREATE ROLE authenticated NOLOGIN;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
    CREATE ROLE anon NOLOGIN;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'service_role') THEN
    CREATE ROLE service_role NOLOGIN BYPASSRLS;
  END IF;
END $$;

GRANT USAGE ON SCHEMA extensions TO authenticated, anon, service_role;

-- Schema auth: tabela de usuários + auth.uid() via variável de sessão
CREATE SCHEMA IF NOT EXISTS auth;
CREATE TABLE IF NOT EXISTS auth.users (
  id uuid PRIMARY KEY,
  email text,
  raw_user_meta_data jsonb
);
CREATE OR REPLACE FUNCTION auth.uid() RETURNS uuid
LANGUAGE sql STABLE AS $$
  SELECT NULLIF(current_setting('app.uid', true), '')::uuid;
$$;

-- Schema storage: buckets, objects e foldername()
CREATE SCHEMA IF NOT EXISTS storage;
CREATE TABLE IF NOT EXISTS storage.buckets (
  id text PRIMARY KEY,
  name text,
  public boolean NOT NULL DEFAULT false
);
CREATE TABLE IF NOT EXISTS storage.objects (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  bucket_id text,
  name text,
  owner uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  last_accessed_at timestamptz NOT NULL DEFAULT now(),
  metadata jsonb
);
CREATE OR REPLACE FUNCTION storage.foldername(p text) RETURNS text[]
LANGUAGE sql IMMUTABLE AS $$
  SELECT CASE
    WHEN array_length(string_to_array(p, '/'), 1) > 1
    THEN (string_to_array(p, '/'))[1:array_length(string_to_array(p, '/'), 1) - 1]
    ELSE ARRAY[]::text[]
  END;
$$;

-- RLS no Storage: no Supabase real, storage.objects já tem RLS habilitado.
-- No banco vanilla é preciso habilitar explicitamente, senão as políticas
-- criadas pela migration não são avaliadas.
ALTER TABLE storage.objects ENABLE ROW LEVEL SECURITY;
ALTER TABLE storage.buckets ENABLE ROW LEVEL SECURITY;

-- Publicação Realtime (vazia; a migration adiciona as tabelas)
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_publication WHERE pubname = 'supabase_realtime') THEN
    CREATE PUBLICATION supabase_realtime;
  END IF;
END $$;

-- Concessões padrão de um projeto Supabase (NÃO fazem parte das migrations
-- auditadas; sem elas, nenhum papel conseguiria sequer acessar as tabelas
-- e as políticas RLS nem seriam avaliadas). No Supabase, `authenticated`
-- e `anon` recebem USAGE nos schemas e DML nas tabelas por padrão.
GRANT USAGE ON SCHEMA public, auth, storage TO authenticated, anon, service_role;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO authenticated, service_role;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA storage TO authenticated, service_role;
GRANT SELECT ON ALL TABLES IN SCHEMA auth TO authenticated, service_role;
-- service_role administra usuários (Auth Admin API) e por isso tem DML
-- em auth.users no Supabase real; sem isso, a sonda de trigger não
-- conseguiria inserir usuários como service_role.
GRANT INSERT, UPDATE, DELETE ON auth.users TO service_role;
GRANT EXECUTE ON ALL FUNCTIONS IN SCHEMA auth TO authenticated, service_role;
GRANT EXECUTE ON ALL FUNCTIONS IN SCHEMA storage TO authenticated, service_role;
GRANT EXECUTE ON ALL FUNCTIONS IN SCHEMA public TO authenticated, anon, service_role;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO authenticated, service_role;
-- Em projetos Supabase existentes, funções novas em public também recebem
-- EXECUTE direto de anon/authenticated/service_role por default privileges,
-- além do EXECUTE global a PUBLIC do PostgreSQL. Modelar isso é essencial
-- para capturar o estado pós-0001 e validar a revogação dos defaults na
-- 0002 revisada.
ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA public
  GRANT EXECUTE ON FUNCTIONS TO anon, authenticated, service_role;
ALTER DEFAULT PRIVILEGES IN SCHEMA storage GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO authenticated, service_role;

-- search_path padrão do banco: espelha o Supabase real, cujo
-- search_path inclui o schema `extensions` (é por isso que a 0001
-- original, que usa gen_random_bytes sem qualificar, funciona no
-- Supabase). Sem isso, o DEFAULT gen_short_code(8) da 0001 falha no
-- cluster isolado com "function gen_random_bytes does not exist".
-- A 0002 revisada qualifica extensions.gen_random_bytes e usa search_path
-- vazio nas funções, por isso não depende deste valor.
DO $$
BEGIN
  EXECUTE format('ALTER DATABASE %I SET search_path TO "$user", public, extensions',
                 current_database());
END $$;
