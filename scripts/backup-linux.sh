#!/usr/bin/env bash
set -euo pipefail
umask 077
source "$(dirname "${BASH_SOURCE[0]}")/maintenance-common.sh"
: "${PGDATABASE:?Indicá la base que se va a respaldar mediante PGDATABASE}"
[[ $# -eq 1 && -d "$1" ]] || { echo "Uso: $0 DIRECTORIO_DE_RESPALDOS" >&2; exit 2; }
check_storage_path
destination=$(realpath -- "$1")
[[ "$destination/" != "$DT_STORAGE_ROOT/"* && -d "$DT_STORAGE_ROOT" ]] ||
    { echo "El almacén debe existir y el destino debe quedar fuera de él." >&2; exit 1; }

lock_maintenance
work=$(mktemp -d "$destination/.dimension-tech.XXXXXXXX")
restart=false
cleanup() {
    local result=$?
    if $restart; then systemctl start "$DT_SERVICE" || result=1; fi
    if [[ -d "$work" ]]; then rm -rf -- "$work"; fi
    exit "$result"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
service_state=$(systemctl show -p ActiveState --value "$DT_SERVICE")
case "$service_state" in
    active) restart=true; systemctl stop "$DT_SERVICE" ;;
    inactive|failed) ;;
    *) echo "Estado inesperado del servicio: $service_state" >&2; exit 1 ;;
esac

[[ -z "$(find "$DT_STORAGE_ROOT" -mindepth 1 ! -type f ! -type d -print -quit)" ]] ||
    { echo "El almacén incluye enlaces simbólicos o entradas especiales." >&2; exit 1; }
pg_dump --format=custom --file="$work/database.dump" --dbname="$PGDATABASE"
# RRHH y logos se guardan dentro del almacén junto con adjuntos de recepción.
tar --create --hard-dereference --gzip --file="$work/files.tar.gz" --directory="$DT_STORAGE_ROOT" .
if $restart; then systemctl start "$DT_SERVICE"; restart=false; fi
(cd "$work" && sha256sum database.dump files.tar.gz > SHA256SUMS)
final="$destination/dimension-tech-$(date -u +%Y%m%dT%H%M%SZ)-${work##*.}"
mv -T -- "$work" "$final"
printf '%s\n' "$final"
