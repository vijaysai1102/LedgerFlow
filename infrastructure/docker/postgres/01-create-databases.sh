#!/bin/sh
# Runs once, when the data volume is empty. Each service gets its own login and database.
set -eu

create_service_database() {
    psql -v ON_ERROR_STOP=1 -v name="$1" -v password="$2" --username "$POSTGRES_USER" --dbname postgres <<'SQL'
CREATE ROLE :"name" LOGIN PASSWORD :'password';
CREATE DATABASE :"name" OWNER :"name";
REVOKE CONNECT ON DATABASE :"name" FROM PUBLIC;
SQL
}

create_service_database ledgerflow_banking "$BANKING_DATABASE_PASSWORD"
create_service_database ledgerflow_notifications "$NOTIFICATION_DATABASE_PASSWORD"
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname ledgerflow_banking \
    -c "CREATE EXTENSION IF NOT EXISTS pg_stat_statements"
