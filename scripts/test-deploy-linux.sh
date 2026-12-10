#!/usr/bin/env bash
# Smoke test de CI. Requiere un rol PostgreSQL 16 autorizado a crear bases descartables.
set -euo pipefail
export LC_ALL=C
root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
work=$(mktemp -d)
source_db="dimension_c1_source_${BASHPID}"
target_db="dimension_c1_target_${BASHPID}"
created_source=false
created_target=false
cleanup() {
    local result=$?
    if $created_target; then dropdb -- "$target_db" || result=1; fi
    if $created_source; then dropdb -- "$source_db" || result=1; fi
    rm -rf -- "$work"
    exit "$result"
}
trap cleanup EXIT
createdb -- "$source_db"
created_source=true
createdb -- "$target_db"
created_target=true
export PGDATABASE="$source_db"
export DT_STORAGE_ROOT="$work/files" DT_MAINTENANCE_LOCK="$work/maintenance.lock"
export DT_STORAGE_OWNER="$(id -u):$(id -g)" DT_TEST_SERVICE_STATE="$work/service"
mkdir -p "$work/bin" "$work/backups" "$DT_STORAGE_ROOT/rrhh" "$DT_STORAGE_ROOT/branding"
cat > "$work/bin/systemctl" <<'SH'
#!/usr/bin/env bash
set -euo pipefail
case "$1" in
    show) cat "$DT_TEST_SERVICE_STATE" ;;
    stop) printf 'inactive\n' > "$DT_TEST_SERVICE_STATE" ;;
    start) printf 'active\n' > "$DT_TEST_SERVICE_STATE" ;;
    *) exit 1 ;;
esac
SH
chmod +x "$work/bin/systemctl"
export PATH="$work/bin:$PATH"
printf 'active\n' > "$DT_TEST_SERVICE_STATE"

"$root/scripts/init-db-prod.sh"
"$root/scripts/init-db-prod.sh"
expected=$(find "$root/db/migrations" -maxdepth 1 -name '*.sql' | wc -l)
actual=$(psql -X -Atc 'SELECT count(*) FROM dimension_deploy.schema_migrations')
[[ "$expected" -eq "$actual" ]]
psql -X -v ON_ERROR_STOP=1 -c "UPDATE dimension_tech.company_branding SET dark_logo='logo.png', commercial_name='Marca de prueba'"
printf 'adjunto de prueba\n' > "$DT_STORAGE_ROOT/rrhh/legajo.pdf"
printf 'logo de prueba\n' > "$DT_STORAGE_ROOT/branding/logo.png"
backup=$("$root/scripts/backup-linux.sh" "$work/backups")
[[ "$(cat "$DT_TEST_SERVICE_STATE")" = active ]]

export PGDATABASE="$target_db" DT_STORAGE_ROOT="$work/restored"
if "$root/scripts/restore-linux.sh" "$backup"; then
    echo "La restauración admitió un servicio activo." >&2; exit 1
fi
printf 'inactive\n' > "$DT_TEST_SERVICE_STATE"
cp -a -- "$backup" "$work/bad"
printf 'alteración' >> "$work/bad/files.tar.gz"
if "$root/scripts/restore-linux.sh" "$work/bad"; then
    echo "La restauración aceptó un archivo alterado." >&2; exit 1
fi
mkdir "$DT_STORAGE_ROOT"
"$root/scripts/restore-linux.sh" "$backup"
cmp "$work/files/rrhh/legajo.pdf" "$DT_STORAGE_ROOT/rrhh/legajo.pdf"
cmp "$work/files/branding/logo.png" "$DT_STORAGE_ROOT/branding/logo.png"
[[ "$(psql -X -Atc "SELECT commercial_name || '/' || dark_logo FROM dimension_tech.company_branding")" == "Marca de prueba/logo.png" ]]
if "$root/scripts/restore-linux.sh" "$backup"; then
    echo "La restauración permitió sobrescribir un destino existente." >&2; exit 1
fi
echo "Migración idempotente, respaldo coordinado y restauración de base, adjunto y logo verificados."
