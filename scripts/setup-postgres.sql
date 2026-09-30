\set ON_ERROR_STOP on

-- Run with psql -U postgres -d postgres -W -f scripts/setup-postgres.sql.
-- Existing roles/databases are left unchanged.
SELECT EXISTS(SELECT 1 FROM pg_roles WHERE rolname = 'signmate') AS role_exists \gset
\if :role_exists
  \echo Role signmate already exists; its password and permissions are unchanged.
\else
  CREATE ROLE signmate LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE;
  \echo Choose a password for the NEW application role signmate:
  \password signmate
\endif

SELECT EXISTS(SELECT 1 FROM pg_database WHERE datname = 'signmate') AS database_exists \gset
\if :database_exists
  \echo Database signmate already exists; its contents and owner are unchanged.
\else
  CREATE DATABASE signmate OWNER signmate ENCODING 'UTF8' TEMPLATE template0;
\endif

SELECT datname, pg_get_userbyid(datdba) AS owner
FROM pg_database WHERE datname = 'signmate';

