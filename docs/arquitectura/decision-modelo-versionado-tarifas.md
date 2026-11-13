# Auditoría de tarifas y decisión de modelado

Estado: análisis de la estructura SQL existente en la rama audit/integridad-relacional. Esta decisión reemplaza la propuesta inicial de crear tablas paralelas tarifas_mano_obra y tarifas_mano_obra_versiones.

## Conclusión de la inspección

El borrador actual ya contiene:
- tarifas: catálogo de modalidades con codigo, nombre, moneda, formula_tipo, formula_config, fechas de vigencia, indicador predeterminado y usuario creador.
- tarifas_detalles: importes/reglas por trabajo, equipo, marca y modelo.
- presupuesto_versiones.tarifa_id: referencia a tarifas.
- presupuesto_detalles.tarifa_id: referencia también a tarifas.
- Un índice UNIQUE sobre tarifas.codigo.

El índice UNIQUE sobre tarifas.codigo impide registrar varias versiones históricas de una misma modalidad. Además, las fechas de vigencia aparecen tanto en tarifas como en tarifas_detalles y son DATE, lo que no distingue dos cambios dentro del mismo día. La referencia desde cada detalle del presupuesto a la tarifa general no identifica inequívocamente el renglón tarifario concreto que produjo su precio.

Por eso, la propuesta inicial de agregar un segundo catálogo de tarifas sería duplicada y no debe implementarse.

## Decisión de modelo recomendada

Separar el catálogo estable de modalidades de sus versiones históricas y de los renglones de mano de obra:

### 1. tarifas — catálogo estable
Mantener una fila por modalidad:
- id UUID PK
- codigo UNIQUE: PARTICULAR, TALLER_LOCAL, COMISION, GREMIO
- nombre, descripcion, activa
- creada_en, actualizada_en

El código identifica la modalidad, no un importe ni una versión.

### 2. tarifas_versiones — vigencias
Nueva tabla:
- id UUID PK
- tarifa_id UUID FK → tarifas.id
- moneda CHAR(3) NOT NULL
- formula_tipo y formula_config solo si se necesitan reglas de cálculo reales; para las tarifas de mano de obra cargadas como importes directos, usar configuración explícita y no inventar porcentajes.
- vigente_desde TIMESTAMPTZ NOT NULL
- vigente_hasta TIMESTAMPTZ NULL
- creada_por UUID FK → usuarios.id
- creada_en TIMESTAMPTZ NOT NULL
- motivo TEXT NULL
- CHECK de rango: vigente_hasta IS NULL OR vigente_hasta > vigente_desde
- impedir superposición temporal para una misma modalidad mediante EXCLUDE con btree_gist o una transacción que bloquee la fila de tarifa y valide el rango.

### 3. tarifas_detalles — renglones de una versión
Mantener la tabla, pero hacer que cada renglón pertenezca a tarifas_versiones mediante tarifa_version_id, no al catálogo estable. Cada renglón identifica código de trabajo, descripción, ámbito de equipo/modelo y el importe/porcentaje/mínimo/máximo aplicable. Eliminar fechas de vigencia duplicadas en los detalles: la vigencia la define la versión padre.

Para los valores que el usuario indicó como importes diarios de referencia, el importe se carga directamente desde la planilla. No convertirlos a porcentajes ni aplicar fórmulas implícitas. Si la planilla distingue valores por reparación/modelo, cada fila se conserva como un detalle distinto.

### 4. Presupuestos — snapshot inmutable
- presupuesto_versiones debe guardar tarifa_version_id FK a la versión exacta usada, además de modalidad/moneda snapshot si se necesita imprimir el presupuesto sin depender de nombres editables.
- presupuesto_detalles debe guardar el identificador del renglón tarifario aplicado (tarifa_detalle_id) cuando el renglón proviene de una tarifa, junto con descripcion_snapshot, cantidad, precio_unitario y subtotal ya existentes.
- Eliminar referencias ambiguas o redundantes tarifa_id de presupuesto_versiones/presupuesto_detalles cuando la migración y el código las reemplacen.
- El precio unitario y subtotal del presupuesto son snapshots monetarios; nunca se recalculan al editar una tarifa.
- Si se crea otra versión del presupuesto, toma la versión tarifaria vigente en ese momento y mantiene intacta la versión anterior.

## Reglas operativas

1. El administrador puede crear una nueva versión de cualquiera de las cuatro modalidades en cualquier momento.
2. La nueva versión puede entrar en vigor inmediatamente o en una fecha/hora futura.
3. La fecha de aplicación se interpreta con zona horaria del negocio (Argentina); la base almacena instantes TIMESTAMPTZ.
4. No se modifica ni elimina una versión ya usada por un presupuesto; se crea una nueva.
5. El valor vigente se resuelve por modalidad + instante de emisión del presupuesto.
6. Si no existe una tarifa vigente o falta un renglón de trabajo, el presupuesto debe advertirlo y no inventar ni asumir un importe.
7. Toda modificación registra usuario, fecha/hora, motivo y valores anteriores/nuevos en auditoría.
8. Solo roles administrativos autorizados pueden publicar tarifas.

## Migración y compatibilidad

Antes de reemplazar las columnas:
1. Revisar si existen datos persistidos fuera del borrador. El esquema actual todavía es de desarrollo y el CI usa una base desechable; si no hay datos productivos, corregir directamente las migraciones draft.
2. Crear catálogo de cuatro modalidades sin inventar importes.
3. Crear tarifas_versiones y asociar los registros actuales a una versión inicial.
4. Mover tarifas_detalles a tarifa_version_id.
5. Actualizar FK de presupuesto_versiones y presupuesto_detalles.
6. Sustituir índice UNIQUE tarifas.codigo por UNIQUE del catálogo estable (que seguirá siendo único) y revisar constraints/índices de vigencia.
7. No cargar valores reales hasta recuperar la planilla original y verificar moneda, columnas y correspondencia de los trabajos.

## Pruebas obligatorias

- Las cuatro modalidades tienen código único.
- Una modalidad admite múltiples versiones históricas.
- No se admiten versiones superpuestas.
- Se admite programar una versión futura.
- Una versión no puede tener dos detalles duplicados para la misma combinación de código de trabajo/equipo/marca/modelo.
- Un presupuesto captura la versión tarifaria y el detalle exacto usado.
- Cambiar una tarifa no altera presupuestos ya emitidos ni autorizaciones existentes.
- Un presupuesto nuevo utiliza la versión vigente al emitirse.
- Si falta el valor de un trabajo, el sistema no lo completa automáticamente.
- Usuario sin permiso no puede crear ni publicar versiones.
- Se conserva auditoría de cada cambio.
