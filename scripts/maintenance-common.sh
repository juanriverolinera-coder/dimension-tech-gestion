#!/usr/bin/env bash

DT_STORAGE_ROOT=${DT_STORAGE_ROOT:-/var/lib/dimension-tech/files}
DT_MAINTENANCE_LOCK=${DT_MAINTENANCE_LOCK:-/run/lock/dimension-tech-maintenance.lock}
DT_SERVICE=${DT_SERVICE:-dimension-tech-backend.service}

check_storage_path() {
    [[ "$DT_STORAGE_ROOT" = /* && "$DT_STORAGE_ROOT" != / && "${DT_STORAGE_ROOT%/}" = "$DT_STORAGE_ROOT" &&
       "$(realpath -m -- "$DT_STORAGE_ROOT")" = "$DT_STORAGE_ROOT" ]] ||
        { echo "La ruta de archivos debe ser absoluta, canónica y sin enlaces simbólicos." >&2; exit 1; }
}

lock_maintenance() {
    exec 8>"$DT_MAINTENANCE_LOCK"
    flock -x 8
}
