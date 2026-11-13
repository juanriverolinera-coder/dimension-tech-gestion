# Auditoría de tarifas y decisión de modelado

Estado: diseño implementado en la migración `0003_tariff_versioning.sql`; se incorporaron pruebas estructurales y fixtures funcionales SQL; su ejecución CI todavía debe confirmarse. No se cargan importes comerciales reales porque la planilla original no está disponible en este tramo.

## Modelo aplicado

- `tarifas`: catálogo estable de modalidades; mantiene `codigo` único.
- `tarifas_versiones`: conserva moneda, fórmula/configuración, vigencia temporal, autor, fecha y motivo.
- `tarifas_detalles`: cada renglón pertenece a una versión mediante `tarifa_version_id`; ya no duplica fechas de vigencia.
- `presupuesto_versiones`: referencia la versión tarifaria exacta mediante `tarifa_version_id`.
- `presupuesto_detalles`: referencia el renglón aplicado mediante `tarifa_detalle_id`; descripción, precio, subtotal y snapshot continúan siendo los valores históricos.

La migración conserva registros tarifarios existentes si los hubiera, interpreta las fechas DATE anteriores a medianoche de Argentina y no inventa precios. El catálogo ya no almacena moneda/fórmula/vigencia, que son atributos de cada versión.

## Integridad implementada

- Restricción de exclusión GiST para impedir vigencias superpuestas por modalidad.
- Rango semiabierto `[desde, hasta)`, que permite que una versión comience exactamente cuando termina la anterior.
- Vigencia futura permitida.
- Unicidad de renglones por versión, código de trabajo y ámbito (tipo de equipo, marca y modelo).
- Claves foráneas desde presupuesto a versión y desde detalle de presupuesto al renglón exacto.
- CI aplica las migraciones en PostgreSQL 16 desde base vacía y ejecuta comprobaciones estructurales.

## Límites pendientes antes de darlo por cerrado

1. Obtener resultado verde de CI; no se declara validado hasta que GitHub Actions confirme la ejecución.
2. Confirmar CI verde para los fixtures ya incorporados: no-superposición, transición exacta entre versiones y rechazo de renglones duplicados. Ampliar luego a snapshots de presupuestos.
3. Confirmar si existen datos persistidos fuera del repositorio draft antes de aplicar la migración en cualquier entorno con datos.
4. Recuperar la planilla original para cargar las cuatro modalidades y sus importes exactos, moneda y correspondencia de trabajos.
5. Implementar en el backend la selección transaccional de la versión vigente y la inmutabilidad de presupuestos autorizados; las FK por sí solas no garantizan esas reglas.
6. Completar permisos administrativos y auditoría de publicación/cambio de tarifas.

## Reglas de negocio

- Las modalidades son Particular, Taller/Local, Comisión y Gremio.
- Los valores son importes de referencia directos cuando así los define la planilla; no se convierten en porcentajes por suposición.
- Las modificaciones generan nuevas versiones; nunca reescriben presupuestos históricos.
- Si falta una tarifa o un renglón, no se inventa un importe.
- La fecha/hora de aplicación se interpreta en la zona horaria del negocio, Argentina.
- Los cambios deben registrar usuario, fecha/hora, motivo y valores anteriores/nuevos en auditoría.
