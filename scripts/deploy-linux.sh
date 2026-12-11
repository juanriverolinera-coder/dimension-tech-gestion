#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
source "$root/scripts/maintenance-common.sh"
: "${PGDATABASE:?Indicá la base productiva mediante PGDATABASE}"
[[ $EUID -eq 0 && $# -eq 2 && -r "$1" && -s "$2/index.html" ]] ||
    { echo "Uso como root: $0 BACKEND.jar DIRECTORIO_DIST" >&2; exit 2; }
jar=$(realpath -- "$1")
web=$(realpath -- "$2")
base=/opt/dimension-tech
env_file=/etc/dimension-tech/backend.env

# El servidor debe haber provisionado el usuario de servicio, sus secretos y la CA interna.
id dimension-tech >/dev/null
for setting in "DB_URL=jdbc:postgresql://127.0.0.1:5432/$PGDATABASE" "SERVER_ADDRESS=127.0.0.1" "SERVER_PORT=8080" \
    "DIMENSION_TECH_STORAGE_ROOT=$DT_STORAGE_ROOT" "DIMENSION_TECH_RRHH_STORAGE_ROOT=$DT_STORAGE_ROOT/rrhh" \
    "ARCA_ENABLED=false" "MP_POINT_ENABLED=false"; do
    grep -Fxq "$setting" "$env_file" || { echo "Falta la configuración local requerida: ${setting%%=*}" >&2; exit 1; }
done
[[ "$DT_STORAGE_ROOT" == /var/lib/dimension-tech/files ]] ||
    { echo "El despliegue en Ubuntu requiere el almacén /var/lib/dimension-tech/files." >&2; exit 1; }
check_storage_path
systemd-analyze verify "$root/deploy/systemd/dimension-tech-backend.service"
[[ -r /etc/dimension-tech/tls/fullchain.pem && -r /etc/dimension-tech/tls/privkey.pem ]] ||
    { echo "Instalá primero el certificado LAN y su clave." >&2; exit 1; }
[[ -z "$(find "$web" -type l -print -quit)" ]] || { echo "dist no puede contener enlaces simbólicos." >&2; exit 1; }

lock_maintenance
install -d -m 0755 "$base" "$base/releases"
install -d -o dimension-tech -g dimension-tech -m 0750 \
    "$DT_STORAGE_ROOT" "$DT_STORAGE_ROOT/rrhh" "$DT_STORAGE_ROOT/branding" "$DT_STORAGE_ROOT/android-releases"

release_id=$({ sha256sum < "$jar"; cd "$web"; find . -type f -print0 | LC_ALL=C sort -z | xargs -0 -r sha256sum; } | sha256sum | cut -d' ' -f1)
release="$base/releases/$release_id"
work=$(mktemp -d "$base/releases/.stage.XXXXXXXX")
proxy_work=$(mktemp -d "$base/.proxy.XXXXXXXX")
proxy_site=/etc/nginx/sites-available/dimension-tech
proxy_link=/etc/nginx/sites-enabled/dimension-tech
proxy_changed=false
previous=$(readlink "$base/current" || :)
activated=false
stopped=false
cleanup() {
    local result=$?
    rm -rf -- "$work"
    if (( result != 0 )) && $proxy_changed; then
        if [[ -e "$proxy_work/site" || -L "$proxy_work/site" ]]; then
            mv -Tf "$proxy_work/site" "$proxy_site" || true
        else rm -f -- "$proxy_site"; fi
        if [[ -e "$proxy_work/link" || -L "$proxy_work/link" ]]; then
            mv -Tf "$proxy_work/link" "$proxy_link" || true
        else rm -f -- "$proxy_link"; fi
        nginx -t && systemctl reload nginx || true
    fi
    rm -rf -- "$proxy_work"
    if (( result != 0 )) && $activated; then
        if [[ -n "$previous" ]]; then
            ln -sfnT "$previous" "$base/.current-next"
            mv -Tf "$base/.current-next" "$base/current"
            systemctl restart "$DT_SERVICE" || true
        else
            systemctl stop "$DT_SERVICE" || true
            rm -f -- "$base/current"
        fi
    elif (( result != 0 )) && $stopped; then
        systemctl start "$DT_SERVICE" || true
    fi
    exit "$result"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

if [[ ! -d "$release" ]]; then
    chmod 0755 "$work"
    install -m 0644 "$jar" "$work/backend.jar"
    cp -R -- "$web" "$work/web"
    find "$work/web" -type d -exec chmod 0755 {} +
    find "$work/web" -type f -exec chmod 0644 {} +
    mv -T "$work" "$release"
fi

# Se requiere un respaldo previo para una actualización. No se ejecutan migraciones con el backend sirviendo.
if systemctl is-active --quiet "$DT_SERVICE"; then
    systemctl stop "$DT_SERVICE"
    stopped=true
fi
"$root/scripts/init-db-prod.sh"
install -m 0644 "$root/deploy/systemd/dimension-tech-backend.service" "/etc/systemd/system/$DT_SERVICE"
systemctl daemon-reload
ln -sfnT "$release" "$base/.current-next"
mv -Tf "$base/.current-next" "$base/current"
activated=true
systemctl restart "$DT_SERVICE"

ready=false
for ((attempt=0; attempt<30; attempt++)); do
    if curl --fail --silent --max-time 2 http://127.0.0.1:8080/api/v1/health/ready >/dev/null; then ready=true; break; fi
    sleep 1
done
$ready || { echo "El backend no alcanzó el estado listo." >&2; exit 1; }

if [[ -e "$proxy_site" || -L "$proxy_site" ]]; then cp -a -- "$proxy_site" "$proxy_work/site"; fi
if [[ -e "$proxy_link" || -L "$proxy_link" ]]; then cp -a -- "$proxy_link" "$proxy_work/link"; fi
proxy_changed=true
install -m 0644 "$root/deploy/nginx/dimension-tech.conf" "$proxy_work/next"
mv -Tf "$proxy_work/next" "$proxy_site"
ln -sfnT "$proxy_site" "$proxy_link"
nginx -t
systemctl reload nginx
systemctl enable "$DT_SERVICE"
printf 'Versión activada: %s\n' "$release_id"
