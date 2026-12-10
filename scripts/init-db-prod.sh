#!/usr/bin/env bash
# Aplica el esquema en una base PostgreSQL 16 dedicada, provisionada previamente.
set -euo pipefail
export LC_ALL=C
: "${PGDATABASE:?Indicá la base PostgreSQL dedicada mediante PGDATABASE}"
root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
shopt -s nullglob
migrations=("$root"/db/migrations/[0-9][0-9][0-9][0-9]_*.sql)
(( ${#migrations[@]} > 0 )) || { echo "No se encontraron migraciones." >&2; exit 1; }

cat > "$work/migrate.sql" <<'SQL'
SELECT pg_advisory_xact_lock(681403, 1);
DO $$
BEGIN
    IF current_setting('server_version_num')::int / 10000 <> 16 THEN
        RAISE EXCEPTION 'El despliegue requiere PostgreSQL 16';
    END IF;
    IF to_regnamespace('dimension_tech') IS NOT NULL
       AND to_regclass('dimension_deploy.schema_migrations') IS NULL THEN
        RAISE EXCEPTION 'La base ya contiene un esquema sin historial. Verificá su origen antes de migrar.';
    END IF;
    IF to_regnamespace('dimension_tech') IS NULL
       AND to_regclass('dimension_deploy.schema_migrations') IS NOT NULL THEN
        RAISE EXCEPTION 'Existe un historial de migraciones pero falta el esquema de aplicación';
    END IF;
END
$$;
CREATE SCHEMA IF NOT EXISTS dimension_deploy;
CREATE TABLE IF NOT EXISTS dimension_deploy.schema_migrations (
    filename text PRIMARY KEY,
    checksum text NOT NULL,
    applied_at timestamptz NOT NULL DEFAULT now()
);
SQL

expected=1
for file in "${migrations[@]}"; do
    name=${file##*/}
    [[ "$name" =~ ^([0-9]{4})_[a-zA-Z0-9_-]+\.sql$ && $((10#${name:0:4})) -eq $expected ]] ||
        { echo "Secuencia o nombre inválido de migración: $name" >&2; exit 1; }
    expected=$((expected + 1))
    checksum=$(sha256sum "$file" | cut -d' ' -f1)
    # Los archivos históricos son transaccionales o no declaran transacción.
    # Se retiran únicamente los delimitadores de envoltura para incluir el registro en la misma transacción.
    awk '
        /^[[:space:]]*\\/ { exit 2 }
        /^[[:space:]]*(--.*)?$/ { print; next }
        {
            line=toupper($0)
            if (line ~ /^[[:space:]]*BEGIN;[[:space:]]*$/ && !seen) { wrapped=1; seen=1; next }
            if (line ~ /^[[:space:]]*COMMIT;[[:space:]]*$/ && wrapped && !ended) { ended=1; next }
            if (ended || line ~ /^[[:space:]]*(BEGIN|COMMIT|ROLLBACK)([[:space:]]|;)/) exit 2
            seen=1
            print
        }
        END { if (wrapped && !ended) exit 2 }
    ' "$file" > "$work/body.sql" || { echo "Transacción o metacomando no compatible: $name" >&2; exit 1; }
    {
        cat <<SQL
DO \$\$
BEGIN
    IF EXISTS (SELECT 1 FROM dimension_deploy.schema_migrations WHERE filename = '$name' AND checksum <> '$checksum') THEN
        RAISE EXCEPTION 'Cambió la huella de la migración aplicada $name';
    END IF;
END
\$\$;
SELECT EXISTS (SELECT 1 FROM dimension_deploy.schema_migrations WHERE filename = '$name') AS applied \\gset
\\if :applied
\\else
\\echo Aplicando $name
SQL
        cat "$work/body.sql"
        printf "\nINSERT INTO dimension_deploy.schema_migrations (filename, checksum) VALUES ('%s', '%s');\nRESET ALL;\n\\\\endif\n" "$name" "$checksum"
    } >> "$work/migrate.sql"
done

cat >> "$work/migrate.sql" <<SQL
DO \$\$
BEGIN
    IF (SELECT count(*) FROM dimension_deploy.schema_migrations) <> ${#migrations[@]} THEN
        RAISE EXCEPTION 'La base contiene migraciones ajenas a esta versión';
    END IF;
END
\$\$;
SQL

psql -X -v ON_ERROR_STOP=1 --single-transaction -f - < "$work/migrate.sql"
