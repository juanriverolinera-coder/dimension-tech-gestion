# Auditoría de tarifas y decisión de modelado

Estado: migraciones, catálogo versionado, endpoints administrativos, selección de versión vigente y snapshots de presupuesto implementados en la rama de trabajo. La CI del bloque debe confirmarse antes de cerrarlo. No se cargan importes comerciales reales porque la planilla original no está disponible en la Biblioteca ni en el repositorio.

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

## Alcance ya implementado en backend

- Inicialización idempotente de las cuatro modalidades; Taller/Local queda como predeterminada.
- Administradores publican nuevas versiones; se registran usuario, fecha/hora, motivo y snapshots de valores anteriores/nuevos.
- Las versiones admiten vigencia inmediata o futura; la versión anterior se cierra automáticamente y no se admiten superposiciones ni retroactividad.
- Los renglones directos admiten alcance genérico o específico por tipo de equipo, marca y modelo.
- El presupuesto puede solicitar una modalidad; el backend selecciona la versión vigente, comprueba la aplicabilidad del renglón y guarda snapshots inmutables.
- Las fórmulas porcentuales y controladas quedan rechazadas hasta completar sus bases de cálculo.

## Límites pendientes antes de darlo por cerrado

1. Obtener resultado verde de CI para la migración, pruebas SQL, contratos REST y pruebas PostgreSQL.
2. Recuperar la planilla original para importar los valores exactos de Particular, Taller/Local, Comisión y Gremio, moneda y correspondencia de trabajos.
3. Confirmar la base y el redondeo de la fórmula de cambio de módulo (precio módulo × 2) + 10% y las condiciones variables de FRP; no activar cálculos automáticos por suposición.
4. Confirmar si existen datos persistidos fuera del repositorio draft antes de aplicar migraciones en cualquier entorno con datos.

## Reglas de negocio

- Las modalidades son Particular, Taller/Local, Comisión y Gremio.
- Los valores son importes de referencia directos cuando así los define la planilla; no se convierten en porcentajes por suposición.
- Las modificaciones generan nuevas versiones; nunca reescriben presupuestos históricos.
- Si falta una tarifa o un renglón, no se inventa un importe.
- La fecha/hora de aplicación se interpreta en la zona horaria del negocio, Argentina.
- Los cambios deben registrar usuario, fecha/hora, motivo y valores anteriores/nuevos en auditoría.
