#!/usr/bin/env bash
# Creates one database and one login role per service. Safe to run again:
#   docker compose exec postgres bash /docker-entrypoint-initdb.d/01-databases.sh
# Each role owns only its database, and PUBLIC may not connect to any of them.
set -euo pipefail
admin=${POSTGRES_USER:?}

for svc in user course enrollment progress assessment notification; do
  var="$(echo "$svc" | tr '[:lower:]' '[:upper:]')_DB_PASSWORD"
  password=${!var:?"$var is required"}
  role="${svc}_svc"
  db="${svc}db"
  psql -v ON_ERROR_STOP=1 -U "$admin" -d postgres -q \
       -v role="$role" -v db="$db" -v password="$password" <<'SQL'
SELECT format('CREATE ROLE %I LOGIN', :'role')
 WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'role') \gexec
ALTER ROLE :"role" WITH LOGIN PASSWORD :'password';
SELECT format('CREATE DATABASE %I OWNER %I', :'db', :'role')
 WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = :'db') \gexec
ALTER DATABASE :"db" OWNER TO :"role";
REVOKE ALL ON DATABASE :"db" FROM PUBLIC;
GRANT CONNECT, TEMPORARY ON DATABASE :"db" TO :"role";
SQL
  # Hand over the schema and any tables created earlier by the admin role.
  psql -v ON_ERROR_STOP=1 -U "$admin" -d "$db" -q -v role="$role" <<'SQL'
ALTER SCHEMA public OWNER TO :"role";
SELECT format('ALTER TABLE public.%I OWNER TO %I', tablename, :'role')
  FROM pg_tables WHERE schemaname = 'public' AND tableowner <> :'role' \gexec
SELECT format('ALTER SEQUENCE public.%I OWNER TO %I', sequencename, :'role')
  FROM pg_sequences WHERE schemaname = 'public' AND sequenceowner <> :'role' \gexec
SQL
done
echo "Service databases ready"
