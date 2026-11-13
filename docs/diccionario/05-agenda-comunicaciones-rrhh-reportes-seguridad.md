# Diccionario de datos — Agenda, comunicaciones, RRHH, reportes y seguridad

Estado: especificación relacional de primera pasada. PostgreSQL; UUID PK; TIMESTAMPTZ UTC; datos sensibles con permisos de backend.

## 1. Agenda

### `agenda_eventos`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| sucursal_id | UUID | No | FK sucursales |
| tipo_evento | VARCHAR(24) | No | cita, recepcion, entrega, tarea, ausencia, bloqueo |
| titulo | VARCHAR(160) | No |  |
| descripcion | TEXT | Sí |  |
| inicio_en | TIMESTAMPTZ | No | UTC |
| fin_en | TIMESTAMPTZ | No | UTC; mayor que inicio |
| estado | VARCHAR(20) | No | reservado, confirmado, en_curso, cumplido, cancelado, reprogramado |
| orden_id | UUID | Sí | FK ordenes |
| tarea_id | UUID | Sí | FK tareas |
| cliente_id | UUID | Sí | FK clientes |
| creado_por | UUID | No | FK usuarios |
| cancelado_por | UUID | Sí | FK usuarios |
| motivo_cancelacion | TEXT | Sí |  |
| creado_en | TIMESTAMPTZ | No | UTC |

Los eventos operativos referencian su origen; no duplican estado de orden/tarea. Reprogramaciones conservan evento anterior y crean nuevo vínculo/historial.

### `agenda_participantes`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| evento_id | UUID | No | FK agenda_eventos |
| empleado_id | UUID | Sí | FK empleados |
| usuario_id | UUID | Sí | FK usuarios |
| rol | VARCHAR(20) | No | responsable, participante, notificado |
| respuesta | VARCHAR(16) | No | pendiente, aceptado, rechazado, no_requiere |
| creado_en | TIMESTAMPTZ | No | UTC |

Exigir exactamente un participante persona/empleado según modelo final; no duplicar usuario y empleado sin regla.

### `agenda_recursos`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| sucursal_id | UUID | No | FK sucursales |
| codigo | VARCHAR(32) | No | Único por sucursal |
| nombre | VARCHAR(100) | No |  |
| tipo | VARCHAR(24) | No | puesto_trabajo, equipo, sala, tecnico, otro |
| capacidad | SMALLINT | No | >= 1 |
| activo | BOOLEAN | No |  |

## 2. Tareas

### `categorias_tareas`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| nombre | VARCHAR(80) | No | UNIQUE |
| color_ui | VARCHAR(16) | Sí | Token de diseño, no valor arbitrario CSS |
| activa | BOOLEAN | No |  |

### `tareas`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| sucursal_id | UUID | No | FK sucursales |
| categoria_id | UUID | Sí | FK categorias_tareas |
| titulo | VARCHAR(180) | No |  |
| descripcion | TEXT | Sí |  |
| estado | VARCHAR(20) | No | pendiente, asignada, en_curso, en_espera, para_revisar, completada, cancelada |
| prioridad | VARCHAR(16) | No | baja, normal, alta, urgente |
| vence_en | TIMESTAMPTZ | Sí | UTC |
| orden_id | UUID | Sí | FK ordenes |
| venta_id | UUID | Sí | FK ventas |
| orden_compra_id | UUID | Sí | FK ordenes_compra |
| responsable_id | UUID | Sí | FK empleados |
| creada_por | UUID | No | FK usuarios |
| completada_en | TIMESTAMPTZ | Sí | UTC |
| cancelada_en | TIMESTAMPTZ | Sí | UTC |
| motivo_cancelacion | TEXT | Sí |  |
| creado_en | TIMESTAMPTZ | No | UTC |

CHECK: como máximo una entre orden_id, venta_id y orden_compra_id. La tarea no sustituye el estado del origen.

### `tarea_participantes`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| tarea_id | UUID | No | FK tareas |
| empleado_id | UUID | No | FK empleados |
| funcion | VARCHAR(20) | No | responsable, colaborador, observador |
| asignado_por | UUID | No | FK usuarios |
| asignado_en | TIMESTAMPTZ | No | UTC |
| finalizado_en | TIMESTAMPTZ | Sí | UTC |

### `tarea_comentarios`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| tarea_id | UUID | No | FK tareas |
| autor_usuario_id | UUID | No | FK usuarios |
| comentario | TEXT | No |  |
| creado_en | TIMESTAMPTZ | No | UTC |

### `tarea_historial`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| tarea_id | UUID | No | FK tareas |
| accion | VARCHAR(24) | No | creada, asignada, estado, prioridad, vencimiento, comentario, cerrada |
| valor_anterior | JSONB | Sí | Snapshot |
| valor_nuevo | JSONB | Sí | Snapshot |
| actor_usuario_id | UUID | No | FK usuarios |
| ocurrido_en | TIMESTAMPTZ | No | UTC |

### `tarea_adjuntos`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| tarea_id | UUID | No | FK tareas |
| archivo_id | UUID | No | FK archivos |
| agregado_por | UUID | No | FK usuarios |
| agregado_en | TIMESTAMPTZ | No | UTC |

### `tarea_plantillas`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| nombre | VARCHAR(120) | No |  |
| descripcion | TEXT | Sí |  |
| categoria_id | UUID | Sí | FK categorias_tareas |
| checklist | JSONB | No | Estructura validada por esquema |
| activa | BOOLEAN | No |  |
| creada_por | UUID | No | FK usuarios |

### `tarea_recurrencias`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| tarea_plantilla_id | UUID | No | FK tarea_plantillas |
| regla_rrule | VARCHAR(500) | No | Formato recurrente validado |
| zona_horaria | VARCHAR(64) | No | IANA |
| inicia_en | TIMESTAMPTZ | No | UTC |
| termina_en | TIMESTAMPTZ | Sí | UTC |
| activa | BOOLEAN | No |  |
| creada_por | UUID | No | FK usuarios |

### `recordatorios`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| usuario_id | UUID | Sí | FK usuarios |
| empleado_id | UUID | Sí | FK empleados |
| tarea_id | UUID | Sí | FK tareas |
| evento_id | UUID | Sí | FK agenda_eventos |
| programado_en | TIMESTAMPTZ | No | UTC |
| canal | VARCHAR(16) | No | app, email, push |
| estado | VARCHAR(16) | No | pendiente, enviado, fallido, cancelado |
| enviado_en | TIMESTAMPTZ | Sí | UTC |

## 3. Comunicaciones

### `canales_comunicacion`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| codigo | VARCHAR(24) | No | UNIQUE |
| nombre | VARCHAR(80) | No | whatsapp, email, interno, sms, push |
| activo | BOOLEAN | No |  |

### `cuentas_comunicacion`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| canal_id | UUID | No | FK canales_comunicacion |
| sucursal_id | UUID | Sí | FK sucursales |
| proveedor | VARCHAR(40) | No | meta_cloud, smtp, proveedor_sms, interno |
| identificador_externo | VARCHAR(128) | Sí | Phone Number ID, cuenta remitente, etc.; nunca token |
| referencia_secreto | VARCHAR(128) | Sí | Referencia al vault |
| estado | VARCHAR(16) | No | configurada, activa, error, suspendida |
| creado_en | TIMESTAMPTZ | No | UTC |

### `conversaciones`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| canal_id | UUID | No | FK canales_comunicacion |
| cuenta_comunicacion_id | UUID | No | FK cuentas_comunicacion |
| cliente_id | UUID | Sí | FK clientes |
| estado | VARCHAR(16) | No | abierta, pendiente, cerrada, archivada |
| asignado_usuario_id | UUID | Sí | FK usuarios |
| iniciada_en | TIMESTAMPTZ | No | UTC |
| ultima_actividad_en | TIMESTAMPTZ | No | UTC |
| ventana_servicio_hasta | TIMESTAMPTZ | Sí | UTC, si canal aplica |
| referencia_externa | VARCHAR(160) | Sí | Identificador de conversación del proveedor |

### `conversacion_participantes`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| conversacion_id | UUID | No | FK conversaciones |
| persona_id | UUID | Sí | FK personas |
| usuario_id | UUID | Sí | FK usuarios |
| direccion | VARCHAR(16) | No | interna, externa |
| identificador_canal | VARCHAR(160) | Sí | ID/telefono externo protegido |
| agregado_en | TIMESTAMPTZ | No | UTC |

### `mensajes`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| conversacion_id | UUID | No | FK conversaciones |
| canal_id | UUID | No | FK canales_comunicacion |
| mensaje_padre_id | UUID | Sí | FK mensajes |
| direccion | VARCHAR(12) | No | entrante, saliente |
| tipo_mensaje | VARCHAR(20) | No | texto, plantilla, imagen, documento, audio, sistema |
| contenido | TEXT | Sí | Minimizar datos sensibles |
| plantilla_id | UUID | Sí | FK plantillas_mensajes |
| estado | VARCHAR(20) | No | borrador, en_cola, enviado, entregado, leido, fallido, recibido |
| id_externo | VARCHAR(160) | Sí | UNIQUE por cuenta/proveedor |
| enviado_por | UUID | Sí | FK usuarios |
| enviado_en | TIMESTAMPTZ | Sí | UTC |
| recibido_en | TIMESTAMPTZ | Sí | UTC |
| creado_en | TIMESTAMPTZ | No | UTC |

### `mensajes_adjuntos`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| mensaje_id | UUID | No | FK mensajes |
| archivo_id | UUID | No | FK archivos |
| tipo_mime | VARCHAR(120) | No |  |
| nombre_archivo | VARCHAR(180) | No |  |
| checksum_sha256 | CHAR(64) | No |  |

### `plantillas_mensajes`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| canal_id | UUID | No | FK canales_comunicacion |
| codigo | VARCHAR(48) | No | Único por canal/cuenta |
| nombre | VARCHAR(120) | No |  |
| categoria_proveedor | VARCHAR(24) | Sí | utility, marketing, authentication |
| idioma | VARCHAR(12) | No | es_AR, etc. |
| contenido | TEXT | No |  |
| variables_esquema | JSONB | No | Lista tipada validada |
| aprobacion_proveedor | VARCHAR(20) | No | pendiente, aprobada, rechazada, pausada |
| activa | BOOLEAN | No |  |

### `automatizaciones_mensajes`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| nombre | VARCHAR(120) | No |  |
| evento_origen | VARCHAR(40) | No | estado_orden, cita, presupuesto, garantia, otro |
| plantilla_id | UUID | No | FK plantillas_mensajes |
| activa | BOOLEAN | No |  |
| requiere_revision | BOOLEAN | No |  |
| creada_por | UUID | No | FK usuarios |

### `mensajes_envios`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| mensaje_id | UUID | No | FK mensajes |
| cuenta_comunicacion_id | UUID | No | FK cuentas_comunicacion |
| clave_idempotencia | VARCHAR(128) | No | UNIQUE por cuenta |
| intento | SMALLINT | No | >= 1 |
| estado | VARCHAR(16) | No | pendiente, enviado, entregado, fallido |
| costo_estimado | NUMERIC(18,4) | Sí |  |
| moneda | CHAR(3) | Sí | ISO 4217 |
| respuesta_proveedor | JSONB | Sí | Saneada |
| creado_en | TIMESTAMPTZ | No | UTC |

### `mensajes_respuestas`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| mensaje_id | UUID | No | FK mensajes |
| mensaje_respuesta_id | UUID | No | FK mensajes |
| presupuesto_version_id | UUID | Sí | FK presupuesto_versiones |
| resultado | VARCHAR(16) | Sí | aprobado, rechazado, consulta, otro |
| interpretacion | VARCHAR(16) | No | exacta, asistida, manual, ambigua |
| validado_por | UUID | Sí | FK usuarios |
| validado_en | TIMESTAMPTZ | Sí | UTC |

Un "sí" solo aprueba presupuesto si se identifica inequívocamente versión, cliente y persona autorizada; ambiguo requiere validación humana.

### `consentimientos_comunicacion`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| cliente_id | UUID | No | FK clientes |
| canal_id | UUID | No | FK canales_comunicacion |
| finalidad | VARCHAR(24) | No | operativa, marketing, recordatorios |
| estado | VARCHAR(16) | No | otorgado, revocado, no_otorgado |
| evidencia | VARCHAR(180) | Sí | Referencia a evidencia |
| otorgado_en | TIMESTAMPTZ | Sí | UTC |
| revocado_en | TIMESTAMPTZ | Sí | UTC |

### Webhooks compartidos
La definición canónica de `webhook_eventos` para Mercado Pago y canales de comunicación se encuentra en [Pagos, aplicaciones y tesorería](../modelo-datos/pagos-aplicaciones-tesoreria.md). Cada proveedor/cuenta conserva su identificador externo, firma, payload saneado y estado de procesamiento.

### `costos_mensajeria`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| cuenta_comunicacion_id | UUID | No | FK cuentas_comunicacion |
| mensaje_envio_id | UUID | Sí | FK mensajes_envios |
| categoria | VARCHAR(24) | No | utility, marketing, authentication, sms, email |
| cantidad | NUMERIC(18,4) | No | >= 0 |
| costo | NUMERIC(18,4) | No | >= 0 |
| moneda | CHAR(3) | No | ISO 4217 |
| periodo | DATE | No |  |
| fuente | VARCHAR(24) | No | proveedor, importado, estimado |

## 4. Recursos humanos

### `areas`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| nombre | VARCHAR(80) | No | UNIQUE |
| activa | BOOLEAN | No |  |

### `puestos`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| area_id | UUID | No | FK areas |
| nombre | VARCHAR(100) | No |  |
| descripcion | TEXT | Sí |  |
| activo | BOOLEAN | No |  |

### `empleados`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| persona_id | UUID | No | FK personas, UNIQUE |
| legajo | VARCHAR(24) | No | UNIQUE |
| fecha_ingreso | DATE | No |  |
| fecha_egreso | DATE | Sí |  |
| estado_laboral | VARCHAR(20) | No | activo, licencia, suspendido, egresado |
| tipo_contratacion | VARCHAR(24) | Sí | Según asesoramiento laboral |
| contacto_emergencia | VARCHAR(180) | Sí | Acceso restringido |
| creado_en | TIMESTAMPTZ | No | UTC |

### `asignaciones_laborales`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| empleado_id | UUID | No | FK empleados |
| sucursal_id | UUID | No | FK sucursales |
| area_id | UUID | No | FK areas |
| puesto_id | UUID | No | FK puestos |
| supervisor_empleado_id | UUID | Sí | FK empleados |
| jornada | VARCHAR(24) | Sí | Según contrato |
| vigente_desde | DATE | No |  |
| vigente_hasta | DATE | Sí |  |
| motivo_cambio | TEXT | Sí |  |

### `historial_remuneraciones`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| empleado_id | UUID | No | FK empleados |
| importe_bruto_referencial | NUMERIC(18,2) | No | Restringido |
| moneda | CHAR(3) | No | ISO 4217 |
| periodicidad | VARCHAR(16) | No | mensual, quincenal, semanal, otro |
| vigente_desde | DATE | No |  |
| vigente_hasta | DATE | Sí |  |
| aprobado_por | UUID | No | FK usuarios |
| observaciones | TEXT | Sí |  |

### `conceptos_remunerativos`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| codigo | VARCHAR(32) | No | UNIQUE |
| nombre | VARCHAR(100) | No |  |
| tipo | VARCHAR(20) | No | remunerativo, no_remunerativo, descuento, informativo |
| activo | BOOLEAN | No |  |

### `solicitudes_licencias`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| empleado_id | UUID | No | FK empleados |
| tipo_licencia | VARCHAR(32) | No | vacaciones, enfermedad, estudio, otra |
| fecha_desde | DATE | No |  |
| fecha_hasta | DATE | No |  |
| estado | VARCHAR(16) | No | solicitada, aprobada, rechazada, cancelada |
| solicitada_en | TIMESTAMPTZ | No | UTC |
| decidida_por | UUID | Sí | FK usuarios |
| decidida_en | TIMESTAMPTZ | Sí | UTC |
| motivo | TEXT | Sí | Datos médicos restringidos; no exigir detalle clínico innecesario |

### `saldos_licencias`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| empleado_id | UUID | No | FK empleados |
| tipo_licencia | VARCHAR(32) | No |  |
| periodo | VARCHAR(9) | No | Año u otro ciclo |
| dias_asignados | NUMERIC(8,2) | No |  |
| dias_consumidos | NUMERIC(8,2) | No | Proyección |
| dias_disponibles | NUMERIC(8,2) | No | Proyección |
| calculado_en | TIMESTAMPTZ | No | UTC |
| regla_aplicada | VARCHAR(80) | No | Versión de política/convenio |

El saldo se reconstruye desde movimientos y reglas legales/convencionales vigentes; la proyección no sustituye el historial.

### `movimientos_licencias`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| empleado_id | UUID | No | FK empleados |
| tipo_licencia | VARCHAR(32) | No |  |
| cantidad_dias | NUMERIC(8,2) | No | Puede ser positiva o negativa según tipo |
| tipo_movimiento | VARCHAR(20) | No | asignacion, consumo, ajuste, reversa |
| solicitud_licencia_id | UUID | Sí | FK solicitudes_licencias |
| motivo | TEXT | Sí | Obligatorio para ajuste |
| creado_por | UUID | No | FK usuarios |
| creado_en | TIMESTAMPTZ | No | UTC |

### `adelantos_empleados`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| empleado_id | UUID | No | FK empleados |
| importe | NUMERIC(18,2) | No | > 0 |
| moneda | CHAR(3) | No | ISO 4217 |
| fecha_solicitud | DATE | No |  |
| estado | VARCHAR(20) | No | solicitado, aprobado, rechazado, pagado, cancelado, compensado |
| aprobado_por | UUID | Sí | FK usuarios |
| pago_empleado_id | UUID | Sí | FK pagos_empleados |
| periodo_compensacion | VARCHAR(7) | Sí | YYYY-MM |
| motivo | TEXT | Sí |  |

### `pagos_empleados`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| empleado_id | UUID | No | FK empleados |
| operacion_pago_id | UUID | Sí | FK operaciones_pago |
| periodo | VARCHAR(7) | No | YYYY-MM |
| importe | NUMERIC(18,2) | No | > 0 |
| moneda | CHAR(3) | No | ISO 4217 |
| fecha_pago | TIMESTAMPTZ | Sí | UTC |
| estado | VARCHAR(16) | No | preparado, aprobado, pagado, anulado |
| aprobado_por | UUID | Sí | FK usuarios |
| observaciones | TEXT | Sí |  |

### `documentos_empleados`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| empleado_id | UUID | No | FK empleados |
| archivo_id | UUID | No | FK archivos |
| tipo_documento | VARCHAR(32) | No | contrato, recibo, certificado, licencia, otro |
| confidencialidad | VARCHAR(16) | No | normal, restringido, altamente_restringido |
| fecha_documento | DATE | Sí |  |
| cargado_por | UUID | No | FK usuarios |
| cargado_en | TIMESTAMPTZ | No | UTC |

RRHH no reemplaza liquidación formal de sueldos. Reglas laborales, licencias y deducciones de adelantos deben validarse con profesional local.

## 5. Reportes y objetivos

### `reportes_definiciones`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| codigo | VARCHAR(48) | No | UNIQUE |
| nombre | VARCHAR(140) | No |  |
| descripcion | TEXT | Sí |  |
| modulo | VARCHAR(32) | No |  |
| consulta_versionada | TEXT | No | Identificador/consulta controlada, no SQL libre del usuario |
| parametros_esquema | JSONB | No | Tipos y validaciones |
| activa | BOOLEAN | No |  |

### `reportes_permisos`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| reporte_id | UUID | No | FK reportes_definiciones |
| rol_id | UUID | No | FK roles |
| alcance_sucursal | BOOLEAN | No |  |
| permite_exportar | BOOLEAN | No |  |

### `reportes_filtros_guardados`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| reporte_id | UUID | No | FK reportes_definiciones |
| usuario_id | UUID | No | FK usuarios |
| nombre | VARCHAR(100) | No |  |
| filtros | JSONB | No | Validado contra esquema |
| compartido | BOOLEAN | No |  |
| creado_en | TIMESTAMPTZ | No | UTC |

### `reportes_ejecuciones`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| reporte_id | UUID | No | FK reportes_definiciones |
| usuario_id | UUID | No | FK usuarios |
| parametros_snapshot | JSONB | No |  |
| estado | VARCHAR(16) | No | solicitada, ejecutando, completada, fallida |
| iniciada_en | TIMESTAMPTZ | No | UTC |
| finalizada_en | TIMESTAMPTZ | Sí | UTC |
| filas_resultado | BIGINT | Sí | >= 0 |
| error_saneado | TEXT | Sí |  |

### `reportes_exportaciones`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| ejecucion_id | UUID | No | FK reportes_ejecuciones |
| formato | VARCHAR(8) | No | xlsx, pdf, csv |
| archivo_id | UUID | No | FK archivos |
| generado_por | UUID | No | FK usuarios |
| generado_en | TIMESTAMPTZ | No | UTC |
| expira_en | TIMESTAMPTZ | Sí | UTC |

### `metricas_diarias`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| sucursal_id | UUID | No | FK sucursales |
| fecha | DATE | No |  |
| metrica_codigo | VARCHAR(48) | No |  |
| dimension | JSONB | No | Dimensiones acotadas |
| valor | NUMERIC(20,4) | No |  |
| moneda | CHAR(3) | Sí | Si métrica monetaria |
| calculado_en | TIMESTAMPTZ | No | UTC |

Unique (sucursal_id,fecha,metrica_codigo,dimension) mediante hash/normalización de dimensión. Agregados reconstruibles desde fuentes.

### `metricas_mensuales`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| sucursal_id | UUID | No | FK sucursales |
| periodo | DATE | No | Primer día del mes calendario |
| metrica_codigo | VARCHAR(48) | No |  |
| dimension | JSONB | No | Dimensiones acotadas |
| valor | NUMERIC(20,4) | No |  |
| moneda | CHAR(3) | Sí | Si métrica monetaria |
| calculado_en | TIMESTAMPTZ | No | UTC |

Unique (sucursal_id,periodo,metrica_codigo,dimension) mediante hash/normalización de dimensión. Agregados reconstruibles desde fuentes.

### `metas_comerciales`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| sucursal_id | UUID | No | FK sucursales |
| metrica_codigo | VARCHAR(48) | No |  |
| periodo_desde | DATE | No |  |
| periodo_hasta | DATE | No |  |
| valor_objetivo | NUMERIC(20,4) | No |  |
| moneda | CHAR(3) | Sí |  |
| creado_por | UUID | No | FK usuarios |
| aprobado_por | UUID | Sí | FK usuarios |
| creado_en | TIMESTAMPTZ | No | UTC |

### `metas_resultados`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| meta_id | UUID | No | FK metas_comerciales |
| valor_real | NUMERIC(20,4) | No |  |
| calculado_en | TIMESTAMPTZ | No | UTC |
| fuente_version | VARCHAR(32) | No | Versión del cálculo |

## 6. Administración y seguridad

### `roles`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| codigo | VARCHAR(40) | No | UNIQUE |
| nombre | VARCHAR(100) | No |  |
| descripcion | TEXT | Sí |  |
| nivel | SMALLINT | No | Jerarquía administrativa |
| activo | BOOLEAN | No |  |

### `permisos`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| codigo | VARCHAR(100) | No | UNIQUE |
| modulo | VARCHAR(40) | No |  |
| accion | VARCHAR(40) | No |  |
| recurso | VARCHAR(60) | No |  |
| descripcion | TEXT | Sí |  |

### `rol_permisos`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| rol_id | UUID | No | FK roles |
| permiso_id | UUID | No | FK permisos |
| alcance | VARCHAR(20) | No | propio, sucursal, todas |
| creado_en | TIMESTAMPTZ | No | UTC |

Unique (rol_id,permiso_id,alcance).

### `usuarios`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| persona_id | UUID | No | FK personas |
| empleado_id | UUID | Sí | FK empleados, UNIQUE |
| email_login | VARCHAR(254) | No | UNIQUE normalizado |
| hash_credencial | TEXT | No | Argon2id; nunca contraseña |
| estado | VARCHAR(16) | No | invitado, activo, bloqueado, suspendido, baja |
| mfa_obligatorio | BOOLEAN | No | true para admin principal |
| ultimo_acceso_en | TIMESTAMPTZ | Sí | UTC |
| credencial_actualizada_en | TIMESTAMPTZ | No | UTC |
| creado_en | TIMESTAMPTZ | No | UTC |

### `usuario_roles`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| usuario_id | UUID | No | FK usuarios |
| rol_id | UUID | No | FK roles |
| sucursal_id | UUID | Sí | FK sucursales; null = alcance global según política |
| asignado_por | UUID | No | FK usuarios |
| asignado_en | TIMESTAMPTZ | No | UTC |
| revocado_en | TIMESTAMPTZ | Sí | UTC |

### `usuario_permisos`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| usuario_id | UUID | No | FK usuarios |
| permiso_id | UUID | No | FK permisos |
| efecto | VARCHAR(8) | No | permitir, denegar |
| sucursal_id | UUID | Sí | FK sucursales |
| asignado_por | UUID | No | FK usuarios |
| asignado_en | TIMESTAMPTZ | No | UTC |
| vence_en | TIMESTAMPTZ | Sí | UTC |

### `dispositivos_acceso`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| usuario_id | UUID | No | FK usuarios |
| identificador_hash | BYTEA | No | Hash del dispositivo |
| nombre | VARCHAR(100) | Sí |  |
| plataforma | VARCHAR(20) | No | web, android, otro |
| confianza | VARCHAR(16) | No | desconocido, confiable, revocado |
| registrado_en | TIMESTAMPTZ | No | UTC |
| ultimo_acceso_en | TIMESTAMPTZ | Sí | UTC |
| revocado_en | TIMESTAMPTZ | Sí | UTC |

### `sesiones`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| usuario_id | UUID | No | FK usuarios |
| token_hash | BYTEA | No | Nunca guardar token plano |
| dispositivo_id | UUID | Sí | FK dispositivos_acceso |
| creada_en | TIMESTAMPTZ | No | UTC |
| expira_en | TIMESTAMPTZ | No | UTC |
| revocada_en | TIMESTAMPTZ | Sí | UTC |
| ip_hash | BYTEA | Sí | Minimizar dato |
| motivo_revocacion | VARCHAR(32) | Sí |  |

### `intentos_acceso`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| identificador_login_hash | BYTEA | No | No almacenar secreto |
| usuario_id | UUID | Sí | FK usuarios |
| resultado | VARCHAR(16) | No | correcto, fallido, bloqueado, MFA_fallido |
| ocurrido_en | TIMESTAMPTZ | No | UTC |
| origen_hash | BYTEA | Sí | IP/dispositivo minimizados |

### `auditoria_eventos`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| actor_usuario_id | UUID | Sí | FK usuarios; actor sistema explícito |
| accion | VARCHAR(64) | No |  |
| modulo | VARCHAR(40) | No |  |
| entidad | VARCHAR(80) | No |  |
| entidad_id | UUID | Sí | ID de entidad |
| resultado | VARCHAR(16) | No | exitoso, denegado, error |
| motivo | TEXT | Sí |  |
| datos_antes | JSONB | Sí | Saneados, sin secretos |
| datos_despues | JSONB | Sí | Saneados, sin secretos |
| dispositivo_id | UUID | Sí | FK dispositivos_acceso |
| correlacion_id | UUID | Sí |  |
| ocurrido_en | TIMESTAMPTZ | No | UTC |

Append-only. Auditar lecturas/exportaciones sensibles y denegaciones; nunca registrar contraseñas, tokens, claves privadas ni credenciales temporales descifradas.

### `incidentes_seguridad`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| tipo | VARCHAR(40) | No | acceso, datos, malware, pérdida_dispositivo, otro |
| severidad | VARCHAR(16) | No | baja, media, alta, critica |
| estado | VARCHAR(16) | No | abierto, investigando, contenido, resuelto, cerrado |
| detectado_en | TIMESTAMPTZ | No | UTC |
| reportado_por | UUID | Sí | FK usuarios |
| responsable_id | UUID | Sí | FK usuarios |
| descripcion | TEXT | No |  |
| resolucion | TEXT | Sí |  |
| cerrado_en | TIMESTAMPTZ | Sí | UTC |

### `configuraciones`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| clave | VARCHAR(120) | No | UNIQUE |
| modulo | VARCHAR(40) | No |  |
| valor | JSONB | No | Validado por esquema por clave |
| tipo_dato | VARCHAR(16) | No | texto, numero, booleano, objeto |
| sensible | BOOLEAN | No | Si true, guardar referencia al vault, no secreto |
| vigente_desde | TIMESTAMPTZ | No | UTC |
| vigente_hasta | TIMESTAMPTZ | Sí | UTC |
| actualizado_por | UUID | No | FK usuarios |

### `configuracion_historial`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| configuracion_id | UUID | No | FK configuraciones |
| valor_anterior | JSONB | Sí | Saneado |
| valor_nuevo | JSONB | No | Saneado |
| motivo | TEXT | No |  |
| actor_usuario_id | UUID | No | FK usuarios |
| ocurrido_en | TIMESTAMPTZ | No | UTC |

### `preferencias_usuario`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| usuario_id | UUID | No | FK usuarios |
| clave | VARCHAR(80) | No |  |
| valor | JSONB | No | Preferencia no sensible |
| actualizado_en | TIMESTAMPTZ | No | UTC |

### `alertas`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| modulo | VARCHAR(40) | No |  |
| tipo | VARCHAR(48) | No |  |
| severidad | VARCHAR(16) | No | info, advertencia, alta, critica |
| titulo | VARCHAR(160) | No |  |
| detalle | TEXT | Sí |  |
| orden_id | UUID | Sí | FK ordenes |
| venta_id | UUID | Sí | FK ventas |
| tarea_id | UUID | Sí | FK tareas |
| agenda_evento_id | UUID | Sí | FK agenda_eventos |
| cliente_id | UUID | Sí | FK clientes |
| producto_id | UUID | Sí | FK productos |
| comprobante_fiscal_id | UUID | Sí | FK comprobantes_fiscales |
| empleado_id | UUID | Sí | FK empleados |
| estado | VARCHAR(16) | No | nueva, vista, asignada, resuelta, descartada |
| asignada_a | UUID | Sí | FK usuarios |
| creada_en | TIMESTAMPTZ | No | UTC |
| resuelta_en | TIMESTAMPTZ | Sí | UTC |

### `notificaciones`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| usuario_id | UUID | No | FK usuarios |
| tipo | VARCHAR(40) | No |  |
| titulo | VARCHAR(160) | No |  |
| cuerpo | TEXT | Sí |  |
| orden_id | UUID | Sí | FK ordenes |
| venta_id | UUID | Sí | FK ventas |
| tarea_id | UUID | Sí | FK tareas |
| agenda_evento_id | UUID | Sí | FK agenda_eventos |
| cliente_id | UUID | Sí | FK clientes |
| producto_id | UUID | Sí | FK productos |
| comprobante_fiscal_id | UUID | Sí | FK comprobantes_fiscales |
| empleado_id | UUID | Sí | FK empleados |
| leida_en | TIMESTAMPTZ | Sí | UTC |
| creada_en | TIMESTAMPTZ | No | UTC |

### `copias_seguridad`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| tipo | VARCHAR(20) | No | diaria, mensual, pre_release, manual |
| ubicacion_referencia | VARCHAR(255) | No | Referencia privada, no URL pública |
| checksum_sha256 | CHAR(64) | No |  |
| cifrada | BOOLEAN | No | Debe ser true |
| tamano_bytes | BIGINT | No | >= 0 |
| iniciada_en | TIMESTAMPTZ | No | UTC |
| completada_en | TIMESTAMPTZ | Sí | UTC |
| estado | VARCHAR(16) | No | iniciada, completada, fallida, verificada |
| verificada_en | TIMESTAMPTZ | Sí | UTC |

### `pruebas_restauracion`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| copia_seguridad_id | UUID | No | FK copias_seguridad |
| entorno | VARCHAR(32) | No | aislado, staging |
| iniciada_en | TIMESTAMPTZ | No | UTC |
| finalizada_en | TIMESTAMPTZ | Sí | UTC |
| resultado | VARCHAR(16) | No | pendiente, exitosa, fallida |
| rto_minutos | INTEGER | Sí | >= 0 |
| rpo_minutos | INTEGER | Sí | >= 0 |
| observaciones | TEXT | Sí |  |
| ejecutada_por | UUID | No | FK usuarios |

CHECK en alertas y notificaciones: como máximo una referencia tipada; las alertas de sistema pueden no tener entidad vinculada. La restricción SQL debe sumar los indicadores IS NOT NULL de las ocho FK y exigir un total <= 1.

## 7. Pendientes de revisión antes de SQL
- Los CHECKs de exclusión mutua de alertas y notificaciones ya están especificados; convertirlos en constraints SQL y probar los ocho vínculos.
- Revisar minimización/retención de datos personales, médicos, laborales y de contacto con asesoramiento legal.
- Definir multiempresa/multisucursal: alcance global, sucursal y aislamiento de datos.
- Definir el motor de búsqueda de reportes: vistas controladas, no SQL arbitrario.
- Cerrar estrategia de colas, outbox, sincronización offline y reintentos.
