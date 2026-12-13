#!/bin/sh
set -eu

db_host="${DB_WAIT_HOST:-datatables-postgres}"
db_port="${DB_WAIT_PORT:-5432}"
db_name="${DB_WAIT_DATABASE:-datatables}"
db_user="${DB_WAIT_USER:-postgres}"

echo "Waiting for PostgreSQL at ${db_host}:${db_port}/${db_name}..."
until pg_isready -q -h "$db_host" -p "$db_port" -U "$db_user" -d "$db_name"; do
  sleep 2
done

exec java -jar app.jar
