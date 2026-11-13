# Tarifas de mano de obra — reglas de vigencia e historial

Estado: especificación funcional para incorporar al modelo relacional. Los importes concretos se importarán desde la planilla vigente del taller; este documento no fija ni inventa valores.

## 1. Alcance

El sistema administrará cuatro modalidades de cobro: Particular, Taller/Local, Comisión y Gremio. Los importes de la planilla representan valores diarios de referencia y pueden modificarse durante la operatoria. No son constantes del sistema ni porcentajes calculados automáticamente.

Los repuestos, accesorios, insumos y otros cargos se presupuestan por separado de la mano de obra.

## 2. Reglas de vigencia

1. Cada modalidad tiene su propio importe vigente.
2. Una modificación crea una nueva versión de tarifa; nunca sobrescribe ni elimina la versión anterior.
3. Cada versión registra importe, moneda, fecha y hora desde la que rige, usuario que la registró y motivo opcional.
4. La versión anterior se cierra al comenzar la nueva, evitando períodos superpuestos para una misma modalidad.
5. Se permite programar una tarifa futura. No se permite retrotraer una vigencia si eso altera presupuestos ya emitidos.
6. Los importes se almacenan como NUMERIC(18,2), nunca FLOAT.
7. La administración muestra valor vigente, fecha de actualización y autor del cambio.

## 3. Aplicación a presupuestos

1. Al crear un presupuesto, se selecciona una de las cuatro modalidades; Taller/Local será la opción predeterminada.
2. El sistema toma la tarifa vigente al emitir la versión del presupuesto.
3. El presupuesto guarda una copia inmutable del importe aplicado, modalidad, moneda e identificador de versión de tarifa.
4. Cambiar la tarifa diaria no modifica presupuestos existentes, autorizados ni pendientes.
5. Para actualizar un presupuesto se crea una nueva versión; se conserva la anterior y sus autorizaciones.
6. La mano de obra se muestra separada de repuestos y otros conceptos.
7. No se recalculan retrospectivamente presupuestos, órdenes cerradas, ventas ni comprobantes fiscales.

## 4. Modelo de datos propuesto

### tarifas_mano_obra
- id UUID PK
- codigo UNIQUE: PARTICULAR, TALLER_LOCAL, COMISION, GREMIO
- nombre
- activa
- created_at, updated_at

### tarifas_mano_obra_versiones
- id UUID PK
- tarifa_mano_obra_id UUID FK → tarifas_mano_obra.id
- importe NUMERIC(18,2) NOT NULL CHECK (importe >= 0)
- moneda CHAR(3) NOT NULL
- vigente_desde TIMESTAMPTZ NOT NULL
- vigente_hasta TIMESTAMPTZ NULL
- registrado_por_usuario_id UUID FK → usuarios.id
- motivo TEXT NULL
- created_at TIMESTAMPTZ NOT NULL
- Restricción: vigente_hasta IS NULL OR vigente_hasta > vigente_desde
- Impedir vigencias solapadas por tarifa mediante rango temporal y btree_gist, o transacción con bloqueo y validación de intervalos.

### Snapshot en presupuesto_versiones
Agregar, si aún no existe equivalente:
- tarifa_mano_obra_version_id UUID FK → tarifas_mano_obra_versiones.id
- modalidad_tarifa_snapshot TEXT NOT NULL
- importe_mano_obra_snapshot NUMERIC(18,2) NOT NULL
- moneda_mano_obra_snapshot CHAR(3) NOT NULL

Si el presupuesto permite varios trabajos con tarifas distintas, mover el snapshot a presupuesto_detalles para cada renglón de mano de obra. No duplicar el snapshot en ambos niveles: la cardinalidad definitiva depende de la estructura actual del detalle.

## 5. Seguridad y auditoría

- Solo roles autorizados de administración pueden crear o modificar tarifas.
- Toda modificación genera auditoría con valor anterior, valor nuevo, usuario, fecha/hora y motivo.
- No permitir borrar versiones utilizadas por presupuestos.
- Una modificación no altera datos históricos ni autorizaciones previas.

## 6. Validaciones pendientes

- Importar los importes exactos desde la planilla original y confirmar su moneda.
- Confirmar si la planilla contiene una sola fila vigente o también historial.
- Verificar la estructura real de presupuesto_versiones y presupuesto_detalles antes de elegir el nivel del snapshot.
- Agregar pruebas automatizadas para cambio de tarifa, tarifa futura, solapamiento, presupuesto histórico inalterable y permisos.

## 7. Casos de prueba mínimos

1. Crear las cuatro tarifas iniciales desde la planilla.
2. Emitir un presupuesto con Taller/Local y comprobar el snapshot.
3. Cambiar el importe; el presupuesto emitido debe conservar el importe anterior.
4. Emitir un presupuesto nuevo; debe tomar el nuevo importe.
5. Programar una tarifa futura; antes de la fecha se usa la actual y desde la fecha se usa la nueva.
6. Intentar crear dos versiones solapadas de una modalidad; la operación debe rechazarse.
7. Un usuario sin permiso intenta cambiar una tarifa; la operación debe rechazarse y auditarse.
