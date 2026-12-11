#!/usr/bin/env bash
# Verifica el JAR en dos estados de una base de prueba con historial de producción.
set -euo pipefail
root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
jar=$(realpath -- "${1:?Indicá el JAR de backend}")
port=${DT_MIGRATION_TEST_PORT:-18094}
work=$(mktemp -d)
db="dimension_startup_test_${BASHPID}"
pid=""
created=false
stop_backend() {
    if [[ -n "$pid" ]]; then
        kill "$pid" 2>/dev/null || true
        wait "$pid" 2>/dev/null || true
        pid=""
    fi
}
cleanup() {
    stop_backend
    if $created; then dropdb "$db"; fi
    rm -rf -- "$work"
}
trap cleanup EXIT
createdb "$db"
created=true
export PGDATABASE="$db"

mkdir -p "$work/legacy/scripts" "$work/legacy/db/migrations"
cp "$root/scripts/init-db-prod.sh" "$work/legacy/scripts/"
cp "$root"/db/migrations/{00[0-7][0-9],0080}_*.sql "$work/legacy/db/migrations/"
"$work/legacy/scripts/init-db-prod.sh"

psql_test() { psql -X -v ON_ERROR_STOP=1 "$@"; }

start_backend() {
    DB_URL="jdbc:postgresql://${PGHOST:-127.0.0.1}:${PGPORT:-5432}/$db" \
        DB_USER="${PGUSER:?}" DB_PASSWORD="${PGPASSWORD:?}" \
        SERVER_ADDRESS=127.0.0.1 SERVER_PORT="$port" DIMENSION_TECH_STORAGE_ROOT="$work/files" \
        java -Xmx512m -jar "$jar" --spring.profiles.active=prod >"$work/backend.log" 2>&1 &
    pid=$!
    for ((attempt=0; attempt<90; attempt++)); do
        if curl --fail --silent --max-time 1 "http://127.0.0.1:$port/api/v1/health/ready" >/dev/null; then return; fi
        if ! kill -0 "$pid" 2>/dev/null; then break; fi
        sleep 1
    done
    cat "$work/backend.log" >&2
    return 1
}

start_backend
expected=$(find "$root/db/migrations" -maxdepth 1 -name '*.sql' | wc -l)
[[ $(psql_test -Atc 'SELECT count(*) FROM dimension_deploy.schema_migrations') -eq $expected ]]
grep -q 'Aplicando 0081_' "$work/backend.log"
grep -q 'Aplicando 0094_' "$work/backend.log"
stop_backend

# Simula una deriva posterior a 0093 y una capacidad de Configuración agregada
# en la instalación. Se cambian exclusivamente los objetos de esta base desechable.
psql_test <<'SQL'
DELETE FROM dimension_deploy.schema_migrations WHERE filename LIKE '0094_%';
DROP TABLE dimension_tech.rrhh_legajos;
DROP TABLE dimension_tech.inventario_salon_saldos;
ALTER TABLE dimension_tech.categorias_productos DROP COLUMN tipo_item;
ALTER TABLE dimension_tech.productos DROP COLUMN sucursal_id;
ALTER TABLE dimension_tech.inventario_movimientos DROP COLUMN sucursal_id;
INSERT INTO dimension_tech.permisos (codigo, modulo, accion, recurso, descripcion)
VALUES ('configuracion.prueba_caseros', 'configuracion', 'editar', 'prueba', 'Prueba del arranque');
SQL
start_backend
grep -q 'Aplicando 0094_' "$work/backend.log"
psql_test <<'SQL'
SELECT estado_laboral FROM dimension_tech.rrhh_legajos LIMIT 0;
SELECT cantidad FROM dimension_tech.inventario_salon_saldos LIMIT 0;
SELECT sucursal_id FROM dimension_tech.productos LIMIT 0;
SELECT sucursal_id FROM dimension_tech.inventario_movimientos LIMIT 0;
SELECT tipo_item FROM dimension_tech.categorias_productos LIMIT 0;
DO $$
BEGIN
    IF (SELECT count(*) FROM dimension_tech.roles r
        JOIN dimension_tech.rol_permisos rp ON rp.rol_id = r.id AND rp.alcance = 'GLOBAL'
        JOIN dimension_tech.permisos p ON p.id = rp.permiso_id
        WHERE r.codigo IN ('ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO')
          AND p.codigo = 'configuracion.prueba_caseros') <> 2 THEN
        RAISE EXCEPTION 'Faltan permisos de Configuración para Administración';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM dimension_tech.categorias_productos WHERE codigo = 'REP_BATERIA' AND tipo_item = 'REPUESTO')
       OR NOT EXISTS (SELECT 1 FROM dimension_tech.categorias_productos WHERE codigo = 'COM_FUNDAS' AND tipo_item = 'PRODUCTO') THEN
        RAISE EXCEPTION 'No se reparó la clasificación comercial y de repuestos';
    END IF;
END
$$;
SQL
stop_backend

# La reparación también debe ser idempotente y la herramienta de despliegue
# tiene que aceptar las huellas registradas por Java.
psql_test -f "$root/db/migrations/0094_reparacion_esquema_caseros.sql"
"$root/scripts/init-db-prod.sh"
start_backend
if grep -q 'Aplicando [0-9]' "$work/backend.log"; then
    cat "$work/backend.log" >&2
    exit 1
fi
printf 'Arranque verificado desde 0080, reparación de deriva en 0093 y reinicio sin reaplicar SQL.\n'
