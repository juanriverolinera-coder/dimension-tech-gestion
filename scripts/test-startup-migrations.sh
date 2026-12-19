#!/usr/bin/env bash
# Verifica el JAR en una base desechable con historial de producción y deriva física.
set -Eeuo pipefail
trap 'printf "Falló la prueba de arranque en la línea %s.\n" "$LINENO" >&2' ERR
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
        DIMENSION_TECH_BOOTSTRAP_TOKEN="token-sintetico-migraciones-2026" \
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
grep -q 'Aplicando 0099_' "$work/backend.log"
grep -q 'Aplicando 0100_' "$work/backend.log"
grep -q 'Aplicando 0101_' "$work/backend.log"
grep -q 'Aplicando 0105_' "$work/backend.log"
grep -q 'Aplicando 0107_' "$work/backend.log"
grep -q 'Aplicando 0108_' "$work/backend.log"
grep -q 'Aplicando 0109_' "$work/backend.log"
grep -q 'Aplicando 0106_' "$work/backend.log"
grep -q 'Aplicando 0104_' "$work/backend.log"
grep -q 'Aplicando 0103_' "$work/backend.log"
grep -q 'Aplicando 0102_' "$work/backend.log"
grep -q 'Aplicando 0094_' "$work/backend.log"
stop_backend

# Simula una deriva posterior a 0093 y una capacidad de Configuración agregada
# en la instalación. Se cambian exclusivamente los objetos de esta base desechable.
psql_test <<'SQL'
DELETE FROM dimension_deploy.schema_migrations WHERE left(filename, 4) >= '0094';
INSERT INTO dimension_tech.puestos (area_id, nombre, activo)
SELECT id, 'Administración y supervisión', true FROM dimension_tech.areas WHERE nombre = 'Administración';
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
    IF NOT EXISTS (SELECT 1 FROM dimension_tech.puesto_permisos pp
                   JOIN dimension_tech.puestos p ON p.id = pp.puesto_id
                   JOIN dimension_tech.permisos permiso ON permiso.id = pp.permiso_id
                   WHERE p.nombre = 'Administración y supervisión' AND permiso.codigo = 'configuracion.prueba_caseros') THEN
        RAISE EXCEPTION 'Falta el permiso para el puesto administrativo existente';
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
stop_backend
# Simula un historial completo con la deriva física observada en Caseros.
psql_test <<'SQL'
ALTER TABLE dimension_tech.categorias_productos DROP COLUMN tipo_item, DROP COLUMN orden_visual, DROP COLUMN activa;
ALTER TABLE dimension_tech.productos DROP COLUMN sucursal_id;
DROP TABLE dimension_tech.inventario_salon_saldos;
DROP TABLE dimension_tech.rrhh_legajos;
DELETE FROM dimension_tech.tipos_equipo WHERE codigo = 'TABLET';
UPDATE dimension_tech.medios_pago SET activo = false WHERE codigo = 'DEBITO';
SQL
start_backend
grep -q 'Verificando y reparando esquema.*0097_' "$work/backend.log"
[[ $(psql_test -Atc 'SELECT count(*) FROM dimension_deploy.schema_migrations') -eq $expected ]]

[[ $(psql_test -Atc "
    SELECT to_regclass('dimension_tech.rrhh_legajos') IS NOT NULL
       AND to_regclass('dimension_tech.inventario_salon_saldos') IS NOT NULL
       AND EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'dimension_tech'
             AND table_name = 'productos' AND column_name = 'sucursal_id')
       AND (SELECT count(*) FROM information_schema.columns WHERE table_schema = 'dimension_tech'
             AND table_name = 'categorias_productos' AND column_name IN ('tipo_item', 'orden_visual', 'activa')) = 3") == t ]]

api="http://127.0.0.1:$port/api/v1"
json_field() { python3 -c 'import json, sys; print(json.load(sys.stdin)[sys.argv[1]])' "$1"; }
request() {
    local body
    if body=$(curl --fail-with-body --silent --show-error -H 'Content-Type: application/json' "$@"); then
        printf '%s' "$body"
    else
        printf '%s\n' "$body" >&2
        return 1
    fi
}
setup=$(request -H 'X-Installation-Bootstrap-Token: token-sintetico-migraciones-2026' \
    --data '{"firstName":"Admin","lastName":"Prueba","email":"arranque@example.invalid","password":"ClaveSintetica2026","organizationLegalName":"Caseros de prueba","branchCode":"CASEROS-CI","branchName":"Caseros de prueba"}' \
    "$api/bootstrap/first-administrator")
branch=$(json_field branchId <<<"$setup")
login=$(request --data '{"email":"arranque@example.invalid","password":"ClaveSintetica2026"}' "$api/auth/login")
token=$(json_field accessToken <<<"$login")
auth="Authorization: Bearer $token"
request -H "$auth" "$api/configuration/commerce" > /dev/null
tipos=$(request -H "$auth" "$api/equipment/catalog")
python3 -c 'import json,sys; assert {"CELULAR","TABLET","NOTEBOOK","PC_ESCRITORIO","CONSOLA","ACCESORIO_AUDIO","OTRO"} <= {r["code"] for r in json.load(sys.stdin)["types"]}' <<<"$tipos"
marca=$(python3 -c 'import json,sys; print(json.load(sys.stdin)["brands"][0]["id"])' <<<"$tipos")
tipo=$(request -H "$auth" --data '{"name":"Dispositivo de prueba","requiresImei":false}' "$api/equipment/types")
tipo_id=$(json_field id <<<"$tipo")
cliente=$(request -H "$auth" --data '{"firstName":"Cliente","lastName":"Mostrador","documentType":"DNI","documentNumber":"806429751","documentCountry":"AR"}' "$api/customers")
cliente_id=$(json_field id <<<"$cliente")
equipo=$(request -H "$auth" --data "{\"brandId\":\"$marca\",\"typeId\":\"$tipo_id\",\"manufacturerModel\":\"Modelo de prueba\"}" "$api/equipment/customers/$cliente_id")
equipo_id=$(json_field id <<<"$equipo")
ficha_cliente=$(request -H "$auth" "$api/customers/$cliente_id/detail")
python3 -c 'import json,sys; assert sys.argv[1] in [r["id"] for r in json.load(sys.stdin)["equipment"]]' "$equipo_id" <<<"$ficha_cliente"
estado=$(request -H "$auth" "$api/orders/catalog" | python3 -c 'import json,sys; print(next(r["id"] for r in json.load(sys.stdin)["statuses"] if r["code"]=="RECIBIDA"))')
orden=$(request -H "$auth" -H 'Idempotency-Key: recepcion-arranque-0099' --data "{\"branchId\":\"$branch\",\"customerId\":\"$cliente_id\",\"equipmentId\":\"$equipo_id\",\"initialStatusId\":\"$estado\",\"intakeChannel\":\"MOSTRADOR\",\"priority\":\"NORMAL\",\"declaredFault\":\"No enciende\",\"lockPatternDeclared\":false,\"diagnosticConsent\":true,\"dataConsent\":true,\"conditionsVersion\":\"RECEPCION-1\"}" "$api/orders")
[[ $(json_field statusCode <<<"$orden") == RECIBIDA ]]
python3 - "$branch" "$cliente_id" "$equipo_id" "$estado" > "$work/recepcion.json" <<'PYTHON'
import json
import sys
branch, customer, equipment, state = sys.argv[1:]
json.dump({
    "order": {"branchId": branch, "customerId": customer, "equipmentId": equipment,
              "initialStatusId": state, "priority": "NORMAL", "intakeChannel": "MOSTRADOR",
              "declaredFault": "No enciende", "lockPatternDeclared": False,
              "diagnosticConsent": True, "dataConsent": True, "conditionsVersion": "RECEPCION-1"},
    "diagram": "NOTEBOOK",
    "inspection": {"checks": {"CAMARA_FRONTAL": "FUNCIONA", "CARGA": "FALLA"},
                   "estimate": "9000.50", "deposit": "1200.75", "unlockConsent": True,
                   "unlock": {"type": "PATRON", "pattern": [1, 2, 3, 6]}},
    "items": [{"type": "ACCESORIO", "description": "Cargador", "quantity": 1, "condition": "BUENO"}],
    "marks": [{"view": view, "damage": "ROTO", "x": 250 + i * 20, "y": 750, "note": "Borde rajado"}
              for i, view in enumerate(("FRENTE", "DORSO", "IZQUIERDO", "DERECHO", "SUPERIOR", "INFERIOR"))],
}, sys.stdout)
PYTHON
printf '%s' 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jUioAAAAASUVORK5CYII=' |
    base64 --decode > "$work/equipo.png"
printf 'archivo inválido' > "$work/invalida.png"
subir_recepcion() {
    local key=$1
    shift
    curl --silent --show-error -H "$auth" -H "Idempotency-Key: $key" \
        -F "data=@$work/recepcion.json;type=application/json" -F "photos=@$work/equipo.png;type=image/png" \
        "$@" "$api/orders/reception"
}
cp "$work/recepcion.json" "$work/recepcion-valida.json"
sed -i 's/1200.75/9999.99/' "$work/recepcion.json"
[[ $(subir_recepcion 'recepcion-anticipo-invalido' -o "$work/error.json" -w '%{http_code}') == 400 ]]
grep -q 'El anticipo no puede superar el presupuesto estimado' "$work/error.json"
cp "$work/recepcion-valida.json" "$work/recepcion.json"
total_ordenes=$(psql_test -Atc "SELECT count(*) FROM dimension_tech.ordenes")
[[ $(subir_recepcion 'recepcion-foto-invalida' -F "photos=@$work/invalida.png;type=image/png" -o "$work/error.json" -w '%{http_code}') == 415 ]]
[[ $(psql_test -Atc "SELECT count(*) FROM dimension_tech.ordenes") == "$total_ordenes" ]]
[[ $(psql_test -Atc "SELECT count(*) FROM dimension_tech.orden_recepcion_idempotencia WHERE idempotency_key = 'recepcion-foto-invalida'") == 0 ]]
[[ $(find "$work/files/reception" -type f | wc -l) == 0 ]]
completa=$(subir_recepcion 'recepcion-completa-0100' --fail-with-body)
completa_id=$(json_field id <<<"$completa")
reintento=$(subir_recepcion 'recepcion-completa-0100' --fail-with-body)
[[ $(json_field id <<<"$reintento") == "$completa_id" ]]
[[ $(subir_recepcion 'recepcion-completa-0100' -F "photos=@$work/equipo.png;type=image/png" -o "$work/error.json" -w '%{http_code}') == 409 ]]
sed -i 's/1, 2, 3, 6/1, 2, 3, 5/' "$work/recepcion.json"
[[ $(subir_recepcion 'recepcion-completa-0100' -o "$work/error.json" -w '%{http_code}') == 409 ]]
cp "$work/recepcion-valida.json" "$work/recepcion.json"
ficha_recepcion=$(request -H "$auth" "$api/orders/$completa_id/reception")
python3 -c 'import json,sys; i=json.load(sys.stdin)["inspection"]; assert i == {"checks":{"CAMARA_FRONTAL":"FUNCIONA","CARGA":"FALLA"},"estimate":9000.50,"deposit":1200.75,"unlockType":"PATRON"}' <<<"$ficha_recepcion"
[[ $(curl --silent --show-error -o /dev/null -w '%{http_code}' "$api/orders/$completa_id/reception/unlock") == 401 ]]
request -H "$auth" "$api/orders/$completa_id/reception/unlock" |
    python3 -c 'import json,sys; d=json.load(sys.stdin); assert d["type"] == "PATRON" and d["pattern"] == [1,2,3,6]'
[[ $(psql_test -Atc "SELECT count(*) FROM dimension_tech.orden_recepciones WHERE orden_id = '$completa_id' AND desbloqueo_referencia LIKE 'jceks://%'") == 1 ]]

foto_inicial=$(python3 -c 'import json,sys; r=json.load(sys.stdin); assert r["order"]["diagram"]=="NOTEBOOK"; assert len(r["receivedItems"])==1 and r["receivedItems"][0]["description"]=="Cargador"; assert {m["zone"] for m in r["physicalConditions"]}=={"FRENTE","DORSO","IZQUIERDO","DERECHO","SUPERIOR","INFERIOR"}; assert len(r["physicalConditions"])==6 and all(m["y"]==750 for m in r["physicalConditions"]); assert len(r["attachments"])==1 and r["attachments"][0]["initial"]; print(r["attachments"][0]["id"])' <<<"$ficha_recepcion")
curl --fail --silent --show-error -H "$auth" "$api/orders/$completa_id/attachments/$foto_inicial" > "$work/equipo-descargado.png"
cmp "$work/equipo.png" "$work/equipo-descargado.png"
request -H "$auth" --data '{"text":"Nota posterior de prueba."}' "$api/orders/$completa_id/reception/notes" >/dev/null
request -H "$auth" "$api/orders/$completa_id/reception" | python3 -c 'import json,sys; assert json.load(sys.stdin)["order"]["notes"]=="Nota posterior de prueba."'
caja=$(request -H "$auth" "$api/cash/catalog?branchId=$branch")
python3 -c 'import json,sys; assert {"EFECTIVO","TRANSFERENCIA","DEBITO","CREDITO","MERCADO_PAGO_QR"} <= {r["code"] for r in json.load(sys.stdin)["paymentMethods"]}' <<<"$caja"
caja_id=$(python3 -c 'import json,sys; print(json.load(sys.stdin)["boxes"][0]["id"])' <<<"$caja")
pos_id=$(python3 -c 'import json,sys; print(json.load(sys.stdin)["positions"][0]["id"])' <<<"$caja")
sesion_caja=$(request -H "$auth" --data "{\"boxId\":\"$caja_id\",\"posId\":\"$pos_id\",\"initialFund\":0}" "$api/cash/sessions")
[[ $(json_field state <<<"$sesion_caja") == ABIERTA ]]
cajas_config=$(request -H "$auth" --data '{"name":"Caja secundaria"}' "$api/configuration/commerce/branches/$branch/cash/boxes")
secundaria=$(python3 -c 'import json,sys; print(next(r["id"] for r in json.load(sys.stdin)["boxes"] if r["name"]=="Caja secundaria"))' <<<"$cajas_config")
request -H "$auth" --data '{"name":"Puesto secundario"}' "$api/configuration/commerce/branches/$branch/cash/boxes/$secundaria/positions" > /dev/null
rubro=$(request -H "$auth" --data "{\"sucursalId\":\"$branch\",\"nombre\":\"Accesorios de prueba\"}" "$api/inventario/categorias/comerciales")
rubro_id=$(json_field id <<<"$rubro")
request -H "$auth" "$api/inventario/categorias?sucursalId=$branch&tipoItem=PRODUCTO" | grep -q 'Accesorios de prueba'
printf '%s' 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jUioAAAAASUVORK5CYII=' |
    base64 --decode > "$work/producto.png"
datos="{\"sucursalId\":\"$branch\",\"rubroId\":\"$rubro_id\",\"nombre\":\"Producto de prueba\",\"marca\":\"Puxida\",\"modelo\":\"C73\",\"color\":\"Blanco\",\"stockInicial\":5,\"precioVentaArs\":100,\"costoUnitario\":50,\"monedaCosto\":\"ARS\"}"
producto=$(curl --fail-with-body --silent --show-error -H "$auth" \
    -F "datos=$datos;type=application/json" -F "foto=@$work/producto.png;type=image/png" "$api/inventario/productos")
producto_id=$(json_field itemId <<<"$producto")
[[ $(json_field sku <<<"$producto") =~ ^ACC-[0-9]{3,}$ ]]
request -X PUT -H "$auth" --data '{"sku":"MOSTRADOR-1","codigoBarrasFabricante":"7791111222333"}' \
    "$api/inventario/$producto_id/codigos?sucursalId=$branch" >/dev/null
[[ $(json_field itemId <<<"$(request -H "$auth" "$api/inventario/escanear?sucursalId=$branch&codigo=7791111222333")") == "$producto_id" ]]
request -H "$auth" "$api/sales/invoice-availability?branchId=$branch" | grep -q '"enabled":false'

efectivo=$(python3 -c 'import json,sys; print(next(r["id"] for r in json.load(sys.stdin)["paymentMethods"] if r["code"]=="EFECTIVO"))' <<<"$caja")
deposito=$(json_field depositoId <<<"$producto")
sesion_id=$(json_field id <<<"$sesion_caja")
# El vendedor debe ser empleado vigente. El administrador inicial puede operar la caja,
# pero su cuenta de arranque no trae un legajo.
admin_id=$(json_field administratorId <<<"$setup")
psql_test --set=admin_id="$admin_id" <<'SQL'
WITH vendedor AS (
    INSERT INTO dimension_tech.empleados (persona_id, legajo, fecha_ingreso, estado_laboral, tipo_contratacion, creado_en)
    SELECT persona_id, 'VENTAS-CI', current_date, 'ACTIVO', 'EMPLEADO', now()
      FROM dimension_tech.usuarios WHERE id = :'admin_id'::uuid
    RETURNING id
)
UPDATE dimension_tech.usuarios SET empleado_id = vendedor.id FROM vendedor WHERE usuarios.id = :'admin_id'::uuid;
SQL
psql_test -c "INSERT INTO dimension_tech.inventario_salon_saldos (producto_id, deposito_id, cantidad)
    VALUES ('$producto_id', '$deposito', 5)
    ON CONFLICT (producto_id, deposito_id) DO UPDATE SET cantidad = EXCLUDED.cantidad"
detalle_venta="{\"cashSessionId\":\"$sesion_id\",\"warehouseId\":\"$deposito\",\"paymentMethodId\":\"$efectivo\",\"idempotencyKey\":\"venta-arranque-0101\",\"lines\":[{\"productId\":\"$producto_id\",\"quantity\":1}],\"payments\":[{\"paymentMethodId\":\"$efectivo\",\"amount\":100}]}"
[[ $(curl --silent --show-error -o "$work/venta-efectivo.json" -w '%{http_code}' -H "$auth" \
    -H 'Content-Type: application/json' --data "$detalle_venta" "$api/sales") == 200 ]] || { cat "$work/venta-efectivo.json" >&2; exit 1; }
venta=$(cat "$work/venta-efectivo.json")
venta_id=$(json_field id <<<"$venta")
[[ $(psql_test -Atc "SELECT count(*) FROM dimension_tech.inventario_existencias e
    JOIN dimension_tech.inventario_salon_saldos s USING (producto_id, deposito_id)
    JOIN dimension_tech.inventario_ubicaciones u USING (producto_id, deposito_id)
    JOIN dimension_tech.inventario_ubicacion_existencias l ON l.ubicacion_id = u.id
    WHERE e.producto_id = '$producto_id' AND e.deposito_id = '$deposito'
      AND u.zona = 'ALMACENAMIENTO' AND u.estado = 'ACTIVA'
      AND e.cantidad_disponible = 4 AND l.cantidad_disponible = 4 AND s.cantidad = 4") == 1 ]]
[[ $(curl --silent --show-error -o "$work/arca-apagado.json" -w '%{http_code}' -H "$auth" -H 'Content-Type: application/json' \
    --data '{"type":"C","documentType":"99","documentNumber":"0","receiverVatCondition":5}' "$api/sales/$venta_id/invoice") == 409 ]]
grep -q 'ARCA aún no está habilitado' "$work/arca-apagado.json"

repetida=$(request -H "$auth" --data "$detalle_venta" "$api/sales")
[[ $(json_field id <<<"$repetida") == "$venta_id" ]]
segunda=$(request -H "$auth" --data "${detalle_venta/venta-arranque-0101/segunda-venta-arranque-0101}" "$api/sales")
segunda_id=$(json_field id <<<"$segunda")
[[ "$venta_id" != "$segunda_id" ]]
[[ $(psql_test -Atc "SELECT count(*) FROM dimension_tech.ventas v JOIN dimension_tech.clientes c ON c.id=v.cliente_id WHERE c.codigo_cliente='SISTEMA-CF' AND v.id IN ('$venta_id','$segunda_id')") == 2 ]]
request -H "$auth" "$api/sales/$venta_id/ticket" | python3 -c 'import json,sys; t=json.load(sys.stdin); assert t["header"]["customer"]=="Consumidor Final" and t["header"]["confirmedAt"] and t["header"]["total"]==100; assert len(t["lines"])==1 and t["lines"][0]["quantity"]==1 and t["lines"][0]["description"]=="Producto de prueba Puxida C73 Blanco"; assert t["payments"]==[{"name":"Efectivo","amount":100}] and t["fiscal"] is None'
request -H "$auth" "$api/sales/today?branchId=$branch" | python3 -c 'import json,sys; assert {sys.argv[1],sys.argv[2]} <= {r["id"] for r in json.load(sys.stdin)["sales"]}' "$venta_id" "$segunda_id"
venta_numero=$(json_field number <<<"$venta")
[[ "$venta_numero" =~ ^V-[A-Z0-9]{8}$ ]]
[[ $(json_field id <<<"$(request -H "$auth" "$api/sales/by-number?branchId=$branch&number=$venta_numero")") == "$venta_id" ]]
[[ $(json_field number <<<"$sesion_caja") =~ ^CAJ-[0-9]+$ ]]
debito=$(python3 -c 'import json,sys; print(next(row["id"] for row in json.load(sys.stdin)["paymentMethods"] if row["code"]=="DEBITO"))' <<<"$caja")
cobrar() {
    local clave=$1 pagos=$2
    local datos
    datos="{\"cashSessionId\":\"$sesion_id\",\"warehouseId\":\"$deposito\",\"idempotencyKey\":\"$clave\",\"lines\":[{\"productId\":\"$producto_id\",\"quantity\":1}],\"payments\":$pagos}"
    [[ $(curl --silent --show-error -o "$work/venta.json" -w '%{http_code}' -H "$auth" \
        -H 'Content-Type: application/json' --data "$datos" "$api/sales") == 200 ]] || { cat "$work/venta.json" >&2; return 1; }
    cat "$work/venta.json"
}
debito_venta=$(cobrar 'venta-debito-0102' "[{\"paymentMethodId\":\"$debito\",\"amount\":100}]")
mixta_venta=$(cobrar 'venta-mixta-0102' "[{\"paymentMethodId\":\"$efectivo\",\"amount\":40},{\"paymentMethodId\":\"$debito\",\"amount\":60}]")
for resultado in "$debito_venta" "$mixta_venta"; do
    [[ $(json_field number <<<"$resultado") =~ ^V-[A-Z0-9]{8}$ ]]
done
mixta_id=$(json_field id <<<"$mixta_venta")
request -H "$auth" "$api/sales/$mixta_id/ticket" | python3 -c 'import json,sys; t=json.load(sys.stdin); assert {p["amount"] for p in t["payments"]}=={40,60}; assert sum(p["amount"] for p in t["payments"])==100'
sin_stock=${detalle_venta/venta-arranque-0101/venta-sin-stock-0102}
sin_stock=${sin_stock/quantity\":1/quantity\":9}
[[ $(curl --silent --show-error -o "$work/sin-stock.json" -w '%{http_code}' -H "$auth" -H 'Content-Type: application/json' \
    --data "$sin_stock" "$api/sales") == 409 ]]
grep -q 'Stock disponible insuficiente' "$work/sin-stock.json"
[[ $(curl --silent --show-error -o "$work/arqueo-incompleto.json" -w '%{http_code}' -H "$auth" \
    -H 'Content-Type: application/json' --data '{"countedCash":240}' "$api/cash/sessions/$sesion_id/close") == 400 ]]
grep -q 'Falta declarar el recuento del medio de pago Tarjeta de débito' "$work/arqueo-incompleto.json"
# La última unidad se cobra por QR verificado, sin credenciales Point ni webhook.
pago_qr=$(python3 -c '
import json,sys
catalog = json.load(sys.stdin)
method = next(m["id"] for m in catalog["paymentMethods"] if m["code"] == "MERCADO_PAGO_QR")
account = next(a["accountId"] for a in catalog["qrAccounts"] if a["paymentMethodId"] == method and a["currency"] == "ARS")
print(json.dumps([{"paymentMethodId": method, "amount": 100, "qr": {"verified": True, "accountId": account, "reference": "MP-TEST-QR"}}]))
' <<<"$caja")
venta_qr=$(cobrar 'venta-qr-verificada' "$pago_qr")
[[ $(json_field state <<<"$venta_qr") == CONFIRMADA ]]
qr_id=$(json_field id <<<"$venta_qr")
request -H "$auth" "$api/sales/$qr_id/ticket" | python3 -c 'import json,sys; assert json.load(sys.stdin)["payments"] == [{"name":"Mercado Pago / QR","amount":100}]'
[[ $(psql_test -Atc "SELECT count(*) FROM dimension_tech.tesoreria_movimientos WHERE referencia_externa = 'MP-TEST-QR'") == 1 ]]

curl --fail --silent --show-error -H "$auth" \
    "$api/inventario/$producto_id/foto?sucursalId=$branch" > "$work/foto-descargada.png"
cmp "$work/producto.png" "$work/foto-descargada.png"
proveedor=$(request -H "$auth" --data '{"name":"Proveedor de prueba comercial","email":"ventas@example.invalid","address":"Caseros 123"}' "$api/suppliers")
[[ $(json_field code <<<"$proveedor") == PROV-* ]]
proveedor_id=$(json_field id <<<"$proveedor")
[[ $(psql_test -Atc "SELECT email FROM dimension_tech.proveedor_contactos WHERE proveedor_id = '$proveedor_id' AND es_principal") == ventas@example.invalid ]]
psql_test --set=admin_id="$admin_id" <<'SQL'
WITH nuevo AS (
    INSERT INTO dimension_tech.puestos (area_id, nombre, activo)
    SELECT id, 'Recepción de prueba 0097', true FROM dimension_tech.areas WHERE nombre = 'Administración'
    RETURNING id
)
INSERT INTO dimension_tech.puesto_roles (puesto_id, rol_id, activo, asignado_por)
SELECT n.id, r.id, true, :'admin_id'::uuid FROM nuevo n CROSS JOIN dimension_tech.roles r WHERE r.codigo = 'RECEPCION';
SQL
puesto=$(psql_test -Atc "SELECT id FROM dimension_tech.puestos WHERE nombre = 'Recepción de prueba 0097'")
empleado=$(request -H "$auth" --data "{\"sucursalId\":\"$branch\",\"puestoId\":\"$puesto\",\"nombres\":\"Luz\",\"apellidos\":\"Prueba\",\"dni\":\"86429751\",\"requiereAcceso\":false,\"fichaBase\":{}}" "$api/employees")
empleado_id=$(json_field employeeId <<<"$empleado")
ficha=$(request -H "$auth" "$api/rrhh/empleados/$empleado_id")
[[ $(json_field requiereAcceso <<<"$ficha") == False ]]
ficha=$(request -X PUT -H "$auth" --data '{"nombres":"Luz","apellidos":"Prueba","dni":"86429751","email":"luz@example.invalid","fechaIngreso":"2026-01-01","requiereAcceso":true}' "$api/rrhh/empleados/$empleado_id")
[[ $(json_field requiereAcceso <<<"$ficha") == True ]]
request -X PUT -H "$auth" --data '{"numeroLegajo":"CASEROS-0097","fechaIngreso":"2026-01-01","estadoLaboral":"ACTIVO"}' \
    "$api/rrhh/empleados/$empleado_id/legajo" >/dev/null
cuenta_alternativa=$(psql_test -qAtc "
    INSERT INTO dimension_tech.tesoreria_cuentas (sucursal_id, codigo, nombre, tipo, moneda, activa)
    VALUES ('$branch', 'BANCO-ALTERNATIVO-CI', 'Banco alternativo', 'banco', 'ARS', true)
    RETURNING id")
request -X PUT -H "$auth" --data "{\"accountId\":\"$cuenta_alternativa\"}" \
    "$api/configuration/commerce/branches/$branch/payment-routing/$debito" >/dev/null
stop_backend
psql_test --set=admin_id="$admin_id" --set=producto_id="$producto_id" --set=branch="$branch" <<'SQL'
DELETE FROM dimension_deploy.schema_migrations WHERE left(filename, 4) >= '0103';
UPDATE dimension_tech.productos SET sku = 'PROD-00112233445566778899AABBCCDDEEFF' WHERE id = :'producto_id'::uuid;
INSERT INTO dimension_tech.inventario_salon_saldos (producto_id, deposito_id, cantidad)
SELECT producto_id, deposito_id, 1 FROM dimension_tech.inventario_existencias WHERE producto_id = :'producto_id'::uuid
ON CONFLICT (producto_id, deposito_id) DO UPDATE SET cantidad = EXCLUDED.cantidad;
DELETE FROM dimension_tech.medios_pago_cuentas WHERE sucursal_id = :'branch'::uuid
    AND medio_pago_id IN (SELECT id FROM dimension_tech.medios_pago WHERE codigo = 'CREDITO');
UPDATE dimension_tech.tesoreria_cuentas SET activa = false
 WHERE sucursal_id = :'branch'::uuid AND (codigo LIKE 'BANCO-PRINCIPAL-%' OR codigo LIKE 'CAJA-PRINCIPAL-%');
UPDATE dimension_tech.puestos_pos SET activo = false WHERE codigo = 'PRINCIPAL';
UPDATE dimension_tech.cajas SET estado = 'INACTIVA' WHERE codigo LIKE 'PRINCIPAL-%';
DROP TABLE IF EXISTS dimension_tech.puesto_permisos;
INSERT INTO dimension_tech.puesto_roles (puesto_id, rol_id, activo, asignado_por)
SELECT p.id, r.id, true, :'admin_id'::uuid
  FROM dimension_tech.puestos p CROSS JOIN dimension_tech.roles r
 WHERE p.nombre = 'Administración y supervisión' AND r.codigo = 'RECEPCION';
DELETE FROM dimension_tech.rol_permisos WHERE alcance = 'PUESTO_SUPERVISION';
SQL
start_backend
[[ $(psql_test -Atc "SELECT sku FROM dimension_tech.productos WHERE id = '$producto_id'") =~ ^ACC-[0-9]{3,}$ ]]
[[ $(json_field itemId <<<"$(request -H "$auth" "$api/inventario/escanear?sucursalId=$branch&codigo=PROD-00112233445566778899AABBCCDDEEFF")") == "$producto_id" ]]
[[ $(psql_test -Atc "SELECT count(*) FROM dimension_tech.medios_pago_cuentas WHERE sucursal_id = '$branch' AND activo") == 4 ]]
[[ $(psql_test -Atc "SELECT cuenta_tesoreria_id FROM dimension_tech.medios_pago_cuentas WHERE sucursal_id = '$branch' AND medio_pago_id = '$debito' AND activo") == "$cuenta_alternativa" ]]
[[ $(psql_test -Atc "SELECT count(*) FROM dimension_tech.tesoreria_cuentas WHERE sucursal_id = '$branch' AND activa AND (codigo LIKE 'BANCO-PRINCIPAL-%' OR codigo LIKE 'CAJA-PRINCIPAL-%')") == 2 ]]
[[ $(psql_test -Atc "SELECT upper(estado) FROM dimension_tech.cajas WHERE id = '$caja_id'") == ACTIVA ]]
[[ $(psql_test -Atc "SELECT activo FROM dimension_tech.puestos_pos WHERE id = '$pos_id'") == t ]]
curl --fail --silent --show-error -H "$auth" "$api/inventario/$producto_id/foto?sucursalId=$branch" > "$work/foto-reinicio.png"
cmp "$work/producto.png" "$work/foto-reinicio.png"
[[ $(psql_test -Atc "SELECT cantidad = 1 FROM dimension_tech.inventario_salon_saldos WHERE producto_id = '$producto_id'") == t ]]
[[ $(psql_test -Atc "SELECT numero_legajo FROM dimension_tech.rrhh_legajos WHERE empleado_id = '$empleado_id'") == CASEROS-0097 ]]
[[ $(psql_test -Atc "SELECT to_regclass('dimension_tech.puesto_permisos') IS NULL") == t ]]
[[ $(psql_test -Atc "
    SELECT count(*) FROM dimension_tech.rol_permisos rp
      JOIN dimension_tech.roles r ON r.id = rp.rol_id
      JOIN dimension_tech.permisos p ON p.id = rp.permiso_id
     WHERE r.codigo = 'RECEPCION' AND rp.alcance = 'PUESTO_SUPERVISION'
       AND p.codigo IN ('configuracion.administrar', 'configuracion.prueba_caseros')") -eq 2 ]]
login=$(request --data '{"email":"arranque@example.invalid","password":"ClaveSintetica2026"}' "$api/auth/login")
token=$(json_field accessToken <<<"$login")
me=$(request -H "Authorization: Bearer $token" "$api/auth/me")
for respuesta in "$login" "$me"; do
    python3 -c 'import json, sys; assert {"configuracion.administrar", "configuracion.prueba_caseros"} <= set(json.load(sys.stdin)["permissions"])' <<<"$respuesta"
done
# Prueba carga real de archivos sintéticos y simula la validación externa de ARCA sin tráfico fiscal.
arca="$api/admin/integrations/arca"
mp="$api/admin/integrations/mercado-pago"
fiscal='{"cuitEmisor":"20111111112","razonSocial":"Caseros de prueba","condicionIva":"Monotributo","puntoVenta":3,"domicilioFiscal":"Av. de Prueba 12","ambiente":"PRODUCCION"}'
request -X PUT -H "$auth" --data "$fiscal" "$arca/configuration" | grep -q '"ambiente":"PRODUCCION"'
openssl req -x509 -newkey rsa:2048 -nodes -days 2 -subj '/CN=Prueba Fiscal/serialNumber=CUIT 20111111112' \
    -keyout "$work/arca-sintetica.key" -out "$work/arca-sintetico.crt" >/dev/null 2>&1
curl --fail-with-body --silent --show-error -H "$auth" \
    -F "certificate=@$work/arca-sintetico.crt" -F "privateKey=@$work/arca-sintetica.key" "$arca/credentials" >/dev/null
[[ $(stat -c '%a' "$work/files/secrets/integraciones.jceks") == 600 ]]
request -H "$auth" "$arca/configuration" | python3 -c 'import json,sys; raw=sys.stdin.read(); assert "jceks://" not in raw and "PRIVATE KEY" not in raw; assert json.loads(raw)["renovacionPendiente"]'
request -X PUT -H "$auth" --data '{"accessToken":"TEST-acceso-sintetico-104","publicKey":"TEST-publica-sintetica-104"}' "$mp/credentials" >/dev/null
request -H "$auth" "$mp" | python3 -c 'import json,sys; assert json.load(sys.stdin)==dict(credentialsStored=True,verified=False,enabled=False,environment="sandbox")'
psql_test --set=branch="$branch" <<'SQL'
UPDATE dimension_tech.organizaciones SET cuit = '20111111112'
 WHERE id = (SELECT organizacion_id FROM dimension_tech.sucursales WHERE id = :'branch'::uuid);
UPDATE dimension_tech.arca_instalacion_configuracion
   SET certificado_secret_ref = certificado_pendiente_secret_ref,
       clave_privada_secret_ref = clave_privada_pendiente_secret_ref,
       certificado_pendiente_secret_ref = NULL, clave_privada_pendiente_secret_ref = NULL,
       certificado_valido_hasta = now() + interval '1 day', certificado_cuit = '20111111112',
       certificado_verificado = true, clave_verificada = true,
       wsaa_verificado = true, wsfev1_verificado = true, estado = 'VERIFICADA'
 WHERE id = 1;
SQL
request -X POST -H "$auth" "$arca/issuance/enable" >/dev/null
request -H "$auth" "$api/sales/invoice-availability?branchId=$branch" | python3 -c 'import json,sys; assert json.load(sys.stdin)==dict(enabled=True,environment="PRODUCCION")'
request -X POST -H "$auth" "$arca/issuance/disable" >/dev/null
request -H "$auth" "$api/sales/invoice-availability?branchId=$branch" | grep -q '"enabled":false'

printf 'Arranque, reparación, integraciones, Recepción, Caja, Ventas, Inventario, RRHH y login verificados sobre PostgreSQL.\n'
