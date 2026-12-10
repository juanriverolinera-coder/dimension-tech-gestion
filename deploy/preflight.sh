#!/usr/bin/env bash
# Comprobación no destructiva de requisitos para una instalación de prueba.
set -uo pipefail
errors=0
check() {
  local title="$1"; shift
  if "$@" >/dev/null 2>&1; then printf 'OK   %s\n' "$title"
  else printf 'FALTA %s\n' "$title"; errors=$((errors+1)); fi
}
echo "Dimensión Tech - diagnóstico previo (no instala ni modifica nada)"
check "Java 21 disponible" bash -c 'java -version 2>&1 | grep -q "\"21\."'
check "PostgreSQL instalado" command -v psql
check "Herramientas de respaldo PostgreSQL" bash -c 'command -v pg_dump && command -v pg_restore'
check "Python con filtro seguro de extracción" python3 -c 'import tarfile; assert hasattr(tarfile, "data_filter")'
check "Dominio local resuelto" getent hosts dimensiontech.lan
check "Certificado TLS LAN" test -r /etc/dimension-tech/tls/fullchain.pem
check "PostgreSQL activo" bash -c 'pg_isready -h 127.0.0.1 -p 5432'
check "Nginx instalado" command -v nginx
check "Configuración de Nginx válida" bash -c 'nginx -t 2>&1'
check "Servicio SSH disponible" command -v ssh
check "Herramienta curl disponible" command -v curl
if command -v curl >/dev/null 2>&1; then
  if curl --silent --fail --max-time 3 http://127.0.0.1:8080/api/v1/health >/dev/null; then
    echo "OK   API del backend responde en 127.0.0.1:8080"
  else
    echo "INFO API no responde todavía; normal antes del despliegue"
  fi
fi
echo "Resultado: $errors requisitos de infraestructura pendientes."
if [ "$errors" -ne 0 ]; then exit 1; fi
