# Diccionario de datos — Recepción, órdenes, reparación y garantía

Estado: especificación relacional detallada. Tipos PostgreSQL. UUID PK; TIMESTAMPTZ UTC; importes NUMERIC(18,2). Las FK indicadas deben crearse explícitamente.

## 1. `ordenes`
Entidad central de la reparación, desde recepción hasta entrega/cierre.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| numero_orden | VARCHAR(20) | No | Formato OR-YYYY-00001; UNIQUE |
| secuencia_anual | BIGINT | No | UNIQUE junto con anio |
| anio | SMALLINT | No | Año local de emisión |
| sucursal_id | UUID | No | FK sucursales |
| cliente_id | UUID | No | FK clientes |
| equipo_id | UUID | No | FK equipos |
| estado_orden_id | UUID | No | FK estados_orden |
| prioridad | VARCHAR(16) | No | baja, normal, alta, urgente |
| canal_ingreso | VARCHAR(20) | No | presencial, coordinado, retiro, otro |
| fecha_recepcion | TIMESTAMPTZ | No | UTC |
| fecha_prometida | TIMESTAMPTZ | Sí | UTC |
| fecha_cierre | TIMESTAMPTZ | Sí | UTC |
| resultado_final | VARCHAR(24) | Sí | reparado, irreparable, rechazado_cliente, sin_reparacion |
| saldo_pendiente_snapshot | NUMERIC(18,2) | Sí | Solo snapshot informativo; no fuente de saldo |
| observaciones_generales | TEXT | Sí |  |
| creado_por | UUID | No | FK usuarios |
| creado_en | TIMESTAMPTZ | No | UTC |
| actualizado_en | TIMESTAMPTZ | No | UTC |

Unique (anio,secuencia_anual); generar con `orden_secuencias` y bloqueo transaccional; nunca MAX()+1. El saldo real se calcula desde documentos y aplicaciones de pago.

## 2. `orden_secuencias`
Secuencia anual atómica por sucursal o ámbito definido.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| sucursal_id | UUID | No | FK sucursales |
| anio | SMALLINT | No |  |
| ultimo_numero | BIGINT | No | >= 0 |
| actualizado_en | TIMESTAMPTZ | No | UTC |

Unique (sucursal_id,anio). Incremento dentro de transacción con SELECT FOR UPDATE.

## 3. `orden_recepciones`
Snapshot de la recepción y manifestación del cliente.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| orden_id | UUID | No | FK ordenes, UNIQUE si una recepción integral |
| recibido_por | UUID | No | FK usuarios |
| entregado_por_persona_id | UUID | Sí | FK personas |
| entregado_por_autorizacion_id | UUID | Sí | FK autorizaciones |
| falla_declarada | TEXT | No | Texto del cliente |
| antecedentes_declarados | TEXT | Sí |  |
| accesorios_declarados | TEXT | Sí |  |
| patron_bloqueo_declarado | BOOLEAN | No | Default false |
| consentimiento_diagnostico | BOOLEAN | No |  |
| consentimiento_datos | BOOLEAN | No | Según tratamiento informado |
| condiciones_aceptadas_version | VARCHAR(32) | No | Versión legal/comercial aceptada |
| firma_archivo_id | UUID | Sí | FK archivos |
| firmado_en | TIMESTAMPTZ | Sí | UTC |
| creado_en | TIMESTAMPTZ | No | UTC |

La recepción puede guardarse en borrador; para confirmarla exige consentimiento, aceptación de condiciones y firma o constancia de excepción autorizada.

## 4. `orden_elementos_recibidos`
Accesorios/partes entregadas junto al equipo.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| orden_id | UUID | No | FK ordenes |
| tipo_elemento | VARCHAR(32) | No | funda, cargador, sim, memoria, bandeja, otro |
| descripcion | VARCHAR(180) | No |  |
| cantidad | NUMERIC(10,2) | No | > 0 |
| estado_recibido | VARCHAR(24) | No | bueno, dañado, incompleto, no_verificado |
| observaciones | TEXT | Sí |  |
| creado_en | TIMESTAMPTZ | No | UTC |

## 5. `orden_condiciones_fisicas`
Registro de condición exterior por zona/observación.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| orden_id | UUID | No | FK ordenes |
| zona | VARCHAR(32) | No | pantalla, tapa, marco, camaras, conectores, otro |
| condicion | VARCHAR(24) | No | intacto, rayado, golpeado, fisurado, faltante, no_verificado |
| detalle | TEXT | Sí |  |
| evidencia_archivo_id | UUID | Sí | FK archivos |
| registrado_por | UUID | No | FK usuarios |
| registrado_en | TIMESTAMPTZ | No | UTC |

## 6. `estados_orden`
Catálogo de estados operativos permitidos.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| codigo | VARCHAR(32) | No | UNIQUE |
| nombre | VARCHAR(64) | No |  |
| orden_visual | SMALLINT | No |  |
| es_final | BOOLEAN | No |  |
| activo | BOOLEAN | No |  |

## 7. `orden_estados_historial`
Historial append-only de transición de estados.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| orden_id | UUID | No | FK ordenes |
| estado_anterior_id | UUID | Sí | FK estados_orden |
| estado_nuevo_id | UUID | No | FK estados_orden |
| actor_usuario_id | UUID | Sí | FK usuarios |
| motivo | TEXT | Sí | Obligatorio para excepción |
| ocurrido_en | TIMESTAMPTZ | No | UTC |
| correlacion_id | UUID | Sí | Trazabilidad |

No actualizar historial previo; validar transición permitida en backend/transacción.

## 8. `orden_intervenciones`
Unidad de trabajo técnico dentro de la orden.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| orden_id | UUID | No | FK ordenes |
| tipo_intervencion | VARCHAR(32) | No | diagnostico, reparacion, microsoldadura, limpieza, software, otra |
| descripcion | TEXT | No |  |
| estado | VARCHAR(20) | No | pendiente, asignada, en_curso, en_espera, completada, cancelada |
| prioridad | VARCHAR(16) | No | baja, normal, alta, urgente |
| inicio_estimado | TIMESTAMPTZ | Sí | UTC |
| fin_estimado | TIMESTAMPTZ | Sí | UTC |
| iniciada_en | TIMESTAMPTZ | Sí | UTC |
| completada_en | TIMESTAMPTZ | Sí | UTC |
| creado_por | UUID | No | FK usuarios |
| creado_en | TIMESTAMPTZ | No | UTC |

## 9. `intervencion_participantes`
Técnicos principales y colaboradores asignados.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| intervencion_id | UUID | No | FK orden_intervenciones |
| empleado_id | UUID | No | FK empleados |
| funcion | VARCHAR(20) | No | responsable, colaborador, revisor |
| asignado_por | UUID | No | FK usuarios |
| asignado_en | TIMESTAMPTZ | No | UTC |
| desasignado_en | TIMESTAMPTZ | Sí | UTC |

Índice por intervención y vigencia; impedir dos responsables principales simultáneos.

## 10. `intervencion_periodos`
Tiempos efectivos y pausas de trabajo.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| intervencion_id | UUID | No | FK orden_intervenciones |
| empleado_id | UUID | No | FK empleados |
| inicio_en | TIMESTAMPTZ | No | UTC |
| fin_en | TIMESTAMPTZ | Sí | UTC |
| tipo_periodo | VARCHAR(20) | No | trabajo, pausa, espera, revision |
| motivo | TEXT | Sí |  |

## 11. `presupuestos`
Cabecera del presupuesto vinculado a una orden.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| orden_id | UUID | No | FK ordenes |
| numero_presupuesto | VARCHAR(24) | No | Único |
| estado | VARCHAR(20) | No | borrador, enviado, autorizado, rechazado, vencido, reemplazado |
| version_actual_id | UUID | Sí | FK presupuesto_versiones, añadir FK tras crear ambas tablas |
| creado_por | UUID | No | FK usuarios |
| creado_en | TIMESTAMPTZ | No | UTC |

Una orden puede tener varias cabeceras si se necesita separar alcance; por defecto una cabecera con versiones inmutables.

## 12. `presupuesto_versiones`
Snapshot inmutable de una propuesta enviada al cliente.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| presupuesto_id | UUID | No | FK presupuestos |
| numero_version | INTEGER | No | >= 1; unique por presupuesto |
| tarifa_id | UUID | Sí | FK tarifas |
| moneda | CHAR(3) | No | ISO 4217 |
| subtotal_repuestos | NUMERIC(18,2) | No | >= 0 |
| subtotal_mano_obra | NUMERIC(18,2) | No | >= 0 |
| descuentos | NUMERIC(18,2) | No | >= 0 |
| impuestos | NUMERIC(18,2) | No | >= 0 |
| total | NUMERIC(18,2) | No | >= 0 |
| vigencia_hasta | TIMESTAMPTZ | Sí | UTC |
| condiciones | TEXT | Sí |  |
| snapshot_costos_precios | JSONB | No | Detalle congelado y saneado |
| creada_por | UUID | No | FK usuarios |
| creada_en | TIMESTAMPTZ | No | UTC |

Unique (presupuesto_id,numero_version). Una versión enviada no se edita; todo cambio genera versión nueva.

## 13. `presupuesto_detalles`
Conceptos de una versión: repuestos, mano de obra, servicios, descuentos.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| presupuesto_version_id | UUID | No | FK presupuesto_versiones |
| tipo_detalle | VARCHAR(20) | No | repuesto, mano_obra, servicio, descuento |
| producto_id | UUID | Sí | FK productos |
| tarifa_id | UUID | Sí | FK tarifas |
| descripcion_snapshot | VARCHAR(240) | No |  |
| cantidad | NUMERIC(18,4) | No | > 0 |
| costo_unitario_snapshot | NUMERIC(18,2) | Sí |  |
| precio_unitario | NUMERIC(18,2) | No | >= 0 |
| subtotal | NUMERIC(18,2) | No |  |
| garantia_dias | SMALLINT | Sí | >= 0 |
| orden_visual | SMALLINT | No |  |

Si tipo= repuesto exige producto_id; otros tipos pueden omitirlo. Los importes se congelan en la versión.

## 14. `autorizaciones_presupuesto`
Respuesta del cliente sobre una versión exacta del presupuesto.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| presupuesto_version_id | UUID | No | FK presupuesto_versiones |
| cliente_id | UUID | No | FK clientes |
| persona_que_responde_id | UUID | Sí | FK personas |
| autorizacion_id | UUID | Sí | FK autorizaciones |
| resultado | VARCHAR(16) | No | aprobado, rechazado |
| canal | VARCHAR(20) | No | presencial, whatsapp, email, portal |
| evidencia_archivo_id | UUID | Sí | FK archivos |
| mensaje_externo_id | UUID | Sí | FK mensajes |
| respondido_en | TIMESTAMPTZ | No | UTC |
| registrado_por | UUID | Sí | FK usuarios |

Una respuesta afirmativa solo autoriza la versión indicada. Verificar identidad/autoridad y evidencia; no comenzar por una reacción ambigua.

## 15. `catalogo_pruebas`
Catálogo de pruebas técnicas y aplicabilidad por tipo de reparación.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| codigo | VARCHAR(32) | No | UNIQUE |
| nombre | VARCHAR(120) | No |  |
| descripcion | TEXT | Sí |  |
| categoria | VARCHAR(32) | No | pantalla, carga, audio, camara, red, sensores, software, otra |
| obligatoria_por_defecto | BOOLEAN | No | Default false |
| activa | BOOLEAN | No |  |

## 16. `controles_calidad`
Sesión de control final o recontrol de reparación.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| orden_id | UUID | No | FK ordenes |
| intervencion_id | UUID | Sí | FK orden_intervenciones |
| tipo_control | VARCHAR(16) | No | inicial, final, recontrol, garantia |
| resultado_general | VARCHAR(16) | No | pendiente, aprobado, rechazado, excepcion |
| tecnico_revisor_id | UUID | No | FK empleados |
| excepcion_aprobada_por | UUID | Sí | FK usuarios |
| motivo_excepcion | TEXT | Sí | Obligatorio si resultado_general=excepcion |
| iniciado_en | TIMESTAMPTZ | No | UTC |
| finalizado_en | TIMESTAMPTZ | Sí | UTC |

## 17. `resultados_pruebas`
Resultado individual por prueba realizada.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| control_calidad_id | UUID | No | FK controles_calidad |
| catalogo_prueba_id | UUID | No | FK catalogo_pruebas |
| resultado | VARCHAR(20) | No | aprobado, fallido, no_aplica, pendiente |
| obligatorio_en_este_caso | BOOLEAN | No | Snapshot |
| observaciones | TEXT | Sí |  |
| evidencia_archivo_id | UUID | Sí | FK archivos |
| probado_por | UUID | No | FK empleados |
| probado_en | TIMESTAMPTZ | No | UTC |

Una prueba obligatoria fallida bloquea estado listo; el recontrol crea nuevo resultado/control y conserva evidencia previa.

## 18. `orden_trabajos_externos`
Derivación a un técnico externo tratado como proveedor.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| orden_id | UUID | No | FK ordenes |
| proveedor_id | UUID | No | FK proveedores |
| autorizado_por | UUID | No | FK usuarios |
| alcance | TEXT | No |  |
| costo_acordado | NUMERIC(18,2) | Sí |  |
| moneda | CHAR(3) | Sí | ISO 4217 |
| estado | VARCHAR(20) | No | autorizado, enviado, recibido, observado, cancelado |
| creado_en | TIMESTAMPTZ | No | UTC |

Máximo un proveedor técnico externo por orden en el alcance inicial; se permiten varios ciclos de envío/devolución.

## 19. `trabajos_externos_movimientos`
Historial de entrega, devolución y observaciones del trabajo externo.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| trabajo_externo_id | UUID | No | FK orden_trabajos_externos |
| tipo_movimiento | VARCHAR(20) | No | enviado, recibido, observado, reenviado, cancelado |
| ocurrido_en | TIMESTAMPTZ | No | UTC |
| registrado_por | UUID | No | FK usuarios |
| detalle | TEXT | Sí |  |
| evidencia_archivo_id | UUID | Sí | FK archivos |

## 20. `orden_entregas`
Acta de entrega y cierre físico al cliente/autorizado.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| orden_id | UUID | No | FK ordenes |
| entregado_a_persona_id | UUID | No | FK personas |
| autorizacion_id | UUID | Sí | FK autorizaciones |
| verificacion_identidad | VARCHAR(20) | No | documento_verificado, titular, autorizado, excepcion |
| verificado_por | UUID | No | FK usuarios |
| pago_saldo_verificado | BOOLEAN | No | Snapshot; no sustituye saldo contable |
| excepcion_cierre | BOOLEAN | No | Default false |
| excepcion_aprobada_por | UUID | Sí | FK usuarios |
| motivo_excepcion | TEXT | Sí | Obligatorio si excepción |
| firma_archivo_id | UUID | Sí | FK archivos |
| acta_archivo_id | UUID | Sí | FK archivos |
| entregado_en | TIMESTAMPTZ | No | UTC |
| cerrado_en | TIMESTAMPTZ | Sí | UTC |

## 21. `orden_documentos`
Relación tipada de documentos y archivos vinculados a la orden.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| orden_id | UUID | No | FK ordenes |
| archivo_id | UUID | No | FK archivos |
| tipo_documento | VARCHAR(32) | No | recepcion, firma, foto_ingreso, diagnostico, presupuesto, autorizacion, control_calidad, entrega, otro |
| agregado_por | UUID | No | FK usuarios |
| agregado_en | TIMESTAMPTZ | No | UTC |
| descripcion | TEXT | Sí |  |

Unique opcional por archivo/orden/tipo para evitar asociación duplicada.

## 22. `orden_credenciales_temporales`
Credenciales entregadas voluntariamente para diagnóstico, con cifrado y eliminación controlada.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| orden_id | UUID | No | FK ordenes |
| tipo_credencial | VARCHAR(16) | No | pin, patron, clave, otro |
| valor_cifrado | BYTEA | No | Cifrado con clave externa al DB |
| clave_referencia | VARCHAR(128) | No | Referencia al vault; no clave |
| consentimiento_registrado | BOOLEAN | No | Debe ser true |
| acceso_restringido | BOOLEAN | No | Debe ser true |
| recibido_por | UUID | No | FK usuarios |
| recibido_en | TIMESTAMPTZ | No | UTC |
| eliminado_en | TIMESTAMPTZ | Sí | UTC |
| eliminado_por | UUID | Sí | FK usuarios |
| motivo_eliminacion | VARCHAR(32) | Sí | entrega, cancelacion, vencimiento, solicitud |

Regla: autoeliminar al entregar/cancelar conforme a política; auditar acceso y destrucción; nunca incluir valor descifrado en logs/backups accesibles ordinariamente.

## 23. `casos_garantia`
Reclamo posterior vinculado a una orden original.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| orden_original_id | UUID | No | FK ordenes |
| orden_nueva_id | UUID | Sí | FK ordenes; si requiere nuevo trabajo |
| cliente_id | UUID | No | FK clientes |
| tipo_reclamo | VARCHAR(24) | No | misma_falla, falla_relacionada, falla_distinta, otro |
| descripcion | TEXT | No |  |
| estado | VARCHAR(20) | No | recibido, evaluacion, aprobado, rechazado, reparacion, resuelto, cerrado |
| dentro_plazo_comercial | BOOLEAN | No | Snapshot informativo |
| decision | VARCHAR(20) | Sí | reparacion, cambio, credito, rechazo, fuera_garantia |
| decidido_por | UUID | Sí | FK usuarios |
| motivo_decision | TEXT | Sí |  |
| recibido_en | TIMESTAMPTZ | No | UTC |
| resuelto_en | TIMESTAMPTZ | Sí | UTC |

La garantía comercial configurable (30/60/90 días según servicio) no reduce derechos legales. La decisión y condiciones requieren revisión legal/contable local.

## 24. Relaciones, índices y reglas de integridad

- `ordenes(cliente_id,equipo_id)` conserva el vínculo histórico de cliente/equipo por trabajo.
- `ordenes(numero_orden)` UNIQUE; `orden_secuencias(sucursal_id,anio)` UNIQUE.
- `orden_estados_historial(orden_id,ocurrido_en)` indexado.
- `presupuesto_versiones(presupuesto_id,numero_version)` UNIQUE.
- `resultados_pruebas(control_calidad_id,catalogo_prueba_id)` UNIQUE por ejecución.
- No puede existir más de una intervención principal activa incompatible para el mismo equipo/orden sin autorización.
- Un presupuesto autorizado no cambia: nueva versión y nueva autorización si cambia importe/alcance.
- No iniciar reparación sin autorización válida, salvo excepción auditada.
- QC obligatorio aprobado antes de listo; excepción requiere usuario autorizado y motivo.
- Entrega exige persona verificada y autorización vigente cuando no retira el titular.
- El cierre financiero se valida contra documentos y pagos, no contra un campo manual.
- Toda transición registra actor, fecha, origen, destino y motivo; la API aplica la máquina de estados.

## 25. Dependencias y objetos referenciados
FK a `sucursales`, `clientes`, `equipos`, `usuarios`, `personas`, `autorizaciones`, `archivos`, `empleados`, `tarifas`, `productos`, `mensajes`, `proveedores`. Se definen en los diccionarios de sus respectivos dominios y se crean migraciones en orden topológico, añadiendo FK circulares al final.
