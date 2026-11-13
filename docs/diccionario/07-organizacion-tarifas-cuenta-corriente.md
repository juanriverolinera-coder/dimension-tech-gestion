# Diccionario de datos — Organización, sucursales, tarifas y cuenta corriente

Estado: complemento de entidades maestras compartidas. UUID PK; timestamps UTC; dinero NUMERIC(18,2).

## 1. `sucursales`
Unidad operativa de una organización. Aunque la primera operación sea una sola sucursal, el modelo permite expansión.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| organizacion_id | UUID | No | FK organizaciones |
| codigo | VARCHAR(24) | No | Único por organización |
| nombre | VARCHAR(100) | No |  |
| tipo | VARCHAR(20) | No | taller, local, deposito, corporativa, otra |
| direccion_linea | VARCHAR(180) | Sí |  |
| localidad | VARCHAR(100) | Sí |  |
| provincia | VARCHAR(100) | Sí |  |
| codigo_postal | VARCHAR(16) | Sí |  |
| pais | CHAR(2) | No | ISO 3166-1 |
| telefono | VARCHAR(32) | Sí |  |
| email | VARCHAR(254) | Sí |  |
| zona_horaria | VARCHAR(64) | No | IANA, inicialmente America/Argentina/Buenos_Aires |
| estado | VARCHAR(16) | No | activa, suspendida, inactiva |
| creada_en | TIMESTAMPTZ | No | UTC |
| actualizada_en | TIMESTAMPTZ | No | UTC |

Unique (organizacion_id,codigo). Sucursal no es una cuenta fiscal ni una caja; se relaciona con ambas según configuración.

## 2. `tarifas`
Catálogo de mano de obra por modalidad comercial.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| codigo | VARCHAR(24) | No | UNIQUE |
| nombre | VARCHAR(80) | No | particular, taller_local, comision, gremio |
| descripcion | TEXT | Sí |  |
| moneda | CHAR(3) | No | ISO 4217 |
| formula_tipo | VARCHAR(24) | No | importe_fijo, porcentaje, formula_controlada |
| formula_config | JSONB | No | Esquema permitido y versionado; no ejecutar código |
| vigente_desde | DATE | No |  |
| vigente_hasta | DATE | Sí |  |
| es_predeterminada | BOOLEAN | No | Una predeterminada por contexto/fecha |
| activa | BOOLEAN | No |  |
| creada_por | UUID | No | FK usuarios |
| creada_en | TIMESTAMPTZ | No | UTC |

La tarifa por defecto es Taller/Local. Cambios aplican a nuevos presupuestos; no alteran versiones históricas. La fórmula de módulo definida por el usuario es (precio módulo × 2) + 10%; se almacena como fórmula controlada y queda pendiente validar reglas de redondeo y base del precio.

## 3. `tarifas_detalles`
Valores por tipo de reparación, modelo/segmento o servicio.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| tarifa_id | UUID | No | FK tarifas |
| codigo_trabajo | VARCHAR(48) | No |  |
| descripcion | VARCHAR(160) | No |  |
| tipo_equipo_id | UUID | Sí | FK tipos_equipo |
| marca_id | UUID | Sí | FK marcas |
| modelo_id | UUID | Sí | FK modelos |
| importe | NUMERIC(18,2) | Sí | Para importe fijo |
| porcentaje | NUMERIC(8,4) | Sí | Para porcentaje |
| minimo | NUMERIC(18,2) | Sí |  |
| maximo | NUMERIC(18,2) | Sí |  |
| vigente_desde | DATE | No |  |
| vigente_hasta | DATE | Sí |  |
| activo | BOOLEAN | No |  |

CHECK según formula_tipo: importe fijo exige importe; porcentaje exige porcentaje; fórmula controlada requiere configuración validada. Se pueden tener detalles genéricos y específicos; la regla de precedencia debe ser determinista.

## 4. `documentos_cuenta_corriente`
Obligaciones y créditos comerciales para clientes/proveedores. Es la fuente del saldo abierto; no es un movimiento de tesorería.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| tipo | VARCHAR(24) | No | deuda_cliente, credito_cliente, deuda_proveedor, credito_proveedor |
| cliente_id | UUID | Sí | FK clientes |
| proveedor_id | UUID | Sí | FK proveedores |
| venta_id | UUID | Sí | FK ventas |
| orden_id | UUID | Sí | FK ordenes |
| proveedor_factura_id | UUID | Sí | FK proveedor_facturas |
| documento_relacionado_id | UUID | Sí | FK documentos_cuenta_corriente |
| numero_documento | VARCHAR(32) | No | Único |
| fecha_emision | DATE | No |  |
| fecha_vencimiento | DATE | Sí |  |
| importe_original | NUMERIC(18,2) | No | > 0 |
| moneda | CHAR(3) | No | ISO 4217 |
| estado | VARCHAR(20) | No | abierto, parcialmente_cancelado, cancelado, vencido, anulado |
| creado_en | TIMESTAMPTZ | No | UTC |
| creado_por | UUID | Sí | FK usuarios |

Reglas de origen y tercero:
- Debe existir exactamente un tercero: cliente_id XOR proveedor_id.
- Para deuda/credito_cliente, el origen permitido es venta_id XOR orden_id o documento_relacionado_id según tipo documental; para deuda/credito_proveedor, el origen es proveedor_factura_id o documento_relacionado_id. Aplicar CHECKs por tipo.
- Saldo pendiente = importe original menos aplicaciones vigentes y créditos/reversiones documentales. No almacenar saldo editable.
- Las aplicaciones usan `pagos_aplicaciones`; pagos parciales y múltiples permitidos.
- Si el origen es orden de reparación, registrar el documento comercial de la orden; no crear deuda duplicada por cada estado o presupuesto.

## 5. `transferencias_tesoreria`
Agrupa los dos movimientos de una transferencia entre cuentas propias.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| cuenta_origen_id | UUID | No | FK tesoreria_cuentas |
| cuenta_destino_id | UUID | No | FK tesoreria_cuentas |
| importe_origen | NUMERIC(18,2) | No | > 0 |
| moneda_origen | CHAR(3) | No | ISO 4217 |
| importe_destino | NUMERIC(18,2) | No | > 0 |
| moneda_destino | CHAR(3) | No | ISO 4217 |
| tipo_cambio_id | UUID | Sí | FK tipos_cambio |
| estado | VARCHAR(16) | No | iniciada, pendiente, confirmada, rechazada, reversada |
| referencia | VARCHAR(128) | Sí |  |
| movimiento_salida_id | UUID | Sí | FK tesoreria_movimientos |
| movimiento_entrada_id | UUID | Sí | FK tesoreria_movimientos |
| creada_por | UUID | No | FK usuarios |
| creada_en | TIMESTAMPTZ | No | UTC |
| confirmada_en | TIMESTAMPTZ | Sí | UTC |

Una transferencia confirmada requiere ambos movimientos vinculados; si monedas difieren, exige cotización snapshot y ambos importes.

## 6. Relaciones e integridad
- `organizaciones` 1:N `sucursales`; `sucursales` se referencia desde cajas, depósitos, agenda, ventas, órdenes y compras.
- `tarifas` 1:N `tarifas_detalles`; cada presupuesto congela tarifa, conceptos y valores.
- `documentos_cuenta_corriente` recibe aplicaciones desde `pagos_aplicaciones`; el saldo se deriva.
- `transferencias_tesoreria` agrupa dos `tesoreria_movimientos` con sentido opuesto; no es una venta ni un pago a proveedor.
- FKs circulares (por ejemplo presupuesto.version_actual_id, sesión.cierre_id, transferencia.movimientos) se agregan en migración posterior a creación de tablas.

## 7. Pendientes para aprobación
- Completar los valores de tarifas Comisión y Gremio que no están íntegramente disponibles en la documentación de proyecto.
- Definir si deuda por reparación se origina en orden o en documento de cuenta corriente vinculado a la versión aprobada/entrega.
- Definir conversión y comisiones en transferencias multimoneda.
- Cerrar unicidad y secuencia de documentos por sucursal/año.
