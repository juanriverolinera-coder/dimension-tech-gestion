# Diccionario de datos — Caja, tesorería, fiscalidad e integraciones

Estado: complemento de campo para los módulos financieros y fiscales. Las tablas de pagos y aplicaciones están detalladas en `pagos-aplicaciones-tesoreria.md`.

## 1. Caja física

### `cajas`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| sucursal_id | UUID | No | FK sucursales |
| codigo | VARCHAR(24) | No | Único por sucursal |
| nombre | VARCHAR(80) | No |  |
| moneda_base | CHAR(3) | No | ISO 4217 |
| estado | VARCHAR(16) | No | activa, suspendida, inactiva |
| requiere_apertura | BOOLEAN | No | Default true |
| creado_en | TIMESTAMPTZ | No | UTC |

### `puestos_pos`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| sucursal_id | UUID | No | FK sucursales |
| caja_id | UUID | No | FK cajas |
| codigo | VARCHAR(24) | No | Único por sucursal |
| nombre | VARCHAR(80) | No |  |
| dispositivo_id | UUID | Sí | FK dispositivos_acceso |
| activo | BOOLEAN | No |  |

### `caja_sesiones`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| caja_id | UUID | No | FK cajas |
| puesto_pos_id | UUID | No | FK puestos_pos |
| abierta_por | UUID | No | FK usuarios |
| abierta_en | TIMESTAMPTZ | No | UTC |
| fondo_inicial | NUMERIC(18,2) | No | >= 0 |
| moneda | CHAR(3) | No | ISO 4217 |
| estado | VARCHAR(16) | No | abierta, cerrada, transferida |
| cerrada_en | TIMESTAMPTZ | Sí | UTC |
| cierre_id | UUID | Sí | FK caja_cierres |

No permitir dos sesiones abiertas en el mismo puesto/caja salvo configuración explícita.

### `caja_turnos`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| caja_sesion_id | UUID | No | FK caja_sesiones |
| empleado_id | UUID | No | FK empleados |
| inicio_en | TIMESTAMPTZ | No | UTC |
| fin_en | TIMESTAMPTZ | Sí | UTC |
| estado | VARCHAR(16) | No | activo, entregado, cerrado |
| confirmado_por | UUID | Sí | FK usuarios |

### `caja_entregas_turno`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| caja_sesion_id | UUID | No | FK caja_sesiones |
| turno_origen_id | UUID | No | FK caja_turnos |
| turno_destino_id | UUID | No | FK caja_turnos |
| importe_declarado | NUMERIC(18,2) | No | >= 0 |
| importe_contado | NUMERIC(18,2) | No | >= 0 |
| diferencia | NUMERIC(18,2) | No | Calculada |
| entregado_por | UUID | No | FK usuarios |
| recibido_por | UUID | No | FK usuarios |
| entregado_en | TIMESTAMPTZ | No | UTC |
| observaciones | TEXT | Sí |  |

Entrega requiere doble confirmación; diferencia genera alerta y ajuste autorizado, no se oculta.

### Relación del libro operativo de caja
La definición canónica de `caja_movimientos` se encuentra en `pagos-aplicaciones-tesoreria.md`. Requiere FK UNIQUE a `tesoreria_movimientos`; no duplica el importe financiero.

### `caja_cierres`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| caja_sesion_id | UUID | No | FK caja_sesiones |
| tipo_cierre | VARCHAR(16) | No | turno, diario, extraordinario |
| estado | VARCHAR(16) | No | en_preparacion, cerrado, observado |
| saldo_teorico | NUMERIC(18,2) | No | Por moneda |
| saldo_contado | NUMERIC(18,2) | No | Por moneda |
| diferencia | NUMERIC(18,2) | No | Calculada |
| cerrado_por | UUID | No | FK usuarios |
| cerrado_en | TIMESTAMPTZ | No | UTC |
| aprobado_por | UUID | Sí | FK usuarios |
| motivo_diferencia | TEXT | Sí | Obligatorio si diferencia != 0 |

El cierre confirmado queda bloqueado; correcciones con ajuste autorizado y trazable.

### `caja_cierres_detalles`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| cierre_id | UUID | No | FK caja_cierres |
| moneda | CHAR(3) | No | ISO 4217 |
| medio_pago_id | UUID | No | FK medios_pago |
| saldo_teorico | NUMERIC(18,2) | No |  |
| saldo_contado | NUMERIC(18,2) | No |  |
| diferencia | NUMERIC(18,2) | No |  |

El efectivo físico se cuenta; MP/banco se concilia con sus extractos, no se cuenta como billete en caja.

### `medios_pago`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| codigo | VARCHAR(32) | No | UNIQUE |
| nombre | VARCHAR(80) | No | efectivo, transferencia, debito, credito, QR, otro |
| proveedor | VARCHAR(32) | Sí | mercado_pago, banco, manual |
| requiere_confirmacion | BOOLEAN | No | true para transferencia manual |
| afecta_caja_fisica | BOOLEAN | No | false para cuenta virtual |
| activo | BOOLEAN | No |  |

## 2. Gastos y tesorería

### `gastos`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| sucursal_id | UUID | No | FK sucursales |
| categoria | VARCHAR(40) | No | Catálogo configurable |
| descripcion | VARCHAR(240) | No |  |
| importe | NUMERIC(18,2) | No | > 0 |
| moneda | CHAR(3) | No | ISO 4217 |
| operacion_pago_id | UUID | Sí | FK operaciones_pago |
| proveedor_id | UUID | Sí | FK proveedores |
| comprobante_archivo_id | UUID | Sí | FK archivos |
| estado | VARCHAR(16) | No | solicitado, aprobado, pagado, rechazado |
| solicitado_por | UUID | No | FK usuarios |
| aprobado_por | UUID | Sí | FK usuarios |
| fecha_gasto | DATE | No |  |
| creado_en | TIMESTAMPTZ | No | UTC |

### `tesoreria_cuentas`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| sucursal_id | UUID | Sí | FK sucursales; null para cuenta compartida |
| codigo | VARCHAR(32) | No | UNIQUE |
| nombre | VARCHAR(100) | No |  |
| tipo | VARCHAR(20) | No | caja, banco, billetera_virtual, valores, otra |
| proveedor | VARCHAR(32) | Sí | mercado_pago, banco, efectivo, otro |
| moneda | CHAR(3) | No | ISO 4217 |
| identificador_externo | VARCHAR(128) | Sí | No secreto |
| referencia_secreto | VARCHAR(128) | Sí | Vault |
| activa | BOOLEAN | No |  |

### `tipos_cambio`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| moneda_origen | CHAR(3) | No | ISO 4217 |
| moneda_destino | CHAR(3) | No | ISO 4217 |
| tasa | NUMERIC(18,6) | No | > 0 |
| fuente | VARCHAR(48) | No | Banco Nación vendedor u otra fuente configurada |
| fecha_vigencia | DATE | No | Día comercial |
| consultado_en | TIMESTAMPTZ | No | UTC |
| es_override | BOOLEAN | No | Default false |
| aprobado_por | UUID | Sí | FK usuarios |
| motivo_override | TEXT | Sí | Obligatorio si override |

Snapshot de tipo de cambio en cada operación multimoneda; no recalcular historia.

## 3. Fiscalidad

### `configuracion_fiscal`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| organizacion_id | UUID | No | FK organizaciones |
| cuit_emisor | CHAR(11) | No | 11 dígitos |
| regimen | VARCHAR(24) | No | monotributo, responsable_inscripto, otro |
| ambiente | VARCHAR(16) | No | homologacion, produccion |
| moneda_base | CHAR(3) | No | ISO 4217 |
| vigente_desde | DATE | No |  |
| vigente_hasta | DATE | Sí |  |
| referencia_certificado | VARCHAR(128) | Sí | Vault, no certificado/clave |
| estado | VARCHAR(16) | No | borrador, vigente, suspendida |
| configurada_por | UUID | No | FK usuarios |
| creada_en | TIMESTAMPTZ | No | UTC |

Configuración versionada por vigencia. No almacenar clave privada ni contraseña del certificado en DB.

### `puntos_venta_fiscales`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| configuracion_fiscal_id | UUID | No | FK configuracion_fiscal |
| numero_punto_venta | INTEGER | No | > 0 |
| modalidad | VARCHAR(20) | No | web_service, controlador, otra |
| ambiente | VARCHAR(16) | No | homologacion, produccion |
| vigente_desde | DATE | No |  |
| vigente_hasta | DATE | Sí |  |
| activo | BOOLEAN | No |  |

Unique por emisor/ambiente/número en vigencia; verificar habilitación ARCA.

### `receptores_fiscales_snapshot`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| comprobante_fiscal_id | UUID | No | FK comprobantes_fiscales |
| tipo_documento | VARCHAR(16) | No | CUIT, DNI, consumidor_final, otro |
| numero_documento | VARCHAR(32) | Sí | Snapshot protegido |
| razon_social | VARCHAR(180) | Sí |  |
| condicion_iva | VARCHAR(32) | No | Catálogo fiscal vigente |
| domicilio_fiscal | VARCHAR(240) | Sí |  |
| fuente_condicion_iva | VARCHAR(32) | Sí | consulta_arca, cliente, manual |
| consultado_en | TIMESTAMPTZ | Sí | UTC |

Snapshot no cambia si el cliente actualiza su perfil.

### `comprobantes_fiscales`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| venta_id | UUID | Sí | FK ventas |
| orden_id | UUID | Sí | FK ordenes |
| configuracion_fiscal_id | UUID | No | FK configuracion_fiscal |
| punto_venta_fiscal_id | UUID | No | FK puntos_venta_fiscales |
| tipo_comprobante | VARCHAR(8) | No | A, B, C, M, NC, ND según catálogo |
| numero_comprobante | BIGINT | Sí | Se asigna según respuesta |
| fecha_emision | DATE | No |  |
| moneda | CHAR(3) | No | ISO 4217 |
| tipo_cambio | NUMERIC(18,6) | Sí | Snapshot |
| neto | NUMERIC(18,2) | No | >= 0 |
| exento | NUMERIC(18,2) | No | >= 0 |
| no_gravado | NUMERIC(18,2) | No | >= 0 |
| impuestos | NUMERIC(18,2) | No | >= 0 |
| total | NUMERIC(18,2) | No | >= 0 |
| estado | VARCHAR(24) | No | borrador, pendiente, enviando, autorizado, rechazado, resultado_desconocido, anulado_por_nota |
| cae | VARCHAR(20) | Sí | Solo autorizado |
| cae_vencimiento | DATE | Sí |  |
| qr_datos | JSONB | Sí | Datos de representación fiscal |
| creado_en | TIMESTAMPTZ | No | UTC |
| autorizado_en | TIMESTAMPTZ | Sí | UTC |

Snapshot inmutable tras emisión; notas de crédito/débito son comprobantes nuevos relacionados. El estado fiscal no depende del estado de pago.

### `comprobantes_fiscales_detalles`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| comprobante_fiscal_id | UUID | No | FK comprobantes_fiscales |
| producto_id | UUID | Sí | FK productos |
| descripcion | VARCHAR(240) | No | Snapshot |
| cantidad | NUMERIC(18,4) | No | > 0 |
| unidad_medida | VARCHAR(16) | Sí |  |
| precio_unitario | NUMERIC(18,2) | No | >= 0 |
| bonificacion | NUMERIC(18,2) | No | >= 0 |
| alicuota_iva | NUMERIC(6,3) | Sí | Según catálogo |
| importe_iva | NUMERIC(18,2) | No | >= 0 |
| subtotal | NUMERIC(18,2) | No |  |

### `solicitudes_fiscales`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| comprobante_fiscal_id | UUID | No | FK comprobantes_fiscales |
| servicio | VARCHAR(24) | No | WSFEv1, WSMTXCA, otro |
| ambiente | VARCHAR(16) | No | homologacion, produccion |
| numero_intento | SMALLINT | No | >= 1 |
| request_saneado | JSONB | No | Sin certificados/tokens |
| response_saneada | JSONB | Sí | Respuesta ARCA |
| estado | VARCHAR(24) | No | pendiente, enviando, autorizado, rechazado, desconocido, conciliado |
| codigo_error | VARCHAR(40) | Sí |  |
| detalle_error | TEXT | Sí | Saneado |
| iniciada_en | TIMESTAMPTZ | No | UTC |
| finalizada_en | TIMESTAMPTZ | Sí | UTC |

Timeout requiere consulta de reconciliación antes de reenviar; no asumir idempotencia HTTP.

### `comprobantes_relaciones`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| comprobante_origen_id | UUID | No | FK comprobantes_fiscales |
| comprobante_relacionado_id | UUID | No | FK comprobantes_fiscales |
| tipo_relacion | VARCHAR(20) | No | nota_credito, nota_debito, reemplazo, referencia |
| motivo | TEXT | Sí |  |
| creado_en | TIMESTAMPTZ | No | UTC |

### `controladores_fiscales`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| sucursal_id | UUID | No | FK sucursales |
| punto_venta_fiscal_id | UUID | No | FK puntos_venta_fiscales |
| fabricante | VARCHAR(80) | No |  |
| modelo | VARCHAR(80) | No |  |
| numero_serie | VARCHAR(100) | No |  |
| estado | VARCHAR(16) | No | activo, fuera_servicio, baja |
| instalado_en | DATE | Sí |  |
| retirado_en | DATE | Sí |  |

## 4. Integraciones y sincronización

### `configuracion_integraciones`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| proveedor | VARCHAR(40) | No | mercado_pago, arca, whatsapp, google, otro |
| producto | VARCHAR(40) | No | point_orders, wsfev1, cloud_api, calendar, etc. |
| ambiente | VARCHAR(16) | No | desarrollo, homologacion, produccion |
| cuenta_externa_ref | VARCHAR(128) | Sí | Identificador no secreto |
| referencia_secreto | VARCHAR(128) | Sí | Vault |
| endpoint_base | VARCHAR(255) | Sí | URL validada |
| estado | VARCHAR(16) | No | pendiente, configurada, activa, error, suspendida |
| configurada_por | UUID | Sí | FK usuarios |
| creada_en | TIMESTAMPTZ | No | UTC |

### `integraciones_terminales`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| configuracion_integracion_id | UUID | No | FK configuracion_integraciones |
| sucursal_id | UUID | No | FK sucursales |
| caja_id | UUID | No | FK cajas |
| terminal_id_externo | VARCHAR(128) | No | ID API Point |
| pos_id_externo | VARCHAR(128) | Sí | ID caja POS MP |
| store_id_externo | VARCHAR(128) | Sí | ID sucursal MP |
| modelo | VARCHAR(48) | Sí | N950, etc. |
| operating_mode | VARCHAR(24) | Sí | PDV, STANDALONE, desconocido |
| estado_vinculacion | VARCHAR(16) | No | pendiente, vinculada, desvinculada, error |
| verificado_en | TIMESTAMPTZ | Sí | UTC |
| activo | BOOLEAN | No |  |

No almacenar access token en esta tabla. Confirmar el terminal ID mediante API antes de habilitar cobros.

### `integraciones_rrhh`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| proveedor | VARCHAR(80) | No |  |
| ambiente | VARCHAR(16) | No | prueba, produccion |
| cuenta_externa_ref | VARCHAR(128) | Sí |  |
| referencia_secreto | VARCHAR(128) | Sí | Vault |
| estado | VARCHAR(16) | No | pendiente, activa, error, suspendida |
| creada_en | TIMESTAMPTZ | No | UTC |

### `integraciones_rrhh_mapeos`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| integracion_rrhh_id | UUID | No | FK integraciones_rrhh |
| entidad_local | VARCHAR(48) | No | empleado, concepto, licencia |
| campo_local | VARCHAR(64) | No |  |
| campo_externo | VARCHAR(64) | No |  |
| regla_transformacion | JSONB | Sí | Regla declarativa validada |
| activo | BOOLEAN | No |  |

### `integraciones_rrhh_envios`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| integracion_rrhh_id | UUID | No | FK integraciones_rrhh |
| periodo | VARCHAR(7) | No | YYYY-MM |
| payload_saneado | JSONB | No | Sin datos innecesarios |
| estado | VARCHAR(16) | No | pendiente, enviado, aceptado, rechazado, error |
| referencia_externa | VARCHAR(128) | Sí |  |
| enviado_en | TIMESTAMPTZ | Sí | UTC |

### `integraciones_rrhh_respuestas`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| envio_id | UUID | No | FK integraciones_rrhh_envios |
| resultado | VARCHAR(16) | No | aceptado, rechazado, parcial, error |
| respuesta_saneada | JSONB | No |  |
| recibida_en | TIMESTAMPTZ | No | UTC |

### `integraciones_rrhh_errores`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| envio_id | UUID | No | FK integraciones_rrhh_envios |
| codigo | VARCHAR(48) | Sí |  |
| detalle_saneado | TEXT | No |  |
| resuelto_en | TIMESTAMPTZ | Sí | UTC |
| resuelto_por | UUID | Sí | FK usuarios |

## 5. Archivos y cola offline

### `archivos`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| nombre_original | VARCHAR(180) | No |  |
| mime_type | VARCHAR(120) | No | Lista permitida |
| tamano_bytes | BIGINT | No | >= 0 |
| checksum_sha256 | CHAR(64) | No |  |
| storage_key | VARCHAR(255) | No | Clave privada de objeto, no URL pública |
| clasificacion | VARCHAR(24) | No | publico, interno, confidencial, restringido |
| subido_por | UUID | No | FK usuarios |
| subido_en | TIMESTAMPTZ | No | UTC |
| eliminado_logico_en | TIMESTAMPTZ | Sí | UTC |

Relaciones de archivos: no se crea una tabla genérica `archivos_relaciones`. Los adjuntos se vinculan mediante relaciones tipadas por dominio (`orden_documentos`, `tarea_adjuntos`, `documentos_empleados`), mientras `archivos` conserva el objeto físico común.

### `outbox_eventos`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| dispositivo_id | UUID | No | FK dispositivos_acceso |
| usuario_id | UUID | No | FK usuarios |
| evento_tipo | VARCHAR(64) | No |  |
| orden_id | UUID | Sí | FK ordenes; borrador de orden/recepción |
| tarea_id | UUID | Sí | FK tareas; tarea operativa |
| agenda_evento_id | UUID | Sí | FK agenda_eventos; evento de agenda |
| clave_idempotencia | VARCHAR(128) | No | UNIQUE por dispositivo |
| payload_saneado | JSONB | No | No operaciones financieras confirmadas offline |
| creado_en | TIMESTAMPTZ | No | UTC |
| sincronizado_en | TIMESTAMPTZ | Sí | UTC |
| estado | VARCHAR(16) | No | pendiente, sincronizado, conflicto, rechazado |
| detalle_conflicto | TEXT | Sí |  |

La migración 0002 materializa `CHECK (num_nonnulls(orden_id, tarea_id, agenda_evento_id) = 1)` y la prueba SQL 0014 valida el caso válido y los rechazos de cero o múltiples referencias. Offline: solo consultas cacheadas y borradores operativos autorizados; no confirmar cobros, caja, stock ni fiscalidad. La autorización, el contenido permitido, UUID por evento/usuario/dispositivo, timestamp, deduplicación y resolución explícita de conflictos quedan en el contrato backend.

La migración 0021 materializa los CHECKs de campo explícitos: fondo inicial no negativo, motivo obligatorio ante diferencia de caja, gastos positivos, tasa de cambio positiva y motivo para overrides, punto de venta positivo, importes fiscales no negativos, detalle fiscal con cantidad positiva, intentos fiscales desde 1 y tamaños/tiempos no negativos. La prueba SQL 0015 verifica las 21 definiciones y prueba rechazos/bordes con fixtures sintéticos y ROLLBACK.

## 6. Pendientes antes de migraciones
- Revisar las demás tablas/campos con relación origen polimórfica; `alertas`, `notificaciones` y `outbox_eventos` ya conservan FK tipadas y cardinalidad validada por migración 0002.
- Definir la política para permitir o no sesiones abiertas simultáneas por caja/puesto y el alcance de la excepción configurable antes de agregar unicidad parcial.
- Definir la clave y los estados que participan en la unicidad temporal de puntos de venta/comprobantes fiscales por emisor y ambiente; depende de la habilitación y contrato ARCA.
- Completar modelo de secuencias por documento y sucursal.
- Definir retención y cifrado de snapshots fiscales, documentos laborales y archivos de identidad.
- Verificar contratos API vigentes para ARCA, Point y WhatsApp antes de codificar adaptadores.
