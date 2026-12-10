#!/usr/bin/env bash
set -euo pipefail
umask 077
source "$(dirname "${BASH_SOURCE[0]}")/maintenance-common.sh"
: "${PGDATABASE:?Indicá la base vacía de destino mediante PGDATABASE}"
[[ $# -eq 1 && -d "$1" ]] || { echo "Uso: $0 RESPALDO" >&2; exit 2; }
check_storage_path
backup=$(realpath -- "$1")
lock_maintenance
case "$(systemctl show -p ActiveState --value "$DT_SERVICE")" in
    inactive|failed) ;;
    *) echo "Detené el backend antes de restaurar." >&2; exit 1 ;;
esac
if [[ -e "$DT_STORAGE_ROOT" ]]; then
    [[ -d "$DT_STORAGE_ROOT" && -z "$(find "$DT_STORAGE_ROOT" -mindepth 1 -print -quit)" ]] ||
        { echo "La restauración requiere una ruta de archivos vacía." >&2; exit 1; }
fi
[[ "$(psql -X -At -v ON_ERROR_STOP=1 -c "SELECT
  (SELECT count(*) FROM pg_namespace WHERE nspname NOT LIKE 'pg_%' AND nspname NOT IN ('public', 'information_schema')) +
  (SELECT count(*) FROM pg_class WHERE relnamespace = 'public'::regnamespace)")" == 0 ]] ||
    { echo "La restauración requiere una base dedicada vacía." >&2; exit 1; }
(cd "$backup" && sha256sum database.dump files.tar.gz | cmp - SHA256SUMS)

stage=$(mktemp -d "$(dirname "$DT_STORAGE_ROOT")/.restore-files.XXXXXXXX")
trap 'if [[ -d "$stage" ]]; then rm -rf -- "$stage"; fi' EXIT
# Validar el contenido antes de tocar la base. El filtro impide rutas fuera del destino.
python3 - "$backup/files.tar.gz" "$stage" <<'PY'
import sys
import tarfile

with tarfile.open(sys.argv[1], "r:gz") as archive:
    members = archive.getmembers()
    if any(not (member.isfile() or member.isdir()) for member in members):
        raise SystemExit("El respaldo contiene entradas de archivo no admitidas.")
    archive.extractall(sys.argv[2], members=members, filter="data")
PY
if [[ ${EUID} -eq 0 ]]; then
    chown -R "${DT_STORAGE_OWNER:-dimension-tech:dimension-tech}" "$stage"
fi
pg_restore --exit-on-error --single-transaction --no-owner --dbname="$PGDATABASE" "$backup/database.dump"
mv -T -- "$stage" "$DT_STORAGE_ROOT"
echo "Base PostgreSQL y archivos restaurados en el destino indicado."
